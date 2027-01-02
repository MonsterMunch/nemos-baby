package ie.dory.pocket;

import android.content.Context;
import android.content.ContentResolver;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.util.concurrent.TimeUnit;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.KeyStore;
import java.security.GeneralSecurityException;
import java.util.*;
import java.util.regex.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Encrypted document vault; persistent SQLite postings contain keyed term hashes, not text. */
final class LocalDocuments {
    private static final String PREFIX="nemo.document.v1.";
    private static final int MAX_TEXT=500000, MAX_FILE=24*1024*1024, MAX_PAGES=400;
    private static final long RESERVE=256L*1024*1024;
    private static final String INDEX_KEY="nemo.document.index.hmac.v2";
    private boolean reconciled;private SecretKey indexKey;
    private static final Pattern TERMS=Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Set<String> STOP=new HashSet<>(Arrays.asList("the","a","an","and","or","of","in","on","to","for","is","are","it","what","how","do","does","i","me","my","can","could","you","with","from","about","please","tell","this","that","as","be","by","at","should","would"));
    private final Context context;private final File dir,base;private final KeyStore keys;private final boolean qa,qaSemantic;private final String documentPrefix,indexAlias;
    LocalDocuments(Context ctx)throws Exception{this(ctx,false);}
    static LocalDocuments isolatedAcceptance(Context ctx)throws Exception{return new LocalDocuments(ctx,true);}
    static LocalDocuments isolatedSemanticAcceptance(Context ctx)throws Exception{return new LocalDocuments(ctx,true,true);}
    private LocalDocuments(Context ctx,boolean acceptance)throws Exception{this(ctx,acceptance,false);}
    private LocalDocuments(Context ctx,boolean acceptance,boolean semantic)throws Exception{
        context=ctx.getApplicationContext();qa=acceptance;qaSemantic=acceptance&&semantic;base=qa?new File(context.getFilesDir(),"acceptance-sandbox"):context.getFilesDir();documentPrefix=qa?"nemo.acceptance.document.v1.":PREFIX;indexAlias=qa?"nemo.acceptance.index.hmac.v2":INDEX_KEY;dir=new File(base,"document-vault");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Document vault unavailable");
        keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);
    }
    private String valid(String id)throws IOException{
        try{if(UUID.fromString(id).toString().equals(id))return id;}catch(Exception ignored){}
        throw new IOException("Invalid document identifier");
    }
    private AtomicFile file(String id)throws IOException{return new AtomicFile(new File(dir,valid(id)+".enc"));}
    private SecretKey key(String id,boolean create)throws Exception{
        String alias=documentPrefix+valid(id);SecretKey old=(SecretKey)keys.getKey(alias,null);if(old!=null||!create)return old;
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return g.generateKey();
    }
    private void save(JSONObject doc)throws Exception{synchronized(LocalDocuments.class){
        if(!doc.has("observedAt"))doc.put("observedAt",System.currentTimeMillis());
        String id=doc.getString("id");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(id,true));c.updateAAD(id.getBytes(StandardCharsets.UTF_8));
        byte[] plain=doc.toString().getBytes(StandardCharsets.UTF_8),encrypted;
        try{encrypted=c.doFinal(plain);}finally{Arrays.fill(plain,(byte)0);}
        AtomicFile f=file(id);FileOutputStream out=null;
        try{out=f.startWrite();out.write(c.getIV().length);out.write(c.getIV());out.write(encrypted);f.finishWrite(out);out=null;}
        finally{if(out!=null)f.failWrite(out);}
    }}
    private JSONObject read(String id)throws Exception{synchronized(LocalDocuments.class){
        SecretKey key=key(id,false);if(key==null)return null;
        byte[] encrypted=file(id).readFully();if(encrypted.length<29||encrypted[0]!=12||encrypted.length>8*1024*1024)throw new IOException("Invalid encrypted document");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Arrays.copyOfRange(encrypted,1,13)));c.updateAAD(id.getBytes(StandardCharsets.UTF_8));
        byte[] plain=c.doFinal(encrypted,13,encrypted.length-13);
        try{JSONObject doc=new JSONObject(new String(plain,StandardCharsets.UTF_8));if(!id.equals(doc.getString("id")))throw new IOException("Document ID mismatch");return doc;}finally{Arrays.fill(plain,(byte)0);}
    }}
    private Set<String> ids()throws Exception{
        Set<String> ids=new TreeSet<>();File[] files=dir.listFiles();if(files==null)throw new IOException("Cannot read library");
        for(File f:files){String name=f.getName();if(name.endsWith(".enc")||name.endsWith(".enc.bak")){String id=name.substring(0,name.indexOf(".enc"));try{valid(id);ids.add(id);}catch(IOException ignored){}}}return ids;
    }
    private SQLiteDatabase database()throws Exception{synchronized(LocalDocuments.class){
        File path=new File(base,"document-index-v2.db");
        indexKey=(SecretKey)keys.getKey(indexAlias,null);
        if(indexKey==null){
            if(path.exists()&&!SQLiteDatabase.deleteDatabase(path))throw new IOException("Cannot reset old index");
            KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(indexAlias,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY).setKeySize(256).setDigests(KeyProperties.DIGEST_SHA256).build());indexKey=gen.generateKey();
        }
        SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(path,null);
        try{
            // This PRAGMA returns a result row. execSQL is for statements without
            // result sets and can throw on Android before the schema is opened.
            try(Cursor c=db.rawQuery("PRAGMA secure_delete=ON",null)){
                if(!c.moveToFirst()||c.getInt(0)!=1)throw new IOException("Secure index deletion unavailable");
            }
            db.execSQL("CREATE TABLE IF NOT EXISTS gap_scanned(doc TEXT PRIMARY KEY)");
            db.execSQL("CREATE TABLE IF NOT EXISTS knowledge_gaps(sig TEXT PRIMARY KEY,doc TEXT NOT NULL,scope INTEGER NOT NULL,priority INTEGER NOT NULL,payload BLOB NOT NULL,decision INTEGER NOT NULL DEFAULT 0,updated INTEGER NOT NULL DEFAULT 0)");
            db.execSQL("CREATE INDEX IF NOT EXISTS knowledge_gaps_scope ON knowledge_gaps(scope,decision,priority)");
            db.execSQL("CREATE TABLE IF NOT EXISTS docs(id TEXT PRIMARY KEY,chars INTEGER NOT NULL,parts INTEGER NOT NULL)");db.execSQL("CREATE TABLE IF NOT EXISTS source_scopes(doc TEXT PRIMARY KEY,tag TEXT NOT NULL)");db.execSQL("CREATE INDEX IF NOT EXISTS source_scopes_tag ON source_scopes(tag)");db.execSQL("CREATE TABLE IF NOT EXISTS answer_scopes(doc TEXT PRIMARY KEY,tag TEXT NOT NULL)");db.execSQL("CREATE INDEX IF NOT EXISTS answer_scopes_tag ON answer_scopes(tag)");
            db.execSQL("CREATE TABLE IF NOT EXISTS chunks(doc TEXT NOT NULL,part INTEGER NOT NULL,len INTEGER NOT NULL,PRIMARY KEY(doc,part))");
            db.execSQL("CREATE TABLE IF NOT EXISTS postings(term TEXT NOT NULL,doc TEXT NOT NULL,part INTEGER NOT NULL,tf INTEGER NOT NULL,PRIMARY KEY(term,doc,part))");
            db.execSQL("CREATE INDEX IF NOT EXISTS postings_doc ON postings(doc)");db.execSQL("CREATE TABLE IF NOT EXISTS semantic_vectors(doc TEXT NOT NULL,part INTEGER NOT NULL,vector BLOB NOT NULL,PRIMARY KEY(doc,part))");
            db.execSQL("CREATE TABLE IF NOT EXISTS fingerprints(fingerprint TEXT NOT NULL,doc TEXT PRIMARY KEY)");db.execSQL("CREATE INDEX IF NOT EXISTS fingerprints_value ON fingerprints(fingerprint)");db.execSQL("CREATE TABLE IF NOT EXISTS origins(origin TEXT NOT NULL,doc TEXT PRIMARY KEY)");db.execSQL("CREATE INDEX IF NOT EXISTS origins_origin ON origins(origin)");db.execSQL("CREATE TABLE IF NOT EXISTS web_cache(cachekey TEXT PRIMARY KEY,doc TEXT NOT NULL)");db.execSQL("CREATE TABLE IF NOT EXISTS web_docs(doc TEXT PRIMARY KEY)");db.execSQL("CREATE TABLE IF NOT EXISTS folder_seen(signature TEXT PRIMARY KEY)");db.execSQL("CREATE INDEX IF NOT EXISTS web_cache_doc ON web_cache(doc)");
            db.execSQL("CREATE TABLE IF NOT EXISTS entity_mentions(tag TEXT NOT NULL,doc TEXT NOT NULL,part INTEGER NOT NULL,span_start INTEGER NOT NULL,span_end INTEGER NOT NULL,kind INTEGER NOT NULL,PRIMARY KEY(tag,doc,part,span_start))");db.execSQL("CREATE INDEX IF NOT EXISTS entity_mentions_doc ON entity_mentions(doc)");db.execSQL("CREATE TABLE IF NOT EXISTS entity_scanned(doc TEXT PRIMARY KEY)");
            db.execSQL("CREATE TABLE IF NOT EXISTS entity_questions(a INTEGER NOT NULL,b INTEGER NOT NULL,answer BLOB,answered_at INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(a,b))");
            db.execSQL("CREATE TABLE IF NOT EXISTS graph_edges(a INTEGER NOT NULL,b INTEGER NOT NULL,doc TEXT NOT NULL,part INTEGER NOT NULL,PRIMARY KEY(a,b))");
            db.execSQL("CREATE INDEX IF NOT EXISTS graph_edges_b ON graph_edges(b)");
            db.execSQL("CREATE INDEX IF NOT EXISTS graph_edges_doc ON graph_edges(doc)");
            db.execSQL("CREATE TABLE IF NOT EXISTS graph_scanned(doc TEXT PRIMARY KEY)");
            db.execSQL("CREATE TABLE IF NOT EXISTS entity_aliases(mention INTEGER PRIMARY KEY,alias BLOB NOT NULL,tag TEXT NOT NULL)");
            db.execSQL("CREATE INDEX IF NOT EXISTS entity_aliases_tag ON entity_aliases(tag)");
            db.execSQL("CREATE TABLE IF NOT EXISTS entity_v2_scanned(doc TEXT PRIMARY KEY)");
            db.execSQL("CREATE TABLE IF NOT EXISTS graph_v2_scanned(doc TEXT PRIMARY KEY)");
            db.execSQL("CREATE TABLE IF NOT EXISTS graph_relations(a INTEGER NOT NULL,b INTEGER NOT NULL,doc TEXT NOT NULL,part INTEGER NOT NULL,payload BLOB NOT NULL,PRIMARY KEY(a,b))");
            db.execSQL("CREATE INDEX IF NOT EXISTS graph_relations_doc ON graph_relations(doc)");
            db.execSQL("CREATE INDEX IF NOT EXISTS graph_relations_b ON graph_relations(b)");
            db.execSQL("CREATE TABLE IF NOT EXISTS knowledge_claims(doc TEXT NOT NULL,part INTEGER NOT NULL,seq INTEGER NOT NULL,topic TEXT NOT NULL,payload BLOB NOT NULL,PRIMARY KEY(doc,part,seq))");
            db.execSQL("CREATE INDEX IF NOT EXISTS knowledge_claims_topic ON knowledge_claims(topic)");
            db.execSQL("CREATE TABLE IF NOT EXISTS model_evidence(doc TEXT NOT NULL,part INTEGER NOT NULL,payload BLOB,state INTEGER NOT NULL,attempts INTEGER NOT NULL DEFAULT 0,retry_at INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(doc,part))");
            db.execSQL("CREATE TABLE IF NOT EXISTS model_entity_origins(mention INTEGER PRIMARY KEY,doc TEXT NOT NULL)");
            db.execSQL("CREATE INDEX IF NOT EXISTS model_entity_doc ON model_entity_origins(doc)");
            if(!reconciled){reconcile(db);reconciled=true;}return db;
        }catch(Exception e){db.close();throw e;}
    }}
    private void removeIndex(SQLiteDatabase db,String id){
        db.delete("source_scopes","doc=?",new String[]{id});db.delete("answer_scopes","doc=?",new String[]{id});db.delete("knowledge_gaps","doc=?",new String[]{id});db.delete("gap_scanned","doc=?",new String[]{id});
        db.delete("model_evidence","doc=?",new String[]{id});db.delete("model_entity_origins","doc=?",new String[]{id});
        db.delete("entity_v2_scanned","doc=?",new String[]{id});db.delete("graph_v2_scanned","doc=?",new String[]{id});db.delete("graph_relations","doc=?",new String[]{id});db.delete("knowledge_claims","doc=?",new String[]{id});
        db.execSQL("DELETE FROM entity_aliases WHERE mention IN (SELECT rowid FROM entity_mentions WHERE doc=?)",new Object[]{id});db.delete("graph_edges","doc=?",new String[]{id});db.delete("graph_scanned","doc=?",new String[]{id});
        db.execSQL("DELETE FROM entity_questions WHERE a IN (SELECT rowid FROM entity_mentions WHERE doc=?) OR b IN (SELECT rowid FROM entity_mentions WHERE doc=?)",new Object[]{id,id});db.delete("entity_mentions","doc=?",new String[]{id});db.delete("entity_scanned","doc=?",new String[]{id});db.delete("semantic_vectors","doc=?",new String[]{id});db.delete("fingerprints","doc=?",new String[]{id});db.delete("origins","doc=?",new String[]{id});db.delete("web_cache","doc=?",new String[]{id});db.delete("web_docs","doc=?",new String[]{id});db.delete("postings","doc=?",new String[]{id});db.delete("chunks","doc=?",new String[]{id});db.delete("docs","id=?",new String[]{id});
    }
    private void reconcile(SQLiteDatabase db)throws Exception{
        Set<String> files=ids(),known=new HashSet<>();
        // Key deletion is authoritative. A failed/interrupted file cleanup
        // must not leave an undecryptable document advertised by the index.
        for(Iterator<String> it=files.iterator();it.hasNext();){
            String id=it.next();if(!keys.containsAlias(documentPrefix+id)){file(id).delete();it.remove();}
        }
        try(Cursor c=db.rawQuery("SELECT id FROM docs",null)){while(c.moveToNext())known.add(c.getString(0));}
        for(String id:known)if(!files.contains(id)){db.beginTransaction();try{removeIndex(db,id);db.setTransactionSuccessful();}finally{db.endTransaction();}}
        for(String id:files)if(!known.contains(id)){JSONObject doc=read(id);if(doc!=null)indexDocument(db,doc);}ArrayList<String> missing=new ArrayList<>();try(Cursor c=db.rawQuery("SELECT id FROM docs WHERE id NOT IN (SELECT doc FROM fingerprints)",null)){while(c.moveToNext())missing.add(c.getString(0));}for(String id:missing){JSONObject doc=read(id);if(doc!=null)db.execSQL("INSERT OR REPLACE INTO fingerprints(fingerprint,doc) VALUES(?,?)",new Object[]{fingerprint(termMac(),doc.getJSONArray("chunks")),id});}
        missing.clear();try(Cursor c=db.rawQuery("SELECT id FROM docs WHERE id NOT IN (SELECT doc FROM source_scopes)",null)){while(c.moveToNext())missing.add(c.getString(0));}Mac scopeMac=termMac();for(String id:missing){JSONObject doc=read(id);if(doc!=null)db.execSQL("INSERT OR REPLACE INTO source_scopes(doc,tag) VALUES(?,?)",new Object[]{id,scopeTag(scopeMac,demoDocument(doc))});}
        missing.clear();try(Cursor c=db.rawQuery("SELECT id FROM docs WHERE id NOT IN (SELECT doc FROM answer_scopes)",null)){while(c.moveToNext())missing.add(c.getString(0));}for(String id:missing){JSONObject doc=read(id);if(doc!=null)db.execSQL("INSERT OR REPLACE INTO answer_scopes(doc,tag) VALUES(?,?)",new Object[]{id,answerScopeTag(scopeMac,doc)});}

    }
    private String hash(Mac mac,String term){
        byte[] bytes=mac.doFinal(term.getBytes(StandardCharsets.UTF_8)); StringBuilder hex=new StringBuilder(64);for(byte b:bytes){int v=b&255;hex.append("0123456789abcdef".charAt(v>>>4)).append("0123456789abcdef".charAt(v&15));}return hex.toString();
    }
    private String scopeTag(Mac mac,boolean demo){return hash(mac,demo?"source-scope-v1:demo":"source-scope-v1:personal");}
    /** Chat answers and generated summaries are retained for browsing, never promoted to independent evidence. */
    private static boolean primarySource(JSONObject doc){
        String name=doc.optString("name").toLowerCase(Locale.ROOT),origin=doc.optString("origin").toLowerCase(Locale.ROOT);
        if(origin.startsWith("chat:")||name.contains(" · ai notes")||name.startsWith("ai notes")||name.startsWith("web summary")||name.startsWith("web ai notes")||name.startsWith("confirmed · "))return false;
        JSONArray parts=doc.optJSONArray("chunks");if(parts==null||parts.length()==0)return false;
        for(int i=0;i<parts.length();i++){JSONObject part=parts.optJSONObject(i);if(part==null)return false;String location=part.optString("location").toLowerCase(Locale.ROOT);if(location.contains("ai notes")||location.contains("summary")||location.contains("ai research")||location.startsWith("turn "))return false;}
        return true;
    }
    private String answerScopeTag(Mac mac,JSONObject doc){return primarySource(doc)?scopeTag(mac,demoDocument(doc)):hash(mac,"answer-scope-v1:derived");}
    private Mac termMac()throws Exception{Mac mac=Mac.getInstance("HmacSHA256");mac.init(indexKey);return mac;}
    private void indexDocument(SQLiteDatabase db,JSONObject doc)throws Exception{
        String id=doc.getString("id");JSONArray chunks=doc.getJSONArray("chunks");Mac mac=termMac();Map<String,String> memo=new HashMap<>();
        db.beginTransaction();try{
            removeIndex(db,id);
            db.execSQL("INSERT INTO docs(id,chars,parts) VALUES(?,?,?)",new Object[]{id,doc.getInt("chars"),chunks.length()});db.execSQL("INSERT INTO source_scopes(doc,tag) VALUES(?,?)",new Object[]{id,scopeTag(mac,demoDocument(doc))});db.execSQL("INSERT INTO answer_scopes(doc,tag) VALUES(?,?)",new Object[]{id,answerScopeTag(mac,doc)});
            db.execSQL("INSERT OR REPLACE INTO fingerprints(fingerprint,doc) VALUES(?,?)",new Object[]{fingerprint(mac,chunks),id});
            if(doc.has("origin"))db.execSQL("INSERT OR REPLACE INTO origins(origin,doc) VALUES(?,?)",new Object[]{hash(mac,doc.getString("origin")),id});
            if(doc.optString("origin").startsWith("web:"))db.execSQL("INSERT OR IGNORE INTO web_docs(doc) VALUES(?)",new Object[]{id});
            if(doc.has("webQuery")){db.execSQL("INSERT OR REPLACE INTO web_cache(cachekey,doc) VALUES(?,?)",new Object[]{hash(mac,normalizeQuery(doc.getString("webQuery"))),id});db.execSQL("INSERT OR IGNORE INTO web_docs(doc) VALUES(?)",new Object[]{id});}
            try(android.database.sqlite.SQLiteStatement chunkStmt=db.compileStatement("INSERT INTO chunks(doc,part,len) VALUES(?,?,?)");
                android.database.sqlite.SQLiteStatement postingStmt=db.compileStatement("INSERT INTO postings(term,doc,part,tf) VALUES(?,?,?,?)")){
                for(int i=0;i<chunks.length();i++){
                    Map<String,Integer> words=tokens(chunks.getJSONObject(i).getString("text"));int len=0;for(int tf:words.values())len+=tf;
                    chunkStmt.bindString(1,id);chunkStmt.bindLong(2,i);chunkStmt.bindLong(3,len);chunkStmt.executeInsert();
                    for(Map.Entry<String,Integer> word:words.entrySet()){String tagged=memo.get(word.getKey());if(tagged==null){tagged=hash(mac,word.getKey());if(memo.size()<20000)memo.put(word.getKey(),tagged);}
                        postingStmt.bindString(1,tagged);postingStmt.bindString(2,id);postingStmt.bindLong(3,i);postingStmt.bindLong(4,word.getValue());postingStmt.executeInsert();}
                }
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    private String fingerprint(Mac mac,JSONArray chunks)throws Exception{
        StringBuilder joined=new StringBuilder();for(int i=0;i<chunks.length();i++)joined.append(clean(chunks.getJSONObject(i).getString("text"))).append('\n');return hash(mac,"content:"+joined);
    }
    private void storeImported(JSONObject doc)throws Exception{
        String match=null;try(SQLiteDatabase db=database()){String fp=fingerprint(termMac(),doc.getJSONArray("chunks"));try(Cursor c=db.rawQuery("SELECT doc FROM fingerprints WHERE fingerprint=?",new String[]{fp})){while(c.moveToNext()){JSONObject old=read(c.getString(0));if(old!=null&&!old.has("origin")&&!old.has("webQuery")){match=old.getString("id");break;}}}}
        if(match==null){storeDocument(doc);return;}JSONObject previous=read(match);if(previous==null){storeDocument(doc);return;}JSONArray aliases=previous.optJSONArray("aliases");if(aliases==null)aliases=new JSONArray();String name=doc.getString("name");boolean seen=name.equals(previous.optString("name"));for(int i=0;i<aliases.length();i++)if(name.equals(aliases.optString(i)))seen=true;if(!seen&&aliases.length()<100)aliases.put(name);previous.put("aliases",aliases);save(previous);
    }
    JSONObject detail(String id)throws Exception{return read(id);}
    JSONArray related(String id)throws Exception{
        JSONObject doc=read(id);if(doc==null)return new JSONArray();JSONArray chunks=doc.getJSONArray("chunks");
        StringBuilder sample=new StringBuilder(doc.getString("name"));for(int i=0;i<Math.min(3,chunks.length());i++)sample.append(" ").append(chunks.getJSONObject(i).getString("text"));
        JSONArray result=new JSONArray();try{JSONArray hits=search(sample.toString(),10,demoDocument(doc));Set<String> seen=new HashSet<>();for(int i=0;i<hits.length();i++){JSONObject hit=hits.getJSONObject(i);if(!id.equals(hit.optString("id"))&&seen.add(hit.optString("id")))result.put(hit);}}catch(IOException ignored){}return result;
    }
    void mergeReviewed(String first,String second)throws Exception{
        JSONObject a=read(first),b=read(second);if(a==null||b==null||first.equals(second))throw new IOException("Choose two available entries");
        if(demoDocument(a)!=demoDocument(b))throw new IOException("Cannot mix demo and real evidence");
        if(a.has("origin")||b.has("origin")||a.has("webQuery")||b.has("webQuery"))throw new IOException("Merge only imported documents to preserve source deletion guarantees");
        JSONArray merged=new JSONArray();Set<String> seen=new HashSet<>();int chars=0;
        for(JSONObject original:new JSONObject[]{a,b}){JSONArray parts=original.getJSONArray("chunks");for(int i=0;i<parts.length();i++){JSONObject item=parts.getJSONObject(i);String value=item.getString("text");if(!seen.add(value))continue;chars+=value.length();if(chars>MAX_TEXT)throw new IOException("Combined entry exceeds text limit");String location=original.getString("name")+" · "+item.getString("location");merged.put(new JSONObject().put("text",value).put("location",location.substring(0,Math.min(160,location.length()))));}}
        String title="Merged · "+a.getString("name")+" + "+b.getString("name");storeImported(new JSONObject().put("id",UUID.randomUUID().toString()).put("name",title.substring(0,Math.min(160,title.length()))).put("chars",chars).put("chunks",merged).put("mergedFrom",new JSONArray().put(a.getString("name")).put(b.getString("name"))));
    }
    private void checkSpace(int chars)throws IOException{
        if(dir.getUsableSpace()<RESERVE+24L*chars)throw new IOException("Not enough free storage for the document and index (256 MB reserve)");
    }
    private void storeDocument(JSONObject doc)throws Exception{synchronized(LocalDocuments.class){
        String id=doc.getString("id");checkSpace(doc.getInt("chars"));
        try(SQLiteDatabase db=database()){
            try{save(doc);indexDocument(db,doc);}catch(Exception e){try{keys.deleteEntry(documentPrefix+id);file(id).delete();}catch(Exception ignored){}throw e;}
        }
    }}
    int count()throws Exception{try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT COUNT(*) FROM docs",null)){return c.moveToFirst()?c.getInt(0):0;}}
    static final String[] CATEGORIES={"All","Chats","Meetings","Web research","Confirmed knowledge","Imported documents"};
    static String category(JSONObject doc){
        String origin=doc.optString("origin");if(doc.optString("name").startsWith("Confirmed · "))return "Confirmed knowledge";if(origin.startsWith("chat:"))return "Chats";if(origin.startsWith("meeting:"))return "Meetings";if(origin.startsWith("web:")||origin.startsWith("wiki:")||doc.has("webQuery"))return "Web research";if(origin.startsWith("confirmed:"))return "Confirmed knowledge";return "Imported documents";
    }
    private static String topics(JSONObject doc){
        Map<String,Integer> words=tokens(doc.optString("name"));JSONArray chunks=doc.optJSONArray("chunks");if(chunks!=null)for(int i=0;i<Math.min(3,chunks.length());i++){JSONObject part=chunks.optJSONObject(i);if(part!=null)for(Map.Entry<String,Integer> word:tokens(part.optString("text")).entrySet())if(word.getKey().length()>3)words.merge(word.getKey(),word.getValue(),Integer::sum);}
        ArrayList<String> ranked=new ArrayList<>(words.keySet());ranked.removeIf(w->w.length()<4||Arrays.asList("meeting","transcript","conversation","unverified","section","notes","curated","user","response","source","retrieved").contains(w));ranked.sort((x,y)->{int cmp=Integer.compare(words.get(y),words.get(x));return cmp==0?x.compareTo(y):cmp;});return String.join(" · ",ranked.subList(0,Math.min(4,ranked.size())));
    }
    JSONArray browseCategory(String category,int offset,int limit)throws Exception{
        JSONArray list=new JSONArray();int skipped=0;try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT id FROM docs ORDER BY id",null)){
            while(c.moveToNext()&&list.length()<limit){JSONObject doc=read(c.getString(0));if(doc==null||!"All".equals(category)&&!category.equals(category(doc)))continue;if(skipped++<offset)continue;list.put(summary(doc));}
        }return list;
    }
    private JSONObject summary(JSONObject doc)throws Exception{return new JSONObject().put("id",doc.getString("id")).put("name",doc.getString("name")).put("chars",doc.getInt("chars")).put("chunks",doc.getJSONArray("chunks").length()).put("aliases",doc.optJSONArray("aliases")).put("category",category(doc)).put("topics",topics(doc));}
    void confirmKnowledge(String sourceId,String statement)throws Exception{
        JSONObject original=read(sourceId);if(original==null)throw new IOException("Source no longer exists");String value=statement.trim();if(value.isEmpty()||value.length()>4000)throw new IOException("Enter a concise confirmed statement");
        // Use the source origin so deleting its chat or meeting also deletes the confirmed derivative.
        String origin=original.optString("origin","confirmed:"+sourceId);
        importKnowledgeEntry(origin,"confirmed "+UUID.randomUUID(),"Confirmed · "+original.optString("name"),"User-confirmed statement (not independently verified): "+value+"\nSource: "+original.optString("name")+" · "+sourceId,"",demoDocument(original));
    }
    JSONArray summaries(int offset,int limit)throws Exception{
        JSONArray list=new JSONArray();try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT id FROM docs ORDER BY id LIMIT ? OFFSET ?",new String[]{String.valueOf(limit),String.valueOf(offset)})){
            while(c.moveToNext()){JSONObject doc=read(c.getString(0));if(doc!=null)list.put(summary(doc));}
        }return list;
    }
    JSONArray exportIndex()throws Exception{
        JSONArray result=new JSONArray();long bytes=0;for(String id:ids()){JSONObject doc=read(id);if(doc==null)continue;bytes+=doc.toString().getBytes(StandardCharsets.UTF_8).length;if(bytes>24L*1024*1024)throw new IOException("Document backup exceeds 24 MB of indexed text; export smaller libraries or retain original files separately");result.put(doc);}return result;
    }
    /** Transfer logical knowledge, never Keystore keys or encrypted database blobs. */
    JSONObject exportMigrationGraph()throws Exception{synchronized(LocalDocuments.class){
        JSONObject out=new JSONObject();JSONArray mentions=new JSONArray(),questions=new JSONArray(),aliases=new JSONArray(),scanned=new JSONArray(),models=new JSONArray();
        try(SQLiteDatabase db=database()){
            try(Cursor c=db.rawQuery("SELECT rowid,doc,part,span_start,span_end,kind FROM entity_mentions ORDER BY rowid",null)){while(c.moveToNext())mentions.put(new JSONArray().put(c.getLong(0)).put(c.getString(1)).put(c.getInt(2)).put(c.getInt(3)).put(c.getInt(4)).put(c.getInt(5)));}
            try(Cursor c=db.rawQuery("SELECT a,b,answer,answered_at FROM entity_questions",null)){while(c.moveToNext()){long a=c.getLong(0),b=c.getLong(1);JSONObject first=mentionById(db,a);if(first==null||mentionById(db,b)==null)throw new IOException("Missing reviewed source");questions.put(new JSONArray().put(a).put(b).put(c.isNull(2)?0:decryptAnswer(first.getString("id"),a,b,c.getBlob(2))).put(c.getLong(3)));}}
            try(Cursor c=db.rawQuery("SELECT mention,alias FROM entity_aliases",null)){while(c.moveToNext()){long row=c.getLong(0);JSONObject first=mentionById(db,row);if(first==null)throw new IOException("Missing alias source");byte[] blob=c.getBlob(1);Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(first.getString("id"),false),new GCMParameterSpec(128,Arrays.copyOf(blob,12)));cipher.updateAAD(aliasAad(row));aliases.put(new JSONArray().put(row).put(new String(cipher.doFinal(blob,12,blob.length-12),StandardCharsets.UTF_8)));}}
            try(Cursor c=db.rawQuery("SELECT doc FROM entity_v2_scanned",null)){while(c.moveToNext())scanned.put(c.getString(0));}
            try(Cursor c=db.rawQuery("SELECT doc,part,payload,state,attempts,retry_at FROM model_evidence",null)){while(c.moveToNext()){String id=c.getString(0);int part=c.getInt(1);models.put(new JSONArray().put(id).put(part).put(c.isNull(2)?JSONObject.NULL:openGraph(id,modelAad(part),c.getBlob(2))).put(c.getInt(3)).put(c.getInt(4)).put(c.getLong(5)));}}
        }
        return out.put("mentions",mentions).put("questions",questions).put("aliases",aliases).put("scanned",scanned).put("modelEvidence",models);
    }}
    void restoreMigrationDocuments(JSONArray docs)throws Exception{synchronized(LocalDocuments.class){
        for(int i=0;i<docs.length();i++){
            JSONObject doc=docs.getJSONObject(i);String id=valid(doc.getString("id"));int chars=doc.getInt("chars");JSONArray chunks=doc.getJSONArray("chunks");
            if(chars<=0||chars>MAX_TEXT||chunks.length()<1||chunks.length()>3000)throw new IOException("Invalid migration source");
            for(int j=0;j<chunks.length();j++)if(chunks.getJSONObject(j).getString("text").length()>600)throw new IOException("Invalid migration passage");
            JSONObject existing=read(id);if(existing!=null){if(!existing.toString().equals(doc.toString()))throw new IOException("Migration source ID conflict");continue;}
            storeDocument(doc);
        }
    }}
    void restoreMigrationGraph(JSONObject graph)throws Exception{synchronized(LocalDocuments.class){
        JSONArray mentions=graph.getJSONArray("mentions"),questions=graph.getJSONArray("questions"),aliases=graph.getJSONArray("aliases"),scanned=graph.getJSONArray("scanned"),models=graph.getJSONArray("modelEvidence");Map<Long,Long> mapped=new HashMap<>();
        try(SQLiteDatabase db=database()){
            db.beginTransaction();try{
                Mac mac=termMac();for(int i=0;i<mentions.length();i++){
                    JSONArray row=mentions.getJSONArray(i);String id=row.getString(1);int part=row.getInt(2),start=row.getInt(3),end=row.getInt(4),kind=row.getInt(5);JSONObject doc=read(id);if(doc==null)throw new IOException("Missing migration mention source");String value=doc.getJSONArray("chunks").getJSONObject(part).getString("text");
                    if(start<0||end<=start||end>value.length())throw new IOException("Invalid migration mention span");String tag=hash(mac,"entity-preview-v1:"+(demoDocument(doc)?"demo:":"real:")+EntityCandidates.normalize(value.substring(start,end)));
                    db.execSQL("INSERT OR IGNORE INTO entity_mentions(tag,doc,part,span_start,span_end,kind) VALUES(?,?,?,?,?,?)",new Object[]{tag,id,part,start,end,kind});
                    try(Cursor c=db.rawQuery("SELECT rowid FROM entity_mentions WHERE tag=? AND doc=? AND part=? AND span_start=?",new String[]{tag,id,Integer.toString(part),Integer.toString(start)})){if(!c.moveToFirst())throw new IOException("Mention remap failed");mapped.put(row.getLong(0),c.getLong(0));}
                }
                for(int i=0;i<scanned.length();i++){String id=scanned.getString(i);if(read(id)==null)throw new IOException("Missing scanned source");db.execSQL("INSERT OR IGNORE INTO entity_v2_scanned(doc) VALUES(?)",new Object[]{id});db.delete("graph_v2_scanned","doc=?",new String[]{id});}
                for(int i=0;i<models.length();i++){JSONArray row=models.getJSONArray(i);String id=row.getString(0);int part=row.getInt(1);if(read(id)==null)throw new IOException("Missing model evidence source");byte[] payload=row.isNull(2)?null:sealGraph(id,modelAad(part),row.getJSONObject(2));db.execSQL("INSERT OR REPLACE INTO model_evidence(doc,part,payload,state,attempts,retry_at) VALUES(?,?,?,?,?,?)",new Object[]{id,part,payload,row.getInt(3),row.getInt(4),row.getLong(5)});}
                for(int i=0;i<questions.length();i++){JSONArray q=questions.getJSONArray(i);Long x=mapped.get(q.getLong(0)),y=mapped.get(q.getLong(1));if(x==null||y==null||x.equals(y))throw new IOException("Decision remap failed");long a=Math.min(x,y),b=Math.max(x,y);JSONObject first=mentionById(db,a),second=mentionById(db,b);int answer=q.getInt(2);if(first==null||second==null||first.optBoolean("demo")!=second.optBoolean("demo")||answer<0||answer>3)throw new IOException("Invalid migrated decision");db.execSQL("INSERT OR REPLACE INTO entity_questions(a,b,answer,answered_at) VALUES(?,?,?,?)",new Object[]{a,b,answer==0?null:encryptAnswer(first.getString("id"),a,b,answer),q.getLong(3)});}
                for(int i=0;i<aliases.length();i++){JSONArray alias=aliases.getJSONArray(i);Long row=mapped.get(alias.getLong(0));if(row==null)throw new IOException("Alias remap failed");JSONObject mention=mentionById(db,row);String label=alias.getString(1);if(mention==null||label.length()>100)throw new IOException("Invalid migrated alias");Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(mention.getString("id"),false));cipher.updateAAD(aliasAad(row));byte[] enc=cipher.doFinal(label.getBytes(StandardCharsets.UTF_8));db.execSQL("INSERT OR REPLACE INTO entity_aliases(mention,alias,tag) VALUES(?,?,?)",new Object[]{row,ByteBuffer.allocate(12+enc.length).put(cipher.getIV()).put(enc).array(),hash(mac,"entity-preview-v1:"+(mention.optBoolean("demo")?"demo:":"real:")+EntityCandidates.normalize(label))});}
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
        }
    }}
    int restoreIndex(JSONArray incoming)throws Exception{
        int count=0;
        for(int i=0;i<incoming.length();i++){
            JSONObject d=incoming.getJSONObject(i);if(d.optString("origin").startsWith("chat:"))continue;int chars=d.getInt("chars");String name=d.getString("name");JSONArray chunks=d.getJSONArray("chunks");
            if(chars<=0||chars>MAX_TEXT||name.length()>160||chunks.length()<1||chunks.length()>3000)throw new IOException("Invalid document snapshot");
            long textSize=0;for(int j=0;j<chunks.length();j++){JSONObject c=chunks.getJSONObject(j);String value=c.getString("text");if(value.length()>600||c.getString("location").length()>160)throw new IOException("Invalid document excerpt");textSize+=value.length();}
            if(textSize>MAX_TEXT*2L)throw new IOException("Excessive document excerpts");
            String id=UUID.randomUUID().toString();JSONObject copy=new JSONObject().put("id",id).put("name",name).put("chars",chars).put("chunks",chunks);if(d.optString("origin").startsWith("web:"))copy.put("origin",d.optString("origin"));if(d.optString("webQuery").length()>0&&d.optString("webQuery").length()<=600&&d.optJSONArray("webSources")!=null&&d.optJSONArray("webSources").length()<=4){copy.put("webQuery",d.getString("webQuery")).put("webSources",d.getJSONArray("webSources")).put("retrievedAt",d.optLong("retrievedAt"));}storeDocument(copy);count++;
        }
        return count;
    }
    void delete(String id)throws Exception{synchronized(LocalDocuments.class){
        String alias=documentPrefix+valid(id);
        if(!qa)context.getSharedPreferences("web-curation",Context.MODE_PRIVATE).edit().remove(id).apply();
        JSONObject original=null;try{original=read(id);}catch(Exception ignored){}if(original!=null&&original.optString("name").startsWith("Web page · ")){String derived=UUID.nameUUIDFromBytes(("nemo-knowledge:"+original.optString("origin")+":summary:"+id).getBytes(StandardCharsets.UTF_8)).toString();if(!derived.equals(id)&&read(derived)!=null)delete(derived);}
        deleteConfirmations(id);
        keys.deleteEntry(alias);
        if(keys.containsAlias(alias))throw new IOException("Document key deletion not verified");
        file(id).delete();
        try(SQLiteDatabase db=database()){db.beginTransaction();try{removeIndex(db,id);db.setTransactionSuccessful();}finally{db.endTransaction();}}
    }}
    private void deleteConfirmations(String sourceId)throws Exception{
        ArrayList<String> matches=new ArrayList<>();try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT doc FROM origins WHERE origin=?",new String[]{hash(termMac(),"confirmed:"+sourceId)})){while(c.moveToNext())matches.add(c.getString(0));}
        for(String match:matches)if(!sourceId.equals(match))delete(match);
    }
    void clear()throws Exception{synchronized(LocalDocuments.class){
        ArrayList<String> aliases=Collections.list(keys.aliases());for(String alias:aliases)if(alias.startsWith(documentPrefix)||alias.equals(indexAlias))keys.deleteEntry(alias);
        for(String id:ids())file(id).delete();
        File index=new File(base,"document-index-v2.db");if(index.exists()&&!SQLiteDatabase.deleteDatabase(index))throw new IOException("Could not remove index");reconciled=false;indexKey=null;VectorCrypto.reset(context,qa);if(qa)webQueue().edit().clear().commit();
    }}
    boolean folderSeen(String signature)throws Exception{
        try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT 1 FROM folder_seen WHERE signature=?",new String[]{hash(termMac(),signature)})){return c.moveToFirst();}
    }
    void rememberFolder(String signature)throws Exception{
        try(SQLiteDatabase db=database()){db.execSQL("INSERT OR IGNORE INTO folder_seen(signature) VALUES(?)",new Object[]{hash(termMac(),signature)});}
    }
    private static String normalizeQuery(String s){return clean(s).toLowerCase(Locale.ROOT);}
    JSONObject cachedWeb(String query)throws Exception{
        try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT doc FROM web_cache WHERE cachekey=?",new String[]{hash(termMac(),normalizeQuery(query))})){
            if(c.moveToFirst()){JSONObject doc=read(c.getString(0));if(doc!=null&&doc.has("webSources"))return doc;}return null;
        }
    }
    private android.content.SharedPreferences webQueue(){return context.getSharedPreferences(qa?"orak-qa-web-curation":"web-curation",Context.MODE_PRIVATE);}
    void saveWeb(String query,JSONArray sources)throws Exception{
        JSONObject previous=cachedWeb(query);long now=System.currentTimeMillis();String date=new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.ROOT).format(new Date(now));JSONArray chunks=new JSONArray();int chars=0;
        String title="Web · "+clean(query);if(title.length()>160)title=title.substring(0,160);
        for(int i=0;i<sources.length();i++){JSONObject source=sources.getJSONObject(i);String url=source.optString("url");if(!WebRetrieval.safeLink(url))continue;
            if(source.optBoolean("pageFetched")){String page=source.optString("pageText"),canonical=WebRetrieval.canonical(url);String digest=java.util.UUID.nameUUIDFromBytes(page.getBytes(StandardCharsets.UTF_8)).toString();String origin="web:"+canonical;String part="page:"+digest;importKnowledgeEntry(origin,part,"Web page · "+source.optString("title"),"Retrieved "+date+"\n"+canonical+"\n\n"+page,url);
                String pageId=UUID.nameUUIDFromBytes(("nemo-knowledge:"+origin+":"+part).getBytes(StandardCharsets.UTF_8)).toString();if(!page.trim().isEmpty()&&!webQueue().edit().putLong(pageId,0).commit())throw new IOException("Web curation queue unavailable");}
            String body=query+" — "+source.optString("title")+" — "+source.optString("excerpt")+(source.optBoolean("pageFetched")?" — Full page indexed separately: "+WebRetrieval.canonical(url):"");chars+=body.length();int start=chunks.length();chunk(chunks,body,"Retrieved "+date+" · source "+(i+1));for(int j=start;j<chunks.length();j++)chunks.getJSONObject(j).put("url",url);
        }
        if(chunks.length()==0)return;
        String id=UUID.randomUUID().toString();storeDocument(new JSONObject().put("id",id).put("name",title).put("chars",chars).put("chunks",chunks).put("webQuery",query).put("webSources",WebRetrieval.citationCopy(sources)).put("retrievedAt",now));
        if(previous!=null)delete(previous.getString("id"));
    }
    int clearWebEntries()throws Exception{
        ArrayList<String> matching=new ArrayList<>();try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT doc FROM web_docs",null)){while(c.moveToNext())matching.add(c.getString(0));}
        for(String id:matching){delete(id);if(!webQueue().edit().remove(id).commit())throw new IOException("Web curation queue cleanup failed");}return matching.size();
    }
    void deleteOrigin(String origin)throws Exception{
        ArrayList<String> matches=new ArrayList<>();try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT doc FROM origins WHERE origin=?",new String[]{hash(termMac(),origin)})){while(c.moveToNext())matches.add(c.getString(0));}
        for(String id:matches)delete(id);
    }
    void deleteAllChatEntries()throws Exception{
        for(String id:ids()){JSONObject doc=read(id);if(doc!=null&&doc.optString("origin").startsWith("chat:"))delete(id);}
    }
    boolean hasKnowledgeEntry(String origin,String part)throws Exception{synchronized(LocalDocuments.class){
        String id=UUID.nameUUIDFromBytes(("nemo-knowledge:"+origin+":"+part).getBytes(StandardCharsets.UTF_8)).toString();
        try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT id FROM docs WHERE id=?",new String[]{id})){return c.moveToFirst()&&read(id)!=null;}
    }}
    void importKnowledgeEntry(String origin,String part,String name,String value,String url)throws Exception{importKnowledgeEntry(origin,part,name,value,url,false);}
    void importKnowledgeEntry(String origin,String part,String name,String value,String url,boolean demo)throws Exception{
        if(value.trim().isEmpty())return;if(value.length()>MAX_TEXT)throw new IOException("Knowledge entry too long");
        String id=UUID.nameUUIDFromBytes(("nemo-knowledge:"+origin+":"+part).getBytes(StandardCharsets.UTF_8)).toString();
        try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT id FROM docs WHERE id=?",new String[]{id})){if(c.moveToFirst()&&read(id)!=null)return;}
        JSONArray chunks=new JSONArray();chunk(chunks,value,part);if(WebRetrieval.safeLink(url))for(int i=0;i<chunks.length();i++)chunks.getJSONObject(i).put("url",url);
        storeDocument(new JSONObject().put("id",id).put("name",name.length()>160?name.substring(0,160):name).put("chars",value.length()).put("chunks",chunks).put("origin",origin).put("demo",demo));
    }
    void importNote(String name,String value)throws Exception{
        if(value.isEmpty()||value.length()>MAX_TEXT)throw new IOException("Note is empty or too long");
        JSONArray chunks=new JSONArray();chunk(chunks,value,"Meeting transcript");storeDocument(new JSONObject().put("id",UUID.randomUUID().toString()).put("name",name).put("chars",value.length()).put("chunks",chunks));
    }
    void importMeetingEntry(String meetingId,String kind,String name,String value)throws Exception{
        importMeetingEntry(meetingId,kind,name,value,name.startsWith("DEMO ·")||value.startsWith("FICTIONAL DEMO"));
    }
    int importMeetingEntry(String meetingId,String kind,String name,String value,boolean demo)throws Exception{
        if(value.trim().isEmpty())return 0;
        int added=0;
        for(int at=0,part=1;at<value.length();part++){int end=Math.min(at+Math.min(MAX_TEXT,400000),value.length());if(end<value.length()&&Character.isHighSurrogate(value.charAt(end-1)))end--;
            String id=UUID.nameUUIDFromBytes(("nemo-meeting:"+meetingId+":"+kind+":"+part).getBytes(StandardCharsets.UTF_8)).toString();
            try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT id FROM docs WHERE id=?",new String[]{id})){if(c.moveToFirst()&&read(id)!=null){at=end;continue;}}
            String text=value.substring(at,end);JSONArray chunks=new JSONArray();chunk(chunks,text,kind);storeDocument(new JSONObject().put("id",id).put("name",name+(value.length()>400000?" · part "+part:"")).put("chars",text.length()).put("chunks",chunks).put("origin","meeting:"+meetingId).put("demo",demo));added++;at=end;
        }
        return added;
    }
    /** Zero = missing transcript; one = searchable; two = graph projection complete. */
    int meetingSourceStatus(String meetingId,String value)throws Exception{synchronized(LocalDocuments.class){
        if(value.trim().isEmpty())return 0;int status=2;
        try(SQLiteDatabase db=database()){
            for(int at=0,part=1;at<value.length();part++){int end=Math.min(at+Math.min(MAX_TEXT,400000),value.length());if(end<value.length()&&Character.isHighSurrogate(value.charAt(end-1)))end--;String id=UUID.nameUUIDFromBytes(("nemo-meeting:"+meetingId+":transcript:"+part).getBytes(StandardCharsets.UTF_8)).toString();
                try(Cursor c=db.rawQuery("SELECT EXISTS(SELECT 1 FROM docs WHERE id=?),EXISTS(SELECT 1 FROM graph_v2_scanned WHERE doc=?)",new String[]{id,id})){if(!c.moveToFirst()||c.getInt(0)==0)return 0;if(c.getInt(1)==0)status=1;}at=end;}
        }return status;
    }}
    private static String clean(String s){return s.replaceAll("\\s+"," ").trim();}
    private static void chunk(JSONArray out,String text,String location)throws JSONException{
        String value=clean(text);int start=0,part=1;
        while(start<value.length()){
            int end=Math.min(value.length(),600+start);
            if(end<value.length()){int cut=value.lastIndexOf(' ',end);if(cut>start+300)end=cut;if(Character.isHighSurrogate(value.charAt(end-1)))end--;}
            String piece=value.substring(start,end).trim();
            if(!piece.isEmpty())out.put(new JSONObject().put("location",location+" · "+part++).put("text",piece));
            if(end==value.length())break;start=Math.max(start+1,end-90);if(Character.isLowSurrogate(value.charAt(start)))start++;
        }
    }
    private String readEpub(Uri uri)throws Exception{
        StringBuilder text=new StringBuilder();int entries=0;long total=0;
        try(InputStream raw=context.getContentResolver().openInputStream(uri)){
            if(raw==null)throw new IOException("Could not open EPUB");
            try(java.util.zip.ZipInputStream zip=new java.util.zip.ZipInputStream(new BufferedInputStream(raw))){
                java.util.zip.ZipEntry entry;byte[] buffer=new byte[8192];
                while((entry=zip.getNextEntry())!=null){if(++entries>2000)throw new IOException("Too many EPUB entries");
                    String name=entry.getName().toLowerCase(Locale.ROOT);boolean html=!entry.isDirectory()&&(name.endsWith(".xhtml")||name.endsWith(".html")||name.endsWith(".htm"));
                    ByteArrayOutputStream part=html?new ByteArrayOutputStream():null;int n;
                    while((n=zip.read(buffer))!=-1){total+=n;if(total>64L*1024*1024)throw new IOException("EPUB expands beyond 64 MB");if(html){if(part.size()+n>4*1024*1024)throw new IOException("EPUB section too large");part.write(buffer,0,n);}}
                    if(html){org.jsoup.nodes.Document doc=org.jsoup.Jsoup.parse(part.toString("UTF-8"));doc.select("script,style,nav,iframe").remove();String page=doc.text();if(text.length()+page.length()>MAX_TEXT)throw new IOException("EPUB exceeds 500,000 characters; split into smaller books");text.append("\n").append(page);}
                    zip.closeEntry();
                }
            }
        }
        return text.toString();
    }
    private String readText(Uri uri)throws Exception{
        try(InputStream in=context.getContentResolver().openInputStream(uri)){
            if(in==null)throw new IOException("Could not open document");ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
            while((n=in.read(buffer))!=-1){if(out.size()+n>MAX_TEXT*4)throw new IOException("Text file too large");out.write(buffer,0,n);}
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(out.toByteArray())).toString();
        }catch(CharacterCodingException e){throw new IOException("Text file must be UTF-8");}
    }
    private String ocrPage(PdfRenderer.Page page,TextRecognizer recognizer)throws Exception{
        double factor=Math.min(2.8,Math.sqrt(4000000.0/((double)page.getWidth()*page.getHeight())));
        int w=Math.max(1,(int)(page.getWidth()*factor)),h=Math.max(1,(int)(page.getHeight()*factor));
        Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.WHITE);
        Matrix matrix=new Matrix();matrix.setScale((float)factor,(float)factor);com.google.android.gms.tasks.Task<com.google.mlkit.vision.text.Text> task=null;
        try{page.render(bitmap,null,matrix,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);task=recognizer.process(InputImage.fromBitmap(bitmap,0));return Tasks.await(task,45,TimeUnit.SECONDS).getText();}
        catch(Exception e){throw new IOException("Offline OCR could not read a PDF page",e);}
        finally{if(task==null||task.isComplete())bitmap.recycle();else task.addOnCompleteListener(t->bitmap.recycle());}
    }
    private int readPdf(Uri uri,JSONArray chunks,java.util.function.Consumer<String> progress)throws Exception{
        ParcelFileDescriptor fd=context.getContentResolver().openFileDescriptor(uri,"r");
        if(fd==null)throw new IOException("Could not open local PDF");
        long size=fd.getStatSize();if(size<0||size>MAX_FILE){fd.close();throw new IOException("Use a downloaded PDF no larger than 24 MB");}
        PdfRenderer renderer;
        try{renderer=new PdfRenderer(fd);}catch(Exception e){fd.close();throw new IOException("PDF cannot be opened (encrypted, damaged or unsupported)");}
        int chars=0;TextRecognizer recognizer=null;
        try(PdfRenderer pdf=renderer){
            int pages=pdf.getPageCount();if(pages>MAX_PAGES)throw new IOException("PDF exceeds 400 pages; split it into parts");
            for(int i=0;i<pages;i++)try(PdfRenderer.Page page=pdf.openPage(i)){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Import cancelled");
                StringBuilder text=new StringBuilder();
                if(Build.VERSION.SDK_INT>=35)for(android.graphics.pdf.content.PdfPageTextContent content:page.getTextContents()){
                    String v=content.getText();if(v!=null){if(chars+text.length()+v.length()+1>MAX_TEXT)throw new IOException("PDF has too much text; split it");text.append(v).append(' ');}
                }
                boolean scanned=text.toString().trim().isEmpty();
                if(progress!=null)progress.accept((scanned?"Offline OCR":"Extracting text")+" · page "+(i+1)+"/"+pages);
                if(scanned){if(recognizer==null)recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);text.append(ocrPage(page,recognizer));}
                if(chars+text.length()>MAX_TEXT)throw new IOException("PDF has too much text; split it");
                chars+=text.length();chunk(chunks,text.toString(),"Page "+(i+1)+(scanned?" (OCR)":""));
            }
        }finally{if(recognizer!=null)recognizer.close();}
        return chars;
    }
    private int importWikipediaPack(Uri uri,java.util.function.Consumer<String> progress)throws Exception{
        int imported=0;long read=0;try(InputStream in=context.getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Cannot open knowledge pack");try(BufferedReader reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){
            String line;while((line=reader.readLine())!=null){read+=line.getBytes(StandardCharsets.UTF_8).length+1;if(read>MAX_FILE||imported>=1000)throw new IOException("Pack limit reached; split the pack. Earlier articles were retained.");if(line.trim().isEmpty())continue;if(line.length()>MAX_TEXT+4096)throw new IOException("Article exceeds text limit; earlier articles were retained");JSONObject article=new JSONObject(line);String title=clean(article.optString("title")),body=article.optString("text"),url=article.optString("url");java.net.URI source=new java.net.URI(url);String host=source.getHost();if(title.isEmpty()||body.trim().isEmpty()||body.length()>MAX_TEXT-1000||!WebRetrieval.safeLink(url)||host==null||!(host.equals("wikipedia.org")||host.endsWith(".wikipedia.org")))throw new IOException("Expected Wikipedia title, text and article URL; earlier articles retained");
            String attribution="Wikipedia contributors · CC BY-SA 4.0 (check original article for attribution and licensing)\n"+url+"\n"+article.optString("revision","Revision not supplied")+"\n\n";
            importKnowledgeEntry("wiki:"+url,"article:"+article.optString("revision","unspecified"),"Wikipedia · "+title,attribution+body,url);imported++;if(progress!=null)progress.accept("Wikipedia articles indexed · "+imported);
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Pack import interrupted; completed articles retained");
        }}}if(imported==0)throw new IOException("No articles in pack");return imported;
    }
    String importDocument(Uri uri,java.util.function.Consumer<String> progress)throws Exception{
        if(uri==null||!"content".equals(uri.getScheme()))throw new IOException("Choose a file with Android's document picker");
        ContentResolver resolver=context.getContentResolver();String name="Document";long size=-1;
        try(Cursor c=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
            if(c!=null&&c.moveToFirst()){if(!c.isNull(0))name=c.getString(0);if(!c.isNull(1))size=c.getLong(1);}
        }
        if(size>MAX_FILE)throw new IOException("Files must be 24 MB or smaller");
        String mime=resolver.getType(uri),lower=name.toLowerCase(Locale.ROOT);name=clean(name);if(name.length()>160)name=name.substring(0,160);
        if(lower.endsWith(".jsonl")){int imported=importWikipediaPack(uri,progress);return name+" · "+imported+" Wikipedia articles";}
        JSONArray chunks=new JSONArray();int chars;
        if("application/pdf".equals(mime)||lower.endsWith(".pdf"))chars=readPdf(uri,chunks,progress);
        else if(lower.endsWith(".epub")||"application/epub+zip".equals(mime)){String raw=readEpub(uri);chars=raw.length();chunk(chunks,raw,"EPUB text");}
        else if(lower.endsWith(".txt")||lower.endsWith(".md")||lower.endsWith(".markdown")||"text/plain".equals(mime)||"text/markdown".equals(mime)){
            String raw=readText(uri);chars=raw.length();if(chars>MAX_TEXT)throw new IOException("Text exceeds 500,000 characters; split it");chunk(chunks,raw,"Section");
        }else throw new IOException("Use PDF, EPUB, UTF-8 TXT or Markdown");
        if(chunks.length()==0)throw new IOException("No searchable text was found, including after offline OCR.");
        String id=UUID.randomUUID().toString();
        storeImported(new JSONObject().put("id",id).put("name",name).put("chars",chars).put("chunks",chunks));
        return name;
    }
    /** Tutorial fixtures go through the production PDF/UTF-8 extraction code, not a canned document. */
    String importTutorialAsset(String origin,String asset,String title,java.util.function.Consumer<String> progress)throws Exception{
        String id=UUID.nameUUIDFromBytes(("nemo-knowledge:"+origin+":asset-v1").getBytes(StandardCharsets.UTF_8)).toString();
        if(hasKnowledgeEntry(origin,"asset-v1"))return id;
        File temp=File.createTempFile("orak-tutorial-",asset.endsWith(".pdf")?".pdf":".txt",context.getCacheDir());
        try{
            try(InputStream input=context.getAssets().open(asset);OutputStream output=new FileOutputStream(temp)){byte[] buffer=new byte[8192];int n,total=0;while((n=input.read(buffer))!=-1){total+=n;if(total>MAX_FILE)throw new IOException("Tutorial asset exceeds size limit");output.write(buffer,0,n);}}
            Uri uri=Uri.fromFile(temp);JSONArray chunks=new JSONArray();int chars;
            if(asset.endsWith(".pdf"))chars=readPdf(uri,chunks,progress);else{String raw=readText(uri);chars=raw.length();if(chars>MAX_TEXT)throw new IOException("Tutorial text too long");chunk(chunks,raw,"Section");}
            if(chunks.length()==0)throw new IOException("Tutorial fixture contains no searchable text");
            storeDocument(new JSONObject().put("id",id).put("name","DEMO · "+title).put("origin",origin).put("demo",true).put("chars",chars).put("chunks",chunks));return id;
        }finally{temp.delete();}
    }
    private static Map<String,Integer> tokens(String value){
        Map<String,Integer> map=new HashMap<>();Matcher m=TERMS.matcher(value.toLowerCase(Locale.ROOT));while(m.find()){String w=m.group();if(w.length()>1&&!STOP.contains(w))map.put(w,map.getOrDefault(w,0)+1);}return map;
    }
    private static final class Match{
        final String id;final int part;double score;Match(String id,int part){this.id=id;this.part=part;}
    }
    private static void keep(PriorityQueue<Match> top,Match item){
        if(item==null)return;if(top.size()<64)top.add(item);else if(item.score>top.peek().score){top.poll();top.add(item);}
    }
    JSONArray search(String query)throws Exception{return search(query,3);}
    JSONArray search(String query,int limit)throws Exception{return search(query,limit,demoQuery(query));}
    JSONArray search(String query,int limit,boolean demo)throws Exception{return search(query,limit,demo,false);}
    private JSONArray search(String query,int limit,boolean demo,boolean primary)throws Exception{
        String scopeTable=primary?"answer_scopes":"source_scopes";
        Map<String,Integer> terms=tokens(query);
        // Explicit scope is a filter, not evidence that every fictional passage answers this question.
        if(primary){terms.remove("demo");terms.remove("fictional");}
        if(terms.isEmpty())throw new IOException("Use a more specific document question");
        PriorityQueue<Match> top=new PriorityQueue<>(Comparator.comparingDouble(m->m.score));
        try(SQLiteDatabase db=database()){
            Mac mac=termMac();List<String> tags=new ArrayList<>();for(String term:new TreeSet<>(terms.keySet())){tags.add(hash(mac,term));if(tags.size()==48)break;}
            String placeholders=String.join(",",Collections.nCopies(tags.size(),"?"));String scope=scopeTag(mac,demo);tags.add(scope);String[] args=tags.toArray(new String[0]);
            long count=0;double avg=1;
            try(Cursor c=db.rawQuery("SELECT COUNT(*),COALESCE(AVG(c.len),1) FROM chunks c JOIN "+scopeTable+" s ON c.doc=s.doc WHERE s.tag=?",new String[]{scope})){if(c.moveToFirst()){count=c.getLong(0);avg=Math.max(1,c.getDouble(1));}}
            Map<String,Double> idf=new HashMap<>();
            try(Cursor c=db.rawQuery("SELECT p.term,COUNT(*) FROM postings p JOIN "+scopeTable+" s ON p.doc=s.doc WHERE p.term IN ("+placeholders+") AND s.tag=? GROUP BY p.term",args)){while(c.moveToNext()){long df=c.getLong(1);idf.put(c.getString(0),Math.log(1+(count-df+.5)/(df+.5)));}}
            Match current=null;
            try(Cursor c=db.rawQuery("SELECT p.doc,p.part,p.term,p.tf,c.len FROM postings p JOIN chunks c ON c.doc=p.doc AND c.part=p.part JOIN "+scopeTable+" s ON p.doc=s.doc WHERE p.term IN ("+placeholders+") AND s.tag=? ORDER BY p.doc,p.part",args)){
                while(c.moveToNext()){String id=c.getString(0);int part=c.getInt(1);if(current==null||!id.equals(current.id)||part!=current.part){keep(top,current);current=new Match(id,part);}
                    double tf=c.getDouble(3),length=c.getDouble(4);current.score+=idf.getOrDefault(c.getString(2),0.0)*tf*2.2/(tf+1.2*(.25+.75*length/avg));}
                keep(top,current);
            }
        }
        ArrayList<Match> ranked=new ArrayList<>(top);ranked.sort((a,b)->Double.compare(b.score,a.score));JSONArray result=new JSONArray();Set<String> unique=new HashSet<>();
        String lastId=null;JSONObject doc=null;
        for(Match m:ranked){if(!m.id.equals(lastId)){doc=read(m.id);lastId=m.id;}if(doc==null||demoDocument(doc)!=demo||(primary&&!primarySource(doc)))continue;JSONObject row=doc.getJSONArray("chunks").getJSONObject(m.part);String excerpt=row.getString("text");if(!unique.add(excerpt))continue;
            JSONObject hit=new JSONObject().put("id",m.id).put("part",m.part).put("title",doc.getString("name")).put("location",row.getString("location")).put("excerpt",excerpt);if(WebRetrieval.safeLink(row.optString("url")))hit.put("url",row.getString("url"));result.put(hit);if(result.length()>=Math.max(1,Math.min(30,limit)))break;}
        if(result.length()==0)throw new IOException("No relevant text in your local library; try other search terms");return result;
    }
    private static final int ENTITY_LIMIT=50000;
    /** Local candidate index: HMAC spelling keys and source offsets only; labels remain in encrypted documents. */
    int indexEntityBatch(int maxDocs)throws Exception{return indexEntityBatch(maxDocs,stage->{});}
    int indexEntityBatch(int maxDocs,java.util.function.Consumer<String> stage)throws Exception{return indexEntityBatch(maxDocs,stage,null);}
    int indexEntityBatch(int maxDocs,java.util.function.Consumer<String> stage,Collection<String> only)throws Exception{synchronized(LocalDocuments.class){
        if(only!=null&&only.isEmpty())return 0;
        if(dir.getUsableSpace()<RESERVE+4L*1024*1024)return 0;
        ArrayList<String> pending=new ArrayList<>();ArrayList<String> args=new ArrayList<>();String scope="";if(only!=null){args.addAll(only);scope=" AND id IN ("+String.join(",",Collections.nCopies(only.size(),"?"))+")";}args.add(String.valueOf(Math.max(1,Math.min(20,maxDocs))));try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT id FROM docs WHERE id NOT IN (SELECT doc FROM entity_v2_scanned)"+scope+" ORDER BY id LIMIT ?",args.toArray(new String[0]))){while(c.moveToNext())pending.add(c.getString(0));}
        int processed=0;try(SQLiteDatabase db=database()){
            int count=0;try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM entity_mentions",null)){if(c.moveToFirst())count=c.getInt(0);}
            Mac mac=termMac();for(String id:pending){if(count>=ENTITY_LIMIT||Thread.currentThread().isInterrupted())break;JSONObject doc=read(id);if(doc==null)continue;String name=doc.optString("name");String origin=doc.optString("origin");JSONArray parts=doc.optJSONArray("chunks");if(parts==null)continue;boolean demo=demoDocument(doc);stage.accept("Entity extraction · "+name);
                db.beginTransaction();try{
                    boolean derived=name.contains(" · AI notes")||name.startsWith("AI notes")||name.startsWith("Web summary ·")||name.startsWith("Web AI notes ·")||name.startsWith("Confirmed · ");
                    if(!derived)for(int i=0;i<parts.length()&&count<ENTITY_LIMIT;i++){
                        JSONObject part=parts.optJSONObject(i);if(part==null)continue;String value=part.optString("text");String location=part.optString("location").toLowerCase(Locale.ROOT);if(location.contains("ai notes")||location.contains("summary"))continue;
                        // Chat documents may contain both user and AI text: candidates remain source mentions, not verified claims.
                        for(EntityCandidates.Mention m:EntityCandidates.extract(value)){if(count>=ENTITY_LIMIT)break;String tag=hash(mac,"entity-preview-v1:"+(demo?"demo:":"real:")+EntityCandidates.normalize(m.label));int kind=EntityCandidates.kind(m.type);try(android.database.sqlite.SQLiteStatement insert=db.compileStatement("INSERT OR IGNORE INTO entity_mentions(tag,doc,part,span_start,span_end,kind) VALUES(?,?,?,?,?,?)")){insert.bindString(1,tag);insert.bindString(2,id);insert.bindLong(3,i);insert.bindLong(4,m.start);insert.bindLong(5,m.end);insert.bindLong(6,kind);if(insert.executeInsert()!=-1)count++;else if(kind!=0)db.execSQL("UPDATE entity_mentions SET kind=? WHERE tag=? AND doc=? AND part=? AND span_start=? AND kind IN (0,3)",new Object[]{kind,tag,id,i,m.start});}}
                    }stage.accept("Entity resolution · "+name);queueEntityQuestions(db,id);db.execSQL("INSERT OR IGNORE INTO entity_scanned(doc) VALUES(?)",new Object[]{id});db.execSQL("INSERT OR IGNORE INTO entity_v2_scanned(doc) VALUES(?)",new Object[]{id});db.delete("graph_v2_scanned","doc=?",new String[]{id});db.setTransactionSuccessful();processed++;
                }finally{db.endTransaction();}
            }
        }return processed;
    }}
    int[] entityCounts()throws Exception{synchronized(LocalDocuments.class){try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT (SELECT COUNT(*) FROM entity_v2_scanned),(SELECT COUNT(*) FROM docs),(SELECT COUNT(*) FROM entity_mentions)",null)){return c.moveToFirst()?new int[]{c.getInt(0),c.getInt(1),c.getInt(2)}:new int[]{0,0,0};}}}
    private JSONObject entityEvidenceRow(String tag,String id,int part,int start,int end,int kind)throws Exception{
        return entityEvidenceRow(tag,id,part,start,end,kind,read(id));
    }
    private JSONObject entityEvidenceRow(String tag,String id,int part,int start,int end,int kind,JSONObject doc)throws Exception{
        if(doc==null)return null;JSONArray chunks=doc.optJSONArray("chunks");JSONObject chunk=chunks==null?null:chunks.optJSONObject(part);if(chunk==null)return null;String value=chunk.optString("text");if(start<0||end>value.length()||start>=end)return null;String name=doc.optString("name");String label=value.substring(start,end);boolean demo=demoDocument(doc);
        return new JSONObject().put("observedAt",doc.optLong("observedAt",doc.optLong("retrievedAt",0))).put("tag",tag).put("id",id).put("part",part).put("title",name).put("label",label).put("kind",EntityCandidates.kindLabel(kind)).put("confidence",EntityCandidates.confidence(kind)).put("kindCode",kind).put("demo",demo).put("location",chunk.optString("location")).put("excerpt",value).put("spanStart",start).put("spanEnd",end).put("context",value.substring(Math.max(0,start-150),Math.min(value.length(),end+150)));
    }
    JSONArray entityGroups(int limit)throws Exception{synchronized(LocalDocuments.class){
        JSONArray result=new JSONArray();try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT m.tag,m.doc,m.part,m.span_start,m.span_end,m.kind,g.n FROM entity_mentions m JOIN (SELECT tag,MIN(rowid) AS rid,COUNT(DISTINCT doc) AS n FROM entity_mentions GROUP BY tag ORDER BY n DESC,tag LIMIT ?) g ON m.rowid=g.rid ORDER BY g.n DESC,m.tag",new String[]{String.valueOf(Math.min(100,Math.max(1,limit)))})){while(c.moveToNext()){JSONObject row=entityEvidenceRow(c.getString(0),c.getString(1),c.getInt(2),c.getInt(3),c.getInt(4),c.getInt(5));if(row!=null)result.put(row.put("sourceCount",c.getInt(6)));}}return result;
    }}
    JSONArray entityEvidence(String tag,int limit)throws Exception{synchronized(LocalDocuments.class){
        JSONArray result=new JSONArray();try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT doc,part,span_start,span_end,kind FROM entity_mentions WHERE tag=? ORDER BY doc,part,span_start LIMIT ?",new String[]{tag,String.valueOf(Math.min(50,Math.max(1,limit)))})){while(c.moveToNext()){JSONObject row=entityEvidenceRow(tag,c.getString(0),c.getInt(1),c.getInt(2),c.getInt(3),c.getInt(4));if(row!=null)result.put(row);}}return result;
    }}
    // Request-local cache only, under the same vault lock; no cached plaintext survives the operation.
    private JSONObject cachedDocument(Map<String,JSONObject> docs,String id)throws Exception{
        if(!docs.containsKey(id))docs.put(id,read(id));return docs.get(id);
    }
    private JSONObject mentionRow(Cursor c,Map<String,JSONObject> docs,Mac mac)throws Exception{
        String id=c.getString(2);JSONObject row=entityEvidenceRow(c.getString(1),id,c.getInt(3),c.getInt(4),c.getInt(5),c.getInt(6),cachedDocument(docs,id));
        if(row==null)return null;row.put("row",c.getLong(0));
        if(mac!=null)row.put("entityId",hash(mac,"entity-mention-v2:"+row.optString("id")+":"+row.optInt("part")+":"+c.getInt(4)+":"+c.getInt(5)+":"+c.getString(1)));
        return row;
    }
    private JSONArray mentionRows(SQLiteDatabase db,String where,String[] args)throws Exception{return mentionRows(db,where,args,new HashMap<>(),termMac());}
    private JSONArray mentionRows(SQLiteDatabase db,String where,String[] args,Map<String,JSONObject> docs,Mac mac)throws Exception{
        JSONArray rows=new JSONArray();try(Cursor c=db.rawQuery("SELECT rowid,tag,doc,part,span_start,span_end,kind FROM entity_mentions "+where,args)){while(c.moveToNext()){JSONObject row=mentionRow(c,docs,mac);if(row!=null)rows.put(row);}}return rows;
    }

    private static boolean compatibleCandidates(JSONObject a,JSONObject b){
        if(a.optBoolean("demo")!=b.optBoolean("demo"))return false;
        int x=a.optInt("kindCode"),y=b.optInt("kindCode");
        if(x==6||y==6)return false;if(x!=0&&y!=0&&x!=y&&!(x==3&&y==4)&&!(x==4&&y==3))return false;
        return EntityCandidates.resembles(a.optString("label"),b.optString("label"));
    }
    private static String questionKey(JSONObject a,JSONObject b){
        String x=a.optString("id")+":"+a.optString("tag"),y=b.optString("id")+":"+b.optString("tag");
        return x.compareTo(y)<=0?x+"|"+y:y+"|"+x;
    }
    private int enqueueCandidate(SQLiteDatabase db,JSONObject a,JSONObject b,Set<String> seen)throws Exception{
        if(!compatibleCandidates(a,b))return 0;long x=a.optLong("row"),y=b.optLong("row");if(x==y)return 0;
        // Exact context duplicates from overlapping windows do not constitute fresh evidence.
        if(a.optString("id").equals(b.optString("id"))&&a.optString("tag").equals(b.optString("tag"))){
            if(a.optInt("part")==b.optInt("part")||a.optString("context").contains(b.optString("context"))||b.optString("context").contains(a.optString("context")))return 0;
        }
        if(!seen.add(questionKey(a,b)))return 0;
        try(android.database.sqlite.SQLiteStatement stmt=db.compileStatement("INSERT OR IGNORE INTO entity_questions(a,b) VALUES(?,?)")){
            stmt.bindLong(1,Math.min(x,y));stmt.bindLong(2,Math.max(x,y));return stmt.executeInsert()==-1?0:1;
        }
    }
    /** One question per source pair and candidate spelling; new sources stay separate until reviewed. */
    private void queueEntityQuestions(SQLiteDatabase db,String id)throws Exception{
        Set<String> seen=new HashSet<>();ArrayList<long[]> redundant=new ArrayList<>();int existing=0;
        try(Cursor c=db.rawQuery("SELECT m.doc,m.tag,n.doc,n.tag,q.a,q.b,q.answer FROM entity_questions q JOIN entity_mentions m ON m.rowid=q.a JOIN entity_mentions n ON n.rowid=q.b ORDER BY (q.answer IS NULL),q.a,q.b",null)){
            while(c.moveToNext()){String x=c.getString(0)+":"+c.getString(1),y=c.getString(2)+":"+c.getString(3);boolean fresh=seen.add(x.compareTo(y)<=0?x+"|"+y:y+"|"+x);if(!fresh&&c.isNull(6))redundant.add(new long[]{c.getLong(4),c.getLong(5)});else if(c.isNull(6))existing++;}
        }
        for(long[] pair:redundant)db.execSQL("DELETE FROM entity_questions WHERE a=? AND b=? AND answer IS NULL",new Object[]{pair[0],pair[1]});if(existing>=2000)return;
        Map<String,JSONObject> docs=new HashMap<>();Mac mac=null; // Internal comparison needs neither a public ID nor a Keystore HMAC per mention.
        JSONArray fresh=mentionRows(db,"WHERE doc=? AND kind<>6 GROUP BY part,tag ORDER BY MIN(rowid) LIMIT 48",new String[]{id},docs,mac);
        JSONArray prior=mentionRows(db,"WHERE doc<>? AND kind<>6 GROUP BY doc,tag ORDER BY MAX(rowid) DESC LIMIT 120",new String[]{id},docs,mac);
        for(int i=0;i<fresh.length()&&existing<2000;i++){
            JSONObject a=fresh.getJSONObject(i);
            for(int j=i+1;j<fresh.length()&&existing<2000;j++)existing+=enqueueCandidate(db,a,fresh.getJSONObject(j),seen);
            JSONArray exact=mentionRows(db,"WHERE doc<>? AND tag=? GROUP BY doc ORDER BY MAX(rowid) DESC LIMIT 12",new String[]{id,a.optString("tag")},docs,mac);int added=0;for(int j=0;j<exact.length()&&added<3&&existing<2000;j++){int n=enqueueCandidate(db,a,exact.getJSONObject(j),seen);added+=n;existing+=n;}for(int j=0;j<prior.length()&&added<3&&existing<2000;j++){int n=enqueueCandidate(db,a,prior.getJSONObject(j),seen);added+=n;existing+=n;}
        }
    }
    private JSONObject mentionById(SQLiteDatabase db,long row)throws Exception{
        JSONArray rows=mentionRows(db,"WHERE rowid=?",new String[]{String.valueOf(row)});return rows.optJSONObject(0);
    }
    private byte[] questionAad(long a,long b){return ("entity-question-v1:"+a+":"+b).getBytes(StandardCharsets.UTF_8);}
    private byte[] encryptAnswer(String doc,long a,long b,int answer)throws Exception{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(doc,false));cipher.updateAAD(questionAad(a,b));byte[] enc=cipher.doFinal(new byte[]{(byte)answer});return ByteBuffer.allocate(12+enc.length).put(cipher.getIV()).put(enc).array();
    }
    private int decryptAnswer(String doc,long a,long b,byte[] blob)throws Exception{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(doc,false),new GCMParameterSpec(128,Arrays.copyOf(blob,12)));cipher.updateAAD(questionAad(a,b));return cipher.doFinal(blob,12,blob.length-12)[0];
    }
    JSONArray entityQuestions(boolean reviewed)throws Exception{synchronized(LocalDocuments.class){
        JSONArray out=new JSONArray();Map<String,JSONObject> docs=new HashMap<>();try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT a,b,answer,answered_at FROM entity_questions WHERE answer IS "+(reviewed?"NOT NULL":"NULL")+" ORDER BY "+(reviewed?"answered_at DESC":"(SELECT COUNT(*) FROM entity_mentions WHERE tag=(SELECT tag FROM entity_mentions WHERE rowid=a)) DESC,a,b")+" LIMIT 50",null)){
            Mac mac=termMac();while(c.moveToNext()){long a=c.getLong(0),b=c.getLong(1);JSONObject first=mentionRows(db,"WHERE rowid=?",new String[]{String.valueOf(a)},docs,mac).optJSONObject(0),second=mentionRows(db,"WHERE rowid=?",new String[]{String.valueOf(b)},docs,mac).optJSONObject(0);if(first==null||second==null)continue;int answer=c.isNull(2)?0:decryptAnswer(first.getString("id"),a,b,c.getBlob(2));out.put(new JSONObject().put("a",first).put("b",second).put("answer",answer).put("answeredAt",c.getLong(3)).put("uncertainty",first.optString("tag").equals(second.optString("tag"))?"Identical spelling, distinct source mentions":"Similar spelling, identity unconfirmed"));}
        }return out;
    }}
    int pendingEntityQuestions()throws Exception{synchronized(LocalDocuments.class){try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT COUNT(*) FROM entity_questions WHERE answer IS NULL",null)){return c.moveToFirst()?c.getInt(0):0;}}}
    void answerEntityQuestion(long a,long b,int answer)throws Exception{synchronized(LocalDocuments.class){
        if(answer<0||answer>3||a>=b)throw new IOException("Invalid entity decision");try(SQLiteDatabase db=database()){
            JSONObject first=mentionById(db,a),second=mentionById(db,b);if(first==null||second==null)throw new IOException("Source removed");if(first.optBoolean("demo")!=second.optBoolean("demo"))throw new IOException("Cannot merge demo and real identities");
            byte[] encrypted=answer==0?null:encryptAnswer(first.getString("id"),a,b,answer);
            db.execSQL("UPDATE entity_questions SET answer=?,answered_at=? WHERE a=? AND b=?",new Object[]{encrypted,answer==0?0L:System.currentTimeMillis(),a,b});
        }
    }}


    private byte[] sealGraph(String doc,String aad,JSONObject value)throws Exception{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(doc,false));cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));byte[] enc=cipher.doFinal(value.toString().getBytes(StandardCharsets.UTF_8));return ByteBuffer.allocate(12+enc.length).put(cipher.getIV()).put(enc).array();
    }
    private JSONObject openGraph(String doc,String aad,byte[] blob)throws Exception{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(doc,false),new GCMParameterSpec(128,Arrays.copyOf(blob,12)));cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));byte[] plain=cipher.doFinal(blob,12,blob.length-12);try{return new JSONObject(new String(plain,StandardCharsets.UTF_8));}finally{Arrays.fill(plain,(byte)0);}
    }
    private static String relationAad(long a,long b){return "relation-v2:"+a+":"+b;}
    private static String claimAad(int part,int seq){return "claim-v2:"+part+":"+seq;}
    private static boolean sourcePassage(JSONObject doc,JSONObject part){
        String name=doc.optString("name"),location=part.optString("location").toLowerCase(Locale.ROOT);
        return !doc.optString("origin").startsWith("chat:")&&!name.contains(" · AI notes")&&!name.startsWith("AI notes")&&!name.startsWith("Web summary ·")&&!name.startsWith("Web AI notes ·")&&!location.contains("ai notes")&&!location.contains("summary");
    }
    /** Incremental graph projection; directed relation/claim payloads encrypted with source key.
     * Only opaque row pointers, keyed topic hashes and passage indexes remain queryable. */
    int indexGraphBatch(int maxDocs)throws Exception{return indexGraphBatch(maxDocs,stage->{});}
    int indexGraphBatch(int maxDocs,java.util.function.Consumer<String> stage)throws Exception{return indexGraphBatch(maxDocs,stage,null);}
    int indexGraphBatch(int maxDocs,java.util.function.Consumer<String> stage,Collection<String> only)throws Exception{synchronized(LocalDocuments.class){
        if(only!=null&&only.isEmpty())return 0;
        int count=0;if(dir.getUsableSpace()<RESERVE+4L*1024*1024)return count;
        try(SQLiteDatabase db=database()){
            ArrayList<String> pending=new ArrayList<>();
            ArrayList<String> args=new ArrayList<>();String scope="";if(only!=null){args.addAll(only);scope=" AND doc IN ("+String.join(",",Collections.nCopies(only.size(),"?"))+")";}args.add(String.valueOf(Math.max(1,Math.min(10,maxDocs))));try(Cursor c=db.rawQuery("SELECT doc FROM entity_v2_scanned WHERE doc NOT IN (SELECT doc FROM graph_v2_scanned)"+scope+" ORDER BY doc LIMIT ?",args.toArray(new String[0]))){while(c.moveToNext())pending.add(c.getString(0));}
            for(String id:pending){
                JSONObject doc=read(id);if(doc==null)continue;JSONArray chunks=doc.getJSONArray("chunks");if(chunks.length()==0)continue;
                String topic=KnowledgeEvidence.topic(doc.optString("name"),chunks.getJSONObject(0).optString("text"));boolean demo=demoDocument(doc);stage.accept("Knowledge graph · "+doc.optString("name"));
                db.beginTransaction();try{
                    db.delete("graph_edges","doc=?",new String[]{id});db.delete("graph_relations","doc=?",new String[]{id});db.delete("knowledge_claims","doc=?",new String[]{id});
                    try(Cursor c=db.rawQuery("SELECT rowid,part,span_start,span_end FROM entity_mentions WHERE doc=? ORDER BY part,span_start,span_end DESC,rowid",new String[]{id})){
                        long previous=-1;int part=-1,previousStart=-1,previousEnd=-1;String value="";
                        while(c.moveToNext()){long row=c.getLong(0);int p=c.getInt(1),a=c.getInt(2),b=c.getInt(3);
                            if(p!=part){previous=-1;part=p;value=chunks.getJSONObject(p).optString("text");}
                            // Older overlapping candidates remain available for existing reviews, but not relation extraction.
                            if(previous>=0&&a<previousEnd)continue;
                            if(previous>=0){db.execSQL("INSERT OR IGNORE INTO graph_edges(a,b,doc,part) VALUES(?,?,?,?)",new Object[]{previous,row,id,p});
                                if(a>=previousEnd&&a-previousEnd<=50&&b<=value.length()&&previousStart>=0){
                                    String predicate=KnowledgeEvidence.predicate(value.substring(previousEnd,a));
                                    if(!predicate.isEmpty()){
                                        JSONObject relation=new JSONObject().put("predicate",predicate).put("quote",value.substring(previousStart,b)).put("status","Unverified source wording").put("from",previousStart).put("to",b);
                                        db.execSQL("INSERT OR REPLACE INTO graph_relations(a,b,doc,part,payload) VALUES(?,?,?,?,?)",new Object[]{previous,row,id,p,sealGraph(id,relationAad(previous,row),relation)});
                                    }
                                }
                            }previous=row;previousStart=a;previousEnd=b;
                        }
                    }
                    stage.accept("Temporal evidence extraction · "+doc.optString("name"));int total=0;Mac mac=termMac();for(int i=0;i<chunks.length()&&total<300;i++){
                        JSONObject chunk=chunks.getJSONObject(i);if(!sourcePassage(doc,chunk))continue;int seq=0;
                        String value=chunk.optString("text");
                        for(KnowledgeEvidence.Claim claim:KnowledgeEvidence.extract(topic.isEmpty()?doc.optString("name"):topic,value)){
                            if(total>=300||seq>=16)break;JSONObject payload=new JSONObject().put("topic",claim.topic).put("property",claim.property).put("value",claim.value).put("eventDate",claim.date).put("assertionStatus",claim.status).put("quote",claim.quote).put("spanStart",claim.start).put("spanEnd",claim.end).put("sourceRole",doc.optString("origin").startsWith("chat:")?"Conversation · user/AI wording unverified":"Original indexed source").put("demo",demo);
                            String tag=hash(mac,"claim-topic-v2:"+(demo?"demo:":"real:")+(topic.isEmpty()?id:EntityCandidates.normalize(topic)));
                            db.execSQL("INSERT INTO knowledge_claims(doc,part,seq,topic,payload) VALUES(?,?,?,?,?)",new Object[]{id,i,seq,tag,sealGraph(id,claimAad(i,seq),payload)});seq++;total++;
                        }
                    }
                    replayModelEvidence(db,doc);db.execSQL("INSERT OR IGNORE INTO model_evidence(doc,part,state) SELECT doc,part,0 FROM chunks WHERE doc=?",new Object[]{id});db.execSQL("INSERT OR IGNORE INTO graph_scanned(doc) VALUES(?)",new Object[]{id});db.execSQL("INSERT OR IGNORE INTO graph_v2_scanned(doc) VALUES(?)",new Object[]{id});db.setTransactionSuccessful();count++;
                }finally{db.endTransaction();}
            }
        }return count;
    }}

    private static String modelAad(int part){return "model-evidence-v1:"+part;}
    /** An optional idle-only bounded pass, using an already loaded model. */
    JSONObject nextModelEvidence()throws Exception{return nextModelEvidence(true);}
    JSONObject nextModelEvidence(boolean historical)throws Exception{synchronized(LocalDocuments.class){
        if(dir.getUsableSpace()<RESERVE+4L*1024*1024)return null;
        try(SQLiteDatabase db=database()){
            try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM model_evidence WHERE state=1",null)){if(c.moveToFirst()&&c.getInt(0)>=20000)return null;}
            ArrayList<Match> pending=new ArrayList<>();try(Cursor c=db.rawQuery("SELECT c.doc,c.part FROM chunks c JOIN graph_v2_scanned g ON g.doc=c.doc LEFT JOIN model_evidence m ON m.doc=c.doc AND m.part=c.part WHERE "+(historical?"m.doc IS NULL OR ":"")+"(m.state=0 AND m.retry_at<=?) ORDER BY c.doc,c.part LIMIT 24",new String[]{Long.toString(System.currentTimeMillis())})){while(c.moveToNext())pending.add(new Match(c.getString(0),c.getInt(1)));}
            for(Match item:pending){JSONObject doc=read(item.id);if(doc==null)continue;JSONObject part=doc.getJSONArray("chunks").getJSONObject(item.part);String text=part.optString("text");
                if(!sourcePassage(doc,part)||text.length()<40){db.execSQL("INSERT OR REPLACE INTO model_evidence(doc,part,state) VALUES(?,?,2)",new Object[]{item.id,item.part});continue;}
                return new JSONObject().put("id",item.id).put("part",item.part).put("title",doc.optString("name")).put("text",text);
            }
        }return null;
    }}
    void deferModelEvidence(String id,int part)throws Exception{synchronized(LocalDocuments.class){
        try(SQLiteDatabase db=database()){int attempts=0;try(Cursor c=db.rawQuery("SELECT attempts FROM model_evidence WHERE doc=? AND part=?",new String[]{id,String.valueOf(part)})){if(c.moveToFirst())attempts=c.getInt(0);}attempts++;
            if(read(id)!=null)db.execSQL("INSERT OR REPLACE INTO model_evidence(doc,part,state,attempts,retry_at) VALUES(?,?,?,?,?)",new Object[]{id,part,attempts>=3?2:0,attempts,System.currentTimeMillis()+300000L*attempts});
        }
    }}
    int queueUnenrichedExisting()throws Exception{synchronized(LocalDocuments.class){
        try(SQLiteDatabase db=database()){
            db.execSQL("INSERT OR IGNORE INTO model_evidence(doc,part,state) SELECT c.doc,c.part,0 FROM chunks c JOIN graph_v2_scanned g ON g.doc=c.doc");
            try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM model_evidence WHERE state=0",null)){return c.moveToFirst()?c.getInt(0):0;}
        }
    }}
    int[] modelEvidenceCounts()throws Exception{synchronized(LocalDocuments.class){
        try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT (SELECT COUNT(*) FROM model_evidence WHERE state=1),(SELECT COUNT(*) FROM model_evidence WHERE state=2),(SELECT COUNT(*) FROM chunks)",null)){return c.moveToFirst()?new int[]{c.getInt(0),c.getInt(1),c.getInt(2)}:new int[]{0,0,0};}
    }}
    private long ensureModelMention(SQLiteDatabase db,JSONObject doc,int part,String label,int start,int kind)throws Exception{
        String id=doc.getString("id"),text=doc.getJSONArray("chunks").getJSONObject(part).optString("text");
        if(start<0||start+label.length()>text.length()||!text.regionMatches(start,label,0,label.length()))return -1;
        String tag=hash(termMac(),"entity-preview-v1:"+(demoDocument(doc)?"demo:":"real:")+EntityCandidates.normalize(label));long existing=-1;
        try(Cursor c=db.rawQuery("SELECT rowid FROM entity_mentions WHERE doc=? AND part=? AND tag=? AND span_start=?",new String[]{id,Integer.toString(part),tag,Integer.toString(start)})){if(c.moveToFirst())existing=c.getLong(0);}
        if(existing<0){try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM entity_mentions",null)){if(c.moveToFirst()&&c.getInt(0)>=ENTITY_LIMIT)return -1;}
            try(android.database.sqlite.SQLiteStatement stmt=db.compileStatement("INSERT INTO entity_mentions(tag,doc,part,span_start,span_end,kind) VALUES(?,?,?,?,?,?)")){stmt.bindString(1,tag);stmt.bindString(2,id);stmt.bindLong(3,part);stmt.bindLong(4,start);stmt.bindLong(5,start+label.length());stmt.bindLong(6,kind);existing=stmt.executeInsert();}
        }else if(kind!=0)db.execSQL("UPDATE entity_mentions SET kind=? WHERE rowid=? AND kind=0",new Object[]{kind,existing});
        if(existing>=0)db.execSQL("INSERT OR IGNORE INTO model_entity_origins(mention,doc) VALUES(?,?)",new Object[]{existing,id});return existing;
    }
    private void projectModelEvidence(SQLiteDatabase db,JSONObject doc,int part,JSONObject payload)throws Exception{
        String id=doc.getString("id");JSONArray es=payload.getJSONArray("entities"),rs=payload.getJSONArray("relations"),cs=payload.getJSONArray("claims");
        for(int i=0;i<es.length();i++){JSONObject e=es.getJSONObject(i);ensureModelMention(db,doc,part,e.getString("name"),e.getInt("start"),e.getInt("kind"));}
        for(int i=0;i<rs.length();i++){JSONObject r=rs.getJSONObject(i);long from=ensureModelMention(db,doc,part,r.getString("from"),r.getInt("fromStart"),0),to=ensureModelMention(db,doc,part,r.getString("to"),r.getInt("toStart"),0);if(from<0||to<0||from==to)continue;
            JSONObject relation=new JSONObject().put("predicate",r.getString("predicate")).put("quote",r.getString("quote")).put("status","Model-proposed · exact source wording · unverified");
            db.execSQL("INSERT OR REPLACE INTO graph_relations(a,b,doc,part,payload) VALUES(?,?,?,?,?)",new Object[]{from,to,id,part,sealGraph(id,relationAad(from,to),relation)});
        }
        JSONArray gs=payload.optJSONArray("gaps");if(gs!=null)for(int i=0;i<gs.length();i++){JSONObject gap=gs.getJSONObject(i);putGap(db,id,demoDocument(doc),2,"Model-proposed question",gap.getString("question"),gap.getString("quote"),doc.getJSONArray("chunks").getJSONObject(part).optString("location"),doc.optString("name"),gap.getString("quote"));}
        for(int i=0;i<cs.length();i++){JSONObject c=cs.getJSONObject(i);String subject=c.getString("topic"),property=c.getString("property");String project=KnowledgeEvidence.topic(doc.optString("name"),doc.getJSONArray("chunks").getJSONObject(0).optString("text"));
            String scope=EntityCandidates.normalize(subject);if(!project.isEmpty()&&EntityCandidates.normalize(project).equals(scope))scope=EntityCandidates.normalize(project);
            String keyed=hash(termMac(),"claim-topic-v2:"+(demoDocument(doc)?"demo:":"real:")+scope);int seq=100+i;
            JSONObject claim=new JSONObject(c.toString()).put("property",property.substring(0,1).toUpperCase(Locale.ROOT)+property.substring(1)).put("sourceRole","Local model proposed · original quote validated").put("demo",demoDocument(doc));
            db.execSQL("INSERT OR REPLACE INTO knowledge_claims(doc,part,seq,topic,payload) VALUES(?,?,?,?,?)",new Object[]{id,part,seq,keyed,sealGraph(id,claimAad(part,seq),claim)});
        }
    }
    private void replayModelEvidence(SQLiteDatabase db,JSONObject doc)throws Exception{
        String id=doc.getString("id");try(Cursor c=db.rawQuery("SELECT part,payload FROM model_evidence WHERE doc=? AND state=1 AND payload IS NOT NULL",new String[]{id})){while(c.moveToNext()){int part=c.getInt(0);projectModelEvidence(db,doc,part,openGraph(id,modelAad(part),c.getBlob(1)));}}
    }
    int saveModelEvidence(String id,int part,String response)throws Exception{synchronized(LocalDocuments.class){
        JSONObject doc=read(id);if(doc==null)return 0;JSONObject chunk=doc.getJSONArray("chunks").optJSONObject(part);if(chunk==null||!sourcePassage(doc,chunk))return 0;
        JSONObject validated=ModelEvidence.validate(chunk.getString("text"),response);try(SQLiteDatabase db=database()){db.beginTransaction();try{
            db.execSQL("INSERT OR REPLACE INTO model_evidence(doc,part,payload,state) VALUES(?,?,?,1)",new Object[]{id,part,sealGraph(id,modelAad(part),validated)});
            projectModelEvidence(db,doc,part,validated);queueEntityQuestions(db,id);db.setTransactionSuccessful();
        }finally{db.endTransaction();}}
        return validated.getJSONArray("entities").length()+validated.getJSONArray("relations").length()+validated.getJSONArray("claims").length()+validated.getJSONArray("gaps").length();
    }}
    /** Explicit comparison is permitted even for entirely different spellings. */
    JSONObject compareEntityMentions(long x,long y)throws Exception{synchronized(LocalDocuments.class){
        if(x==y)throw new IOException("Choose a different source mention");long a=Math.min(x,y),b=Math.max(x,y);
        try(SQLiteDatabase db=database()){JSONObject first=mentionById(db,a),second=mentionById(db,b);if(first==null||second==null||first.optBoolean("demo")!=second.optBoolean("demo"))throw new IOException("Incompatible source scopes");
            db.execSQL("INSERT OR IGNORE INTO entity_questions(a,b) VALUES(?,?)",new Object[]{a,b});int answer=0;long stamp=0;try(Cursor c=db.rawQuery("SELECT answer,answered_at FROM entity_questions WHERE a=? AND b=?",new String[]{Long.toString(a),Long.toString(b)})){if(c.moveToFirst()){if(!c.isNull(0))answer=decryptAnswer(first.getString("id"),a,b,c.getBlob(0));stamp=c.getLong(1);}}
            return new JSONObject().put("a",first).put("b",second).put("answer",answer).put("answeredAt",stamp).put("uncertainty","Explicit user-requested identity comparison");
        }
    }}
    /** Attribute every conflicting value to its source. Import order is not event chronology. */
    JSONArray claimTimeline(String query)throws Exception{return claimTimeline(query,100);}
    JSONArray claimTimeline(String query,int limit)throws Exception{return claimTimeline(query,limit,demoQuery(query));}
    JSONArray claimTimeline(String query,int limit,boolean demo)throws Exception{synchronized(LocalDocuments.class){
        JSONArray out=new JSONArray();ArrayList<JSONObject> rows=new ArrayList<>();Map<String,JSONObject> docs=new HashMap<>();
        String wanted=EntityCandidates.normalize(query).replaceAll("\\b(?:demo|fictional)\\b","").trim();
        Set<String> dedup=new HashSet<>();Map<String,Set<String>> currentValues=new HashMap<>(),historical=new HashMap<>();
        try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT k.doc,k.part,k.seq,k.topic,k.payload FROM knowledge_claims k JOIN source_scopes s ON k.doc=s.doc WHERE s.tag=? ORDER BY k.doc,k.part,k.seq LIMIT 4000",new String[]{scopeTag(termMac(),demo)})){
            while(c.moveToNext()){String id=c.getString(0);int part=c.getInt(1),seq=c.getInt(2);JSONObject doc=docs.get(id);if(doc==null){doc=read(id);if(doc==null)continue;docs.put(id,doc);}if(demoDocument(doc)!=demo)continue;
                JSONObject claim=openGraph(id,claimAad(part,seq),c.getBlob(4));String topic=claim.optString("topic"),property=claim.optString("property"),value=claim.optString("value");String hay=EntityCandidates.normalize(topic+" "+property+" "+value+" "+claim.optString("quote"));if(!wanted.isEmpty()&&!hay.contains(wanted))continue;
                String key=c.getString(3)+":"+property,norm=KnowledgeEvidence.normalizedValue(property,value),status=claim.optString("assertionStatus");
                String unique=doc.optString("origin",id)+":"+key+":"+norm+":"+status+":"+claim.optString("quote");if(!dedup.add(unique))continue;
                claim.put("id",id).put("title",doc.optString("name")).put("location",doc.getJSONArray("chunks").getJSONObject(part).optString("location")).put("observedAt",doc.optLong("observedAt",doc.optLong("retrievedAt",0))).put("group",key).put("normalizedValue",norm);
                if(property.equals("Date mention")){}else if(status.startsWith("Explicitly superseded")||status.startsWith("Historical"))historical.computeIfAbsent(key,k->new HashSet<>()).add(norm);
                else if(!status.startsWith("Provisional")&&!status.startsWith("Negated or conditional"))currentValues.computeIfAbsent(key,k->new HashSet<>()).add(norm);
                rows.add(claim);
            }
        }
        rows.sort((a,b)->{int t=a.optString("topic").compareToIgnoreCase(b.optString("topic"));if(t!=0)return t;t=a.optString("property").compareToIgnoreCase(b.optString("property"));return t!=0?t:Long.compare(b.optLong("observedAt"),a.optLong("observedAt"));});
        for(JSONObject claim:rows){String key=claim.optString("group"),norm=claim.optString("normalizedValue"),status=claim.optString("assertionStatus");Set<String> old=historical.getOrDefault(key,Collections.emptySet());Set<String> values=new HashSet<>(currentValues.getOrDefault(key,Collections.emptySet()));values.removeAll(old);
            String interpretation=claim.optString("property").equals("Date mention")?"Date wording only · event role unknown":status.startsWith("Explicitly superseded")||status.startsWith("Historical")?"Historical evidence":old.contains(norm)?"Also appears in historical evidence · review":status.startsWith("Provisional")?"Provisional · not a final decision":status.startsWith("Negated or conditional")?"Conditional or negated source wording · not a current fact":values.size()>1?"Possible conflicting values · review":values.size()==1?"Current candidate · not verified":"Unverified source assertion";
            claim.put("interpretation",interpretation);claim.remove("group");claim.remove("normalizedValue");out.put(claim);if(out.length()>=Math.max(1,Math.min(4000,limit)))break;
        }return out;
    }}

    private static final String QUERY_GAP_KEY="00000000-0000-4000-8000-000000000130";
    private static final Pattern GAP_WORDING=Pattern.compile("(?i)(?:[^.!?;]{0,70}\\b(?:open question|unresolved|not confirmed|not yet known|unclear|unknown|please (?:check|ask) whether|no (?:agreed deadline|evidence|customer research)|need to (?:confirm|verify|establish))\\b[^.!?;]{0,160}|\\b(?:who|what|when|where|why|how|whether|is|are|can|does)\\b[^.!?;]{4,160}\\?)");
    private void putGap(SQLiteDatabase db,String doc,boolean demo,int priority,String type,String question,String quote,String location,String title,String discriminator)throws Exception{
        question=question.trim();if(question.length()<4)return;if(question.length()>250)question=question.substring(0,250);
        String sig=hash(termMac(),"gap-v1:"+doc+":"+type+":"+EntityCandidates.normalize(discriminator));
        // Repeated review reads must not repeat Android Keystore encryption for existing rows.
        try(Cursor existing=db.rawQuery("SELECT 1 FROM knowledge_gaps WHERE sig=? LIMIT 1",new String[]{sig})){if(existing.moveToFirst())return;}
        if(QUERY_GAP_KEY.equals(doc))key(doc,true);
        JSONObject value=new JSONObject().put("type",type).put("question",question).put("quote",quote).put("location",location).put("title",title).put("doc",QUERY_GAP_KEY.equals(doc)?"":doc).put("demo",demo);
        db.execSQL("INSERT OR IGNORE INTO knowledge_gaps(sig,doc,scope,priority,payload,updated) VALUES(?,?,?,?,?,?)",new Object[]{sig,doc,demo?1:0,priority,sealGraph(doc,"gap-v1:"+sig,value),System.currentTimeMillis()});
    }
    /** Incremental source-only gap projection; independent receipts never queue old LLM curation. */
    int scanKnowledgeGaps(int limit)throws Exception{synchronized(LocalDocuments.class){
        int scanned=0;ArrayList<String> todo=new ArrayList<>();
        try(SQLiteDatabase db=database()){
            try(Cursor c=db.rawQuery("SELECT id FROM docs WHERE id NOT IN (SELECT doc FROM gap_scanned) ORDER BY id LIMIT ?",new String[]{String.valueOf(Math.max(1,Math.min(50,limit)))})){while(c.moveToNext())todo.add(c.getString(0));}
            for(String id:todo){JSONObject doc=read(id);if(doc==null)continue;db.beginTransaction();try{
                JSONArray parts=doc.getJSONArray("chunks");int total=0;for(int i=0;i<parts.length()&&total<30;i++){JSONObject part=parts.getJSONObject(i);if(!sourcePassage(doc,part))continue;Matcher matcher=GAP_WORDING.matcher(part.optString("text"));while(matcher.find()&&total++<30){String quote=matcher.group().trim();putGap(db,id,demoDocument(doc),2,"Source question","Resolve or verify: "+quote,quote,part.optString("location"),doc.optString("name"),quote);}}
                db.execSQL("INSERT OR IGNORE INTO gap_scanned(doc) VALUES(?)",new Object[]{id});db.setTransactionSuccessful();scanned++;
            }finally{db.endTransaction();}}
        }return scanned;
    }}
    void recordRetrievalGap(String query,boolean noEvidence)throws Exception{recordRetrievalGap(query,noEvidence,demoQuery(query));}
    void recordRetrievalGap(String query,boolean noEvidence,boolean demo)throws Exception{synchronized(LocalDocuments.class){
        if(query==null||query.trim().length()<6)return;
        try(SQLiteDatabase db=database()){putGap(db,QUERY_GAP_KEY,demo,noEvidence?3:1,"Retrieval coverage",query,noEvidence?"No matching local evidence returned.":"Only one source passage returned; independent corroboration was not available.","Local retrieval", "Knowledge question", (demo?"demo:":"real:")+query);}
    }}
    /** Merge current identity/claim review candidates into the same durable inbox without merging identities. */
    JSONArray knowledgeGaps(boolean demo,boolean reviewed)throws Exception{synchronized(LocalDocuments.class){
        if(!reviewed)scanKnowledgeGaps(30);
        JSONArray identities=reviewed?new JSONArray():entityQuestions(false),claims=reviewed?new JSONArray():claimTimeline(demo?"demo":"",4000);
        try(SQLiteDatabase db=database()){
            for(int i=0;i<identities.length();i++){JSONObject row=identities.getJSONObject(i),a=row.getJSONObject("a"),b=row.getJSONObject("b");if(a.optBoolean("demo")!=demo)continue;String x=a.optString("label"),y=b.optString("label");putGap(db,a.getString("id"),demo,3,"Identity ambiguity","Are "+x+" and "+y+" the same entity?",row.optString("uncertainty")+"; other source: "+b.optString("title"),a.optString("location"),a.optString("title"),a.optString("id")+"|"+b.optString("id")+"|"+x+"|"+y);}
            for(int i=0;i<claims.length();i++){JSONObject c=claims.getJSONObject(i);if(!c.optString("interpretation").startsWith("Possible conflicting"))continue;String topic=c.optString("topic"),property=c.optString("property");putGap(db,c.getString("id"),demo,3,"Conflicting claims","What is the current supported "+property+" for "+topic+"?",c.optString("quote"),c.optString("location"),c.optString("title"),topic+"|"+property);}
            Map<String,JSONObject> cached=new HashMap<>();JSONArray out=new JSONArray();try(Cursor c=db.rawQuery("SELECT sig,doc,payload,priority,decision,updated FROM knowledge_gaps WHERE scope=? AND decision"+(reviewed?"<>0":"=0")+" ORDER BY priority DESC,updated DESC LIMIT 100",new String[]{demo?"1":"0"})){while(c.moveToNext()){String sig=c.getString(0),doc=c.getString(1);if(!QUERY_GAP_KEY.equals(doc)&&cachedDocument(cached,doc)==null)continue;JSONObject v=openGraph(doc,"gap-v1:"+sig,c.getBlob(2));v.put("id",sig).put("priority",c.getInt(3)).put("decision",c.getInt(4)).put("updated",c.getLong(5));out.put(v);}}return out;
        }
    }}
    void reviewGap(String sig,int decision)throws Exception{synchronized(LocalDocuments.class){
        if(decision<0||decision>2)throw new IOException("Invalid gap decision");try(SQLiteDatabase db=database()){db.execSQL("UPDATE knowledge_gaps SET decision=?,updated=? WHERE sig=?",new Object[]{decision,System.currentTimeMillis(),sig});}
    }}
    void purgeDemoQueryGaps()throws Exception{synchronized(LocalDocuments.class){try(SQLiteDatabase db=database()){db.delete("knowledge_gaps","doc=? AND scope=1",new String[]{QUERY_GAP_KEY});}}}
    private static final class Identities{
        final Map<Long,Long> parents=new HashMap<>();
        final List<long[]> different=new ArrayList<>();
        long root(long x){while(parents.containsKey(x)&&parents.get(x)!=x)x=parents.get(x);return x;}
        void merge(long a,long b){
            long x=root(a),y=root(b);if(x==y)return;
            for(long[] pair:different){long p=root(pair[0]),q=root(pair[1]);if((p==x&&q==y)||(p==y&&q==x))return;}
            parents.put(Math.max(x,y),Math.min(x,y));
        }
        Set<Long> members(long x){long r=root(x);Set<Long> out=new TreeSet<>();out.add(r);out.add(x);for(long id:parents.keySet())if(root(id)==r)out.add(id);return out;}
    }
    private Identities identities(SQLiteDatabase db)throws Exception{
        Identities ids=new Identities();List<long[]> same=new ArrayList<>();
        try(Cursor c=db.rawQuery("SELECT q.a,q.b,q.answer,m.doc FROM entity_questions q JOIN entity_mentions m ON m.rowid=q.a JOIN entity_mentions n ON n.rowid=q.b WHERE q.answer IS NOT NULL ORDER BY q.answered_at,q.a,q.b",null)){
            while(c.moveToNext()){long a=c.getLong(0),b=c.getLong(1);int v=decryptAnswer(c.getString(3),a,b,c.getBlob(2));if(v==1)same.add(new long[]{a,b});else if(v==2)ids.different.add(new long[]{a,b});}
        }
        // Recompute from encrypted decisions on every snapshot: undo and splits do not mutate sources.
        // Explicit different-entity decisions always take precedence over a contradictory merge chain.
        for(long[] p:same)ids.merge(p[0],p[1]);return ids;
    }
    private byte[] aliasAad(long row){return ("entity-alias-v1:"+row).getBytes(StandardCharsets.UTF_8);}
    void correctEntityAlias(long row,String label)throws Exception{synchronized(LocalDocuments.class){
        label=label.trim();if(label.length()>100)throw new IOException("Alias too long");
        try(SQLiteDatabase db=database()){JSONObject m=mentionById(db,row);if(m==null)throw new IOException("Source removed");
            if(label.isEmpty()){db.delete("entity_aliases","mention=?",new String[]{Long.toString(row)});return;}
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(m.getString("id"),false));c.updateAAD(aliasAad(row));byte[] enc=c.doFinal(label.getBytes(StandardCharsets.UTF_8));
            db.execSQL("INSERT OR REPLACE INTO entity_aliases(mention,alias,tag) VALUES(?,?,?)",new Object[]{row,ByteBuffer.allocate(12+enc.length).put(c.getIV()).put(enc).array(),hash(termMac(),"entity-preview-v1:"+(m.optBoolean("demo")?"demo:":"real:")+EntityCandidates.normalize(label))});
        }
    }}
    private JSONObject graphNode(SQLiteDatabase db,Identities ids,long row)throws Exception{
        JSONObject m=mentionById(db,row);if(m==null)return null;
        try(Cursor c=db.rawQuery("SELECT mention FROM model_entity_origins WHERE mention=?",new String[]{Long.toString(row)})){if(c.moveToFirst())m.put("confidence","Model-proposed · exact source span verified, type unverified");}long root=ids.root(row);JSONObject canonical=mentionById(db,root);m.put("canonicalId",canonical==null?m.optString("entityId"):canonical.optString("entityId"));
        try(Cursor c=db.rawQuery("SELECT alias FROM entity_aliases WHERE mention=?",new String[]{Long.toString(row)})){
            if(c.moveToFirst()){byte[] blob=c.getBlob(0);Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(m.getString("id"),false),new GCMParameterSpec(128,Arrays.copyOf(blob,12)));cipher.updateAAD(aliasAad(row));m.put("alias",new String(cipher.doFinal(blob,12,blob.length-12),StandardCharsets.UTF_8));}
        }return m;
    }
    private static boolean demoDocument(JSONObject doc){
        JSONArray chunks=doc.optJSONArray("chunks");JSONObject first=chunks==null?null:chunks.optJSONObject(0);
        return doc.optBoolean("demo")||doc.optString("name").startsWith("DEMO ·")||doc.optString("name").startsWith("DEMO ")||doc.optString("name").startsWith("Confirmed · DEMO ")||(first!=null&&first.optString("text").startsWith("FICTIONAL DEMO"));
    }
    private static boolean demoQuery(String query){return Pattern.compile("(?i)\\b(?:demo|fictional)\\b").matcher(query).find();}
    private JSONArray scoped(JSONArray hits,boolean demo)throws Exception{
        JSONArray out=new JSONArray();Map<String,Boolean> seen=new HashMap<>();
        for(int i=0;i<hits.length();i++){JSONObject hit=hits.getJSONObject(i);String id=hit.getString("id");Boolean scope=seen.get(id);if(scope==null){JSONObject doc=read(id);if(doc==null)continue;scope=demoDocument(doc);seen.put(id,scope);}if(scope==demo)out.put(hit);}
        return out;
    }
    private Set<Long> graphSeeds(SQLiteDatabase db,String query,JSONArray hits,boolean demo)throws Exception{return graphSeeds(db,query,hits,demo,null);}
    private Set<Long> graphSeeds(SQLiteDatabase db,String query,JSONArray hits,boolean demo,String primaryTag)throws Exception{
        Set<Long> seeds=new LinkedHashSet<>();Mac mac=termMac();String[] words=EntityCandidates.normalize(query).split("[^\\p{L}\\p{M}\\p{N}'\\-]+");
        Set<String> tags=new LinkedHashSet<>();
        for(int i=0;i<Math.min(words.length,24);i++)for(int n=1;n<=4&&i+n<=words.length;n++){
            String name=String.join(" ",Arrays.copyOfRange(words,i,i+n));if(name.length()>=3)tags.add(hash(mac,"entity-preview-v1:"+(demo?"demo:":"real:")+name));
        }
        for(String tag:tags){
            String sql=primaryTag==null?"SELECT rowid FROM entity_mentions WHERE tag=? UNION SELECT mention FROM entity_aliases WHERE tag=? LIMIT 8":
                "SELECT m.rowid FROM entity_mentions m JOIN answer_scopes s ON s.doc=m.doc WHERE m.tag=? AND s.tag=? UNION SELECT a.mention FROM entity_aliases a JOIN entity_mentions m ON m.rowid=a.mention JOIN answer_scopes s ON s.doc=m.doc WHERE a.tag=? AND s.tag=? LIMIT 8";
            String[] args=primaryTag==null?new String[]{tag,tag}:new String[]{tag,primaryTag,tag,primaryTag};
            try(Cursor c=db.rawQuery(sql,args)){while(c.moveToNext()&&seeds.size()<16)seeds.add(c.getLong(0));}if(seeds.size()>=16)break;
        }
        for(int i=0;i<Math.min(4,hits.length())&&seeds.size()<16;i++){
            JSONObject h=hits.getJSONObject(i);String id=h.getString("id"),part=String.valueOf(h.optInt("part"));
            String sql=primaryTag==null?"SELECT rowid FROM entity_mentions WHERE doc=? AND part=? ORDER BY span_start LIMIT 5":"SELECT m.rowid FROM entity_mentions m JOIN answer_scopes s ON s.doc=m.doc WHERE m.doc=? AND m.part=? AND s.tag=? ORDER BY m.span_start LIMIT 5";
            try(Cursor c=db.rawQuery(sql,primaryTag==null?new String[]{id,part}:new String[]{id,part,primaryTag})){while(c.moveToNext()&&seeds.size()<16)seeds.add(c.getLong(0));}
        }return seeds;
    }
    /** Matching words suggest evidence to inspect, never a canonical identity merge. */
    private Set<Long> spellingLinks(SQLiteDatabase db,Identities ids,long row)throws Exception{return spellingLinks(db,ids,row,null);}
    private Set<Long> spellingLinks(SQLiteDatabase db,Identities ids,long row,String primaryTag)throws Exception{
        Set<Long> result=new LinkedHashSet<>();
        String sql="SELECT n.rowid FROM entity_mentions m JOIN entity_mentions n ON m.tag=n.tag AND m.doc<>n.doc"+(primaryTag==null?"":" JOIN answer_scopes s ON s.doc=n.doc")+" WHERE m.rowid=? AND n.rowid<>m.rowid"+(primaryTag==null?"":" AND s.tag=?")+" ORDER BY n.rowid LIMIT 12";
        try(Cursor c=db.rawQuery(sql,primaryTag==null?new String[]{Long.toString(row)}:new String[]{Long.toString(row),primaryTag})){
            while(c.moveToNext()){long candidate=c.getLong(0);if(ids.root(row)==ids.root(candidate))continue;boolean rejected=false;
                for(long[] pair:ids.different){long a=ids.root(pair[0]),b=ids.root(pair[1]);if((a==ids.root(row)&&b==ids.root(candidate))||(b==ids.root(row)&&a==ids.root(candidate))){rejected=true;break;}}
                if(!rejected)result.add(candidate);
            }
        }return result;
    }
    private Set<Long> adjacent(SQLiteDatabase db,long row)throws Exception{
        Set<Long> out=new LinkedHashSet<>();String key=Long.toString(row);
        try(Cursor c=db.rawQuery("SELECT b FROM graph_relations WHERE a=? UNION SELECT a FROM graph_relations WHERE b=? LIMIT 12",new String[]{key,key})){while(c.moveToNext())out.add(c.getLong(0));}try(Cursor c=db.rawQuery("SELECT b FROM graph_edges WHERE a=? UNION SELECT a FROM graph_edges WHERE b=? LIMIT 16",new String[]{key,key})){while(c.moveToNext()&&out.size()<16)out.add(c.getLong(0));}return out;
    }
    /** The relationship label is an exact, short intervening span when it exists;
     * never promote a heuristic extraction, question or negation into a verified fact. */
    private String edgeEvidence(SQLiteDatabase db,long a,long b)throws Exception{
        try(Cursor c=db.rawQuery("SELECT a,b,doc,payload FROM graph_relations WHERE (a=? AND b=?) OR (a=? AND b=?) LIMIT 1",new String[]{Long.toString(a),Long.toString(b),Long.toString(b),Long.toString(a)})){if(c.moveToFirst()){long from=c.getLong(0),to=c.getLong(1);JSONObject r=openGraph(c.getString(2),relationAad(from,to),c.getBlob(3));return (from==a?"→ ":"← ")+r.optString("predicate")+" · unverified\n“"+r.optString("quote")+"”";}}
        try(Cursor c=db.rawQuery("SELECT m.doc,m.part,m.span_start,m.span_end,n.span_start,n.span_end FROM entity_mentions m JOIN entity_mentions n ON n.doc=m.doc AND n.part=m.part WHERE m.rowid=? AND n.rowid=?",new String[]{Long.toString(a),Long.toString(b)})){
            if(c.moveToFirst()){JSONObject doc=read(c.getString(0));if(doc!=null){String text=doc.getJSONArray("chunks").getJSONObject(c.getInt(1)).getString("text");int start=Math.min(c.getInt(3),c.getInt(5)),end=Math.max(c.getInt(2),c.getInt(4));if(start<=end&&end<=text.length()&&end-start<=100){String span=text.substring(start,end).trim();if(!span.isEmpty()){String p=span.toLowerCase(Locale.ROOT);if(p.matches("(?s)^(works (for|with)|reports to|manages|owns|supplies|is part of|is located in|joined|selected|chairs|leads)$"))return "Candidate directed link · "+span+" · unverified";return "Source wording: "+span;}}}}
        }return "Co-mentioned in source passage";
    }

    JSONArray graphNodes(String query)throws Exception{return graphNodes(query,-1,0,demoQuery(query));}
    JSONArray graphNodes(String query,int kind,int days,boolean demo)throws Exception{synchronized(LocalDocuments.class){
        JSONArray hit=new JSONArray();String scopedQuery=query;
        if(!query.trim().isEmpty())try{hit=search(query,30,demo);}catch(IOException ignored){}
        JSONArray out=new JSONArray();long since=days>0?System.currentTimeMillis()-days*86400000L:0;
        try(SQLiteDatabase db=database()){Identities ids=identities(db);Set<Long> seeds=graphSeeds(db,scopedQuery,hit,demo);
            if(query.trim().isEmpty()){try(Cursor c=db.rawQuery("SELECT rowid FROM entity_mentions "+(kind<0?"":"WHERE kind=? ")+"ORDER BY rowid DESC LIMIT 600",kind<0?null:new String[]{String.valueOf(kind)})){while(c.moveToNext())seeds.add(c.getLong(0));}}
            for(long row:seeds){JSONObject m=graphNode(db,ids,row);if(m==null||m.optBoolean("demo")!=demo||(kind>=0&&m.optInt("kindCode")!=kind)||(since>0&&m.optLong("observedAt")<since))continue;out.put(m);if(out.length()>=60)break;}
        }return out;
    }}
    JSONArray graphNeighborhood(long row)throws Exception{synchronized(LocalDocuments.class){
        JSONArray out=new JSONArray();try(SQLiteDatabase db=database()){Identities ids=identities(db);JSONObject center=graphNode(db,ids,row);if(center==null)return out;
            out.put(center.put("relationship","Selected mention"));Set<Long> seen=new HashSet<>();seen.add(row);
            for(long member:ids.members(row)){if(seen.add(member)){JSONObject m=graphNode(db,ids,member);if(m!=null&&m.optBoolean("demo")==center.optBoolean("demo"))out.put(m.put("relationship","User-confirmed identity"));}if(out.length()>=16)break;}
            for(long next:spellingLinks(db,ids,row)){if(!seen.add(next))continue;JSONObject m=graphNode(db,ids,next);if(m!=null&&m.optBoolean("demo")==center.optBoolean("demo"))out.put(m.put("relationship","Matching wording across sources · identity not confirmed"));if(out.length()>=16)break;}
            for(long member:ids.members(row)){for(long next:adjacent(db,member)){if(!seen.add(next))continue;JSONObject m=graphNode(db,ids,next);if(m!=null&&m.optBoolean("demo")==center.optBoolean("demo"))out.put(m.put("relationship",edgeEvidence(db,member,next)));if(out.length()>=20)return out;}}
        }return out;
    }}
    private static final class GraphStep {
        final long row;final int depth;final String path;
        GraphStep(long row,int depth,String path){this.row=row;this.depth=depth;this.path=path;}
    }
    JSONArray graphExpand(String query,JSONArray initial,boolean demo,java.util.function.Consumer<String> stage)throws Exception{return graphExpand(query,initial,demo,stage,false);}
    JSONArray graphExpand(String query,JSONArray initial,boolean demo,java.util.function.Consumer<String> stage,boolean primary)throws Exception{synchronized(LocalDocuments.class){
        JSONArray result=new JSONArray();try(SQLiteDatabase db=database()){
            String primaryTag=primary?scopeTag(termMac(),demo):null;
            Set<Long> seeds=graphSeeds(db,query,initial,demo,primaryTag);if(seeds.isEmpty())return result;
            stage.accept("GraphRAG · traversing source evidence");
            Identities ids=identities(db);ArrayDeque<GraphStep> todo=new ArrayDeque<>();Set<Long> visited=new HashSet<>();Set<String> passages=new HashSet<>();
            Set<String> initialKeys=new HashSet<>();for(int i=0;i<initial.length();i++){JSONObject h=initial.getJSONObject(i);initialKeys.add(h.getString("id")+":"+h.optInt("part"));}
            for(long seed:seeds)todo.add(new GraphStep(seed,0,""));
            Map<String,JSONObject> checkedDocs=new HashMap<>();
            while(!todo.isEmpty()&&visited.size()<96&&result.length()<24){GraphStep step=todo.remove();long row=step.row;int depth=step.depth;if(!visited.add(row))continue;
                JSONObject m=graphNode(db,ids,row);if(m==null||m.optBoolean("demo")!=demo)continue;
                JSONObject d=cachedDocument(checkedDocs,m.getString("id"));if(d==null||demoDocument(d)!=demo||(primary&&!primarySource(d)))continue;
                String node=m.optString("label")+" ["+m.optString("title")+" · "+m.optString("location")+"]";
                String path=step.path.isEmpty()?node:step.path+node;
                String key=m.getString("id")+":"+m.optInt("part");
                if((depth>0||!initialKeys.contains(key))&&passages.add(key)){JSONObject doc=d;if(doc!=null){JSONObject chunk=doc.getJSONArray("chunks").getJSONObject(m.optInt("part"));JSONObject hit=new JSONObject().put("id",m.getString("id")).put("part",m.optInt("part")).put("title",m.optString("title")).put("location",m.optString("location")).put("excerpt",m.optString("excerpt")).put("graphDepth",depth).put("graphPath",path).put("retrieval","GraphRAG source passage");if(WebRetrieval.safeLink(chunk.optString("url")))hit.put("url",chunk.getString("url"));result.put(hit);}}
                if(depth<4){
                    for(long alias:ids.members(row))if(!visited.contains(alias)&&todo.size()<144)todo.addLast(new GraphStep(alias,depth+1,path+" → confirmed identity → "));
                    for(long next:adjacent(db,row))if(!visited.contains(next)&&todo.size()<144)todo.addLast(new GraphStep(next,depth+1,path+" → "+edgeEvidence(db,row,next)+" → "));
                    for(long next:spellingLinks(db,ids,row,primaryTag))if(!visited.contains(next)&&todo.size()<144)todo.addLast(new GraphStep(next,depth+1,path+" → matching wording, not confirmed identity → "));
                }
            }
        }return result;
    }}
    private Set<Long> exactMentions(SQLiteDatabase db,String name,boolean demo)throws Exception{
        String normalized=EntityCandidates.normalize(name);Set<Long> rows=new LinkedHashSet<>();if(normalized.isEmpty())return rows;
        String tag=hash(termMac(),"entity-preview-v1:"+(demo?"demo:":"real:")+normalized);
        try(Cursor c=db.rawQuery("SELECT rowid FROM entity_mentions WHERE tag=? UNION SELECT mention FROM entity_aliases WHERE tag=? LIMIT 30",new String[]{tag,tag})){while(c.moveToNext())rows.add(c.getLong(0));}return rows;
    }
    /** Find a bounded path between exact indexed terms. Every hop carries a source or explicit decision. */
    JSONArray graphPathBetween(String from,String to,boolean demo)throws Exception{synchronized(LocalDocuments.class){
        try(SQLiteDatabase db=database()){
            Set<Long> starts=exactMentions(db,from,demo),targets=exactMentions(db,to,demo);JSONArray out=new JSONArray();if(starts.isEmpty()||targets.isEmpty())return out;
            Identities ids=identities(db);ArrayDeque<Long> queue=new ArrayDeque<>();Map<Long,Long> prev=new HashMap<>();Map<Long,String> edges=new HashMap<>();Map<Long,Integer> depth=new HashMap<>();
            for(long start:starts){queue.add(start);prev.put(start,-1L);depth.put(start,0);}
            long end=-1;while(!queue.isEmpty()&&prev.size()<1200){long row=queue.remove();if(targets.contains(row)){end=row;break;}int d=depth.get(row);if(d>=8)continue;
                Map<Long,String> neighbors=new LinkedHashMap<>();for(long next:ids.members(row))if(next!=row)neighbors.put(next,"User-confirmed identity");
                for(long next:adjacent(db,row))if(!neighbors.containsKey(next))neighbors.put(next,edgeEvidence(db,row,next));
                for(long next:spellingLinks(db,ids,row))if(!neighbors.containsKey(next))neighbors.put(next,"Matching wording across sources · identity unconfirmed");
                for(Map.Entry<Long,String> edge:neighbors.entrySet()){long next=edge.getKey();if(prev.containsKey(next))continue;JSONObject node=graphNode(db,ids,next);if(node==null||node.optBoolean("demo")!=demo)continue;
                    prev.put(next,row);edges.put(next,edge.getValue());depth.put(next,d+1);queue.add(next);}
            }
            if(end<0)return out;ArrayList<Long> path=new ArrayList<>();for(long row=end;row!=-1;row=prev.get(row))path.add(row);Collections.reverse(path);
            for(long row:path){JSONObject node=graphNode(db,ids,row);node.put("relationship",edges.getOrDefault(row,"Start · source mention"));out.put(node);}return out;
        }
    }}
    private JSONArray graphFuse(String query,JSONArray lexical,JSONArray semantic,int limit,java.util.function.Consumer<String> stage,boolean primary,boolean demo)throws Exception{
        lexical=scoped(lexical,demo);semantic=scoped(semantic,demo);
        JSONArray initial=new JSONArray();for(JSONArray list:new JSONArray[]{lexical,semantic})for(int i=0;i<Math.min(10,list.length());i++)initial.put(list.get(i));
        JSONArray graph=new JSONArray();try{graph=graphExpand(query,initial,demo,stage,primary);}catch(Exception e){android.util.Log.w("NemoGraph","Graph retrieval deferred: "+e.getClass().getSimpleName());}
        if(lexical.length()>0&&semantic.length()>0||graph.length()>0)stage.accept("Hybrid retrieval · reciprocal rank fusion");
        Map<String,Double> scores=new HashMap<>();Map<String,JSONObject> entries=new HashMap<>();
        for(JSONArray list:new JSONArray[]{lexical,semantic,graph})for(int i=0;i<list.length();i++){JSONObject h=list.getJSONObject(i);String k=h.getString("id")+":"+h.optInt("part");scores.merge(k,(list==graph?.8:1.0)/(20+i),Double::sum);entries.put(k,h);}
        ArrayList<String> ranking=new ArrayList<>(scores.keySet());ranking.sort((a,b)->{int cmp=Double.compare(scores.get(b),scores.get(a));return cmp==0?a.compareTo(b):cmp;});
        JSONArray merged=new JSONArray();Set<String> unique=new HashSet<>();int cap=Math.max(1,Math.min(30,limit));
        // For answers, a direct scoped lexical match must not be crowded out by loosely related graph paths.
        // Keep the strongest direct hit; fuse the remaining candidates normally. Browsing retains graph discovery.
        if(primary&&lexical.length()>0){JSONObject first=lexical.getJSONObject(0);String key=first.getString("id")+":"+first.optInt("part");JSONObject hit=entries.get(key);if(unique.add(hit.getString("excerpt")))merged.put(hit);}
        for(String k:ranking){if(merged.length()>=cap)break;JSONObject hit=entries.get(k);if(unique.add(hit.getString("excerpt")))merged.put(hit);
            if(!primary&&merged.length()==cap-1&&cap>=3&&graph.length()>0){for(int i=0;i<graph.length();i++){JSONObject extra=graph.getJSONObject(i);if(extra.optInt("graphDepth")>0&&unique.add(extra.getString("excerpt"))){merged.put(extra);break;}}}}
        return limitHits(merged,limit);
    }
    private static final int VECTOR_LIMIT=20000;
    int[] semanticCounts()throws Exception{try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT (SELECT COUNT(*) FROM semantic_vectors),(SELECT COUNT(*) FROM chunks)",null)){return c.moveToFirst()?new int[]{c.getInt(0),c.getInt(1)}:new int[]{0,0};}}
    void clearSemantic()throws Exception{try(SQLiteDatabase db=database()){db.delete("semantic_vectors",null,null);}VectorCrypto.reset(context,qa);}
    int indexSemanticBatch(int limit)throws Exception{return indexSemanticBatch(limit,()->true);}
    int indexSemanticBatch(int limit,java.util.function.BooleanSupplier keepGoing)throws Exception{
        if(!keepGoing.getAsBoolean()||!SemanticEncoder.ready(context)||dir.getUsableSpace()<RESERVE+4L*1024*1024)return 0;
        int[] counts=semanticCounts();int allowance=Math.min(limit,VECTOR_LIMIT-counts[0]);if(allowance<=0||counts[0]>=counts[1])return 0;
        ArrayList<Match> pending=new ArrayList<>();try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT c.doc,c.part FROM chunks c LEFT JOIN semantic_vectors v ON c.doc=v.doc AND c.part=v.part WHERE v.doc IS NULL ORDER BY c.doc,c.part LIMIT ?",new String[]{String.valueOf(allowance)})){while(c.moveToNext())pending.add(new Match(c.getString(0),c.getInt(1)));}
        if(pending.isEmpty())return 0;VectorCrypto crypto=new VectorCrypto(context,qa);int completed=0;try(SemanticEncoder encoder=new SemanticEncoder(context);SQLiteDatabase db=database()){String last="";JSONObject doc=null;for(Match m:pending){if(Thread.currentThread().isInterrupted()||!keepGoing.getAsBoolean())break;if(!last.equals(m.id)){doc=read(m.id);last=m.id;}if(doc==null)continue;String text=doc.getJSONArray("chunks").getJSONObject(m.part).getString("text");float[] vector=encoder.encode(text);db.execSQL("INSERT OR REPLACE INTO semantic_vectors(doc,part,vector) SELECT doc,part,? FROM chunks WHERE doc=? AND part=?",new Object[]{crypto.encrypt(m.id,m.part,vector),m.id,m.part});completed++;}}
        return completed;
    }
    JSONArray searchHybrid(String query,int limit)throws Exception{return searchHybrid(query,limit,stage->{});}
    JSONArray searchHybrid(String query,int limit,java.util.function.Consumer<String> stage)throws Exception{return searchHybrid(query,limit,stage,false,demoQuery(query));}
    JSONArray searchHybrid(String query,int limit,java.util.function.Consumer<String> stage,boolean demo)throws Exception{return searchHybrid(query,limit,stage,false,demo);}
    JSONArray searchAnswerEvidence(String query,int limit,java.util.function.Consumer<String> stage)throws Exception{return searchHybrid(query,limit,stage,true,demoQuery(query));}
    JSONArray searchAnswerEvidence(String query,int limit,java.util.function.Consumer<String> stage,boolean demo)throws Exception{return searchHybrid(query,limit,stage,true,demo);}
    private JSONArray searchHybrid(String query,int limit,java.util.function.Consumer<String> stage,boolean primary,boolean demo)throws Exception{
        stage.accept("BM25 · keyword retrieval");JSONArray lexical=new JSONArray();try{lexical=search(query,30,demo,primary);}catch(IOException ignored){}
        if((qa&&!qaSemantic)||(!qa&&!context.getSharedPreferences("semantic-model",0).getBoolean("enabled",true))||!SemanticEncoder.ready(context))return graphFuse(query,lexical,new JSONArray(),limit,stage,primary,demo);
        JSONArray semantic=new JSONArray();
        try{
            if(semanticCounts()[0]==0)return graphFuse(query,lexical,new JSONArray(),limit,stage,primary,demo);
            stage.accept("MiniLM · embedding query");float[] wanted;try(SemanticEncoder encoder=new SemanticEncoder(context)){wanted=encoder.encode(query);}stage.accept("Vector search · cosine similarity");
            VectorCrypto crypto=new VectorCrypto(context,qa);PriorityQueue<Match> top=new PriorityQueue<>(Comparator.comparingDouble(m->m.score));
            try(SQLiteDatabase db=database();Cursor c=db.rawQuery("SELECT v.doc,v.part,v.vector FROM semantic_vectors v JOIN "+(primary?"answer_scopes":"source_scopes")+" s ON v.doc=s.doc WHERE s.tag=? LIMIT "+VECTOR_LIMIT,new String[]{scopeTag(termMac(),demo)})){while(c.moveToNext()){Match m=new Match(c.getString(0),c.getInt(1));try{float[] v=crypto.decrypt(m.id,m.part,c.getBlob(2));double score=0;for(int j=0;j<v.length;j++)score+=(double)v[j]*wanted[j];if(score>=.20){m.score=score;keep(top,m);}}catch(GeneralSecurityException ignored){}}}
            ArrayList<Match> ranked=new ArrayList<>(top);ranked.sort((a,b)->Double.compare(b.score,a.score));for(Match m:ranked){JSONObject doc=read(m.id);if(doc==null||demoDocument(doc)!=demo||(primary&&!primarySource(doc)))continue;JSONObject part=doc.getJSONArray("chunks").getJSONObject(m.part);JSONObject hit=new JSONObject().put("id",m.id).put("part",m.part).put("title",doc.getString("name")).put("location",part.getString("location")).put("excerpt",part.getString("text")).put("similarity",m.score);if(WebRetrieval.safeLink(part.optString("url")))hit.put("url",part.getString("url"));semantic.put(hit);}
        }catch(Exception e){android.util.Log.w("NemoSemantic","Semantic search deferred: "+e.getClass().getSimpleName());}
        return graphFuse(query,lexical,semantic,limit,stage,primary,demo);
    }

    private static JSONArray limitHits(JSONArray hits,int limit)throws IOException{if(hits.length()==0)throw new IOException("No relevant text in your local library; try different search terms");JSONArray result=new JSONArray();for(int i=0;i<Math.min(hits.length(),Math.max(1,Math.min(30,limit)));i++)result.put(hits.opt(i));return result;}
    static String evidence(JSONArray sources){StringBuilder b=new StringBuilder();for(int i=0;i<sources.length();i++){JSONObject s=sources.optJSONObject(i);if(s!=null)b.append("[").append(i+1).append("] ").append(JSONObject.quote(s.optString("title"))).append(" ").append(JSONObject.quote(s.optString("location"))).append(": ").append(JSONObject.quote(s.optString("excerpt"))).append("\n");if(s!=null&&s.has("graphPath")){String path=s.optString("graphPath");b.append("Candidate graph path (not proof of identity or truth): ").append(JSONObject.quote(path.substring(0,Math.min(500,path.length())))).append("\n");}}return b.toString();}
    static JSONArray citationMetadata(JSONArray sources)throws JSONException{JSONArray list=new JSONArray();for(int i=0;i<sources.length();i++){JSONObject s=sources.getJSONObject(i);JSONObject item=new JSONObject().put("id",s.getString("id")).put("part",s.optInt("part")).put("title",s.getString("title")).put("location",s.getString("location"));if(WebRetrieval.safeLink(s.optString("url")))item.put("url",s.getString("url"));list.put(item);}return list;}
}
