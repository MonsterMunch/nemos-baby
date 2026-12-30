package ie.dory.pocket;

import android.content.Context;
import android.content.ContentResolver;
import android.database.Cursor;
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
import java.util.*;
import java.util.regex.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Small offline lexical document index. Only encrypted extracted chunks are persisted. */
final class LocalDocuments {
    private static final String PREFIX="nemo.document.v1.";
    private static final int MAX_DOCUMENTS=24, MAX_TEXT=500000, MAX_TOTAL=4000000, MAX_FILE=24*1024*1024, MAX_PAGES=400;
    private static final Pattern TERMS=Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Set<String> STOP=new HashSet<>(Arrays.asList("the","a","an","and","or","of","in","on","to","for","is","are","it","what","how","do","does","i","me","my","can","could","you","with","from","about","please","tell","this","that","as","be","by","at","should","would"));
    private final Context context;private final File dir;private final KeyStore keys;
    LocalDocuments(Context ctx)throws Exception{
        context=ctx.getApplicationContext();dir=new File(context.getFilesDir(),"document-vault");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Document vault unavailable");
        keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);
    }
    private String valid(String id)throws IOException{
        try{if(UUID.fromString(id).toString().equals(id))return id;}catch(Exception ignored){}
        throw new IOException("Invalid document identifier");
    }
    private AtomicFile file(String id)throws IOException{return new AtomicFile(new File(dir,valid(id)+".enc"));}
    private SecretKey key(String id,boolean create)throws Exception{
        String alias=PREFIX+valid(id);SecretKey old=(SecretKey)keys.getKey(alias,null);if(old!=null||!create)return old;
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return g.generateKey();
    }
    private void save(JSONObject doc)throws Exception{
        String id=doc.getString("id");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(id,true));c.updateAAD(id.getBytes(StandardCharsets.UTF_8));
        byte[] plain=doc.toString().getBytes(StandardCharsets.UTF_8),encrypted;
        try{encrypted=c.doFinal(plain);}finally{Arrays.fill(plain,(byte)0);}
        AtomicFile f=file(id);FileOutputStream out=null;
        try{out=f.startWrite();out.write(c.getIV().length);out.write(c.getIV());out.write(encrypted);f.finishWrite(out);out=null;}
        finally{if(out!=null)f.failWrite(out);}
    }
    private JSONObject read(String id)throws Exception{
        SecretKey key=key(id,false);if(key==null)return null;
        byte[] encrypted=file(id).readFully();if(encrypted.length<29||encrypted[0]!=12||encrypted.length>8*1024*1024)throw new IOException("Invalid encrypted document");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Arrays.copyOfRange(encrypted,1,13)));c.updateAAD(id.getBytes(StandardCharsets.UTF_8));
        byte[] plain=c.doFinal(encrypted,13,encrypted.length-13);
        try{JSONObject doc=new JSONObject(new String(plain,StandardCharsets.UTF_8));if(!id.equals(doc.getString("id")))throw new IOException("Document ID mismatch");return doc;}finally{Arrays.fill(plain,(byte)0);}
    }
    private Set<String> ids()throws Exception{
        Set<String> ids=new TreeSet<>();File[] files=dir.listFiles();if(files==null)throw new IOException("Cannot read library");
        for(File f:files){String name=f.getName();if(name.endsWith(".enc")||name.endsWith(".enc.bak")){String id=name.substring(0,name.indexOf(".enc"));try{valid(id);ids.add(id);}catch(IOException ignored){}}}return ids;
    }
    private ArrayList<JSONObject> load()throws Exception{
        ArrayList<JSONObject> docs=new ArrayList<>();
        for(String id:ids()){JSONObject value=read(id);if(value!=null)docs.add(value);}
        return docs;
    }
    JSONArray summaries()throws Exception{
        JSONArray list=new JSONArray();for(JSONObject doc:load())list.put(new JSONObject().put("id",doc.getString("id")).put("name",doc.getString("name")).put("chars",doc.getInt("chars")).put("chunks",doc.getJSONArray("chunks").length()));return list;
    }
    JSONArray exportIndex()throws Exception{
        JSONArray result=new JSONArray();for(JSONObject doc:load())result.put(doc);return result;
    }
    int restoreIndex(JSONArray incoming)throws Exception{
        ArrayList<JSONObject> existing=load();int total=0;for(JSONObject d:existing)total+=d.getInt("chars");
        int count=0;
        for(int i=0;i<incoming.length();i++){
            JSONObject d=incoming.getJSONObject(i);int chars=d.getInt("chars");String name=d.getString("name");JSONArray chunks=d.getJSONArray("chunks");
            if(existing.size()+count>=MAX_DOCUMENTS||total+chars>MAX_TOTAL)throw new IOException("Document library capacity reached");
            if(chars<=0||chars>MAX_TEXT||name.length()>160||chunks.length()<1||chunks.length()>3000)throw new IOException("Invalid document snapshot");
            long textSize=0;for(int j=0;j<chunks.length();j++){JSONObject c=chunks.getJSONObject(j);String value=c.getString("text");if(value.length()>600||c.getString("location").length()>160)throw new IOException("Invalid document excerpt");textSize+=value.length();}
            if(textSize>MAX_TEXT*2L)throw new IOException("Excessive document excerpts");
            String id=UUID.randomUUID().toString();try{save(new JSONObject().put("id",id).put("name",name).put("chars",chars).put("chunks",chunks));}catch(Exception e){try{delete(id);}catch(Exception ignored){}throw e;}total+=chars;count++;
        }
        return count;
    }
    void delete(String id)throws Exception{keys.deleteEntry(PREFIX+valid(id));file(id).delete();}
    void clear()throws Exception{
        // Remove all document keys, including orphaned keys. Never touch the chat vault.
        ArrayList<String> aliases=Collections.list(keys.aliases());for(String alias:aliases)if(alias.startsWith(PREFIX))keys.deleteEntry(alias);
        for(String id:ids())file(id).delete();
    }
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
    private String readText(Uri uri)throws Exception{
        try(InputStream in=context.getContentResolver().openInputStream(uri)){
            if(in==null)throw new IOException("Could not open document");ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
            while((n=in.read(buffer))!=-1){if(out.size()+n>MAX_TEXT*4)throw new IOException("Text file too large");out.write(buffer,0,n);}
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(out.toByteArray())).toString();
        }catch(CharacterCodingException e){throw new IOException("Text file must be UTF-8");}
    }
    private int readPdf(Uri uri,JSONArray chunks)throws Exception{
        if(Build.VERSION.SDK_INT<35)throw new IOException("PDF text extraction needs Android 15 or later. Import a TXT or Markdown version instead.");
        ParcelFileDescriptor fd=context.getContentResolver().openFileDescriptor(uri,"r");
        if(fd==null)throw new IOException("Could not open local PDF");
        long size=fd.getStatSize();if(size<0||size>MAX_FILE){fd.close();throw new IOException("Use a downloaded PDF no larger than 24 MB");}
        PdfRenderer renderer;
        try{renderer=new PdfRenderer(fd);}catch(Exception e){fd.close();throw new IOException("PDF cannot be opened (encrypted, damaged or unsupported)");}
        int chars=0;
        try(PdfRenderer pdf=renderer){
            if(pdf.getPageCount()>MAX_PAGES)throw new IOException("PDF exceeds 400 pages; split it into parts");
            for(int i=0;i<pdf.getPageCount();i++)try(PdfRenderer.Page page=pdf.openPage(i)){
                StringBuilder text=new StringBuilder();
                for(android.graphics.pdf.content.PdfPageTextContent content:page.getTextContents()){
                    String v=content.getText();if(v!=null){if(chars+text.length()+v.length()+1>MAX_TEXT)throw new IOException("PDF has too much text; split it");text.append(v).append(' ');}
                }
                chars+=text.length();chunk(chunks,text.toString(),"Page "+(i+1));
            }
        }
        return chars;
    }
    String importDocument(Uri uri)throws Exception{
        if(uri==null||!"content".equals(uri.getScheme()))throw new IOException("Choose a file with Android's document picker");
        ArrayList<JSONObject> existing=load();if(existing.size()>=MAX_DOCUMENTS)throw new IOException("Library is full (24 documents)");
        int total=0;for(JSONObject doc:existing)total+=doc.optInt("chars");
        ContentResolver resolver=context.getContentResolver();String name="Document";long size=-1;
        try(Cursor c=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
            if(c!=null&&c.moveToFirst()){if(!c.isNull(0))name=c.getString(0);if(!c.isNull(1))size=c.getLong(1);}
        }
        if(size>MAX_FILE)throw new IOException("Files must be 24 MB or smaller");
        String mime=resolver.getType(uri),lower=name.toLowerCase(Locale.ROOT);name=clean(name);if(name.length()>160)name=name.substring(0,160);
        JSONArray chunks=new JSONArray();int chars;
        if("application/pdf".equals(mime)||lower.endsWith(".pdf"))chars=readPdf(uri,chunks);
        else if(lower.endsWith(".txt")||lower.endsWith(".md")||lower.endsWith(".markdown")||"text/plain".equals(mime)||"text/markdown".equals(mime)){
            String raw=readText(uri);chars=raw.length();if(chars>MAX_TEXT)throw new IOException("Text exceeds 500,000 characters; split it");chunk(chunks,raw,"Section");
        }else throw new IOException("Use PDF, UTF-8 TXT or Markdown");
        if(chunks.length()==0)throw new IOException("No searchable text. Scanned PDFs need OCR before import.");
        if(total+chars>MAX_TOTAL)throw new IOException("Library text limit reached; remove a document first");
        String id=UUID.randomUUID().toString();
        try{save(new JSONObject().put("id",id).put("name",name).put("chars",chars).put("chunks",chunks));}
        catch(Exception e){try{delete(id);}catch(Exception ignored){}throw e;}
        return name;
    }
    private static Map<String,Integer> tokens(String value){
        Map<String,Integer> map=new HashMap<>();Matcher m=TERMS.matcher(value.toLowerCase(Locale.ROOT));while(m.find()){String w=m.group();if(w.length()>1&&!STOP.contains(w))map.put(w,map.getOrDefault(w,0)+1);}return map;
    }
    private static final class Match {JSONObject source;Map<String,Integer> words;double score;int length;Match(JSONObject source,Map<String,Integer> words,int length){this.source=source;this.words=words;this.length=length;}}
    JSONArray search(String query)throws Exception{
        Map<String,Integer> terms=tokens(query);if(terms.isEmpty())throw new IOException("Use a more specific document question");
        ArrayList<Match> matches=new ArrayList<>();Map<String,Integer> df=new HashMap<>();int count=0,totalLength=0;
        for(JSONObject doc:load()){
            JSONArray rows=doc.getJSONArray("chunks");for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);String text=row.getString("text");Map<String,Integer> words=tokens(text);int length=0;for(int frequency:words.values())length+=frequency;count++;totalLength+=length;
                Map<String,Integer> overlap=new HashMap<>();for(String term:terms.keySet())if(words.containsKey(term)){df.put(term,df.getOrDefault(term,0)+1);overlap.put(term,words.get(term));}
                if(!overlap.isEmpty())matches.add(new Match(new JSONObject().put("id",doc.getString("id")).put("title",doc.getString("name")).put("location",row.getString("location")).put("excerpt",text),overlap,length));
            }
        }
        if(matches.isEmpty())throw new IOException("No relevant text in your local library; try other search terms");
        double avg=Math.max(1,totalLength/(double)Math.max(1,count));
        for(Match m:matches)for(String term:m.words.keySet()){double tf=m.words.get(term),idf=Math.log(1+(count-df.get(term)+.5)/(df.get(term)+.5));m.score+=idf*tf*2.2/(tf+1.2*(.25+.75*m.length/avg));}
        matches.sort((a,b)->Double.compare(b.score,a.score));JSONArray result=new JSONArray();Set<String> unique=new HashSet<>();
        for(Match m:matches){if(!unique.add(m.source.optString("excerpt")))continue;result.put(m.source);if(result.length()>=3)break;}
        return result;
    }
    static String evidence(JSONArray sources){StringBuilder b=new StringBuilder();for(int i=0;i<sources.length();i++){JSONObject s=sources.optJSONObject(i);if(s!=null)b.append("[").append(i+1).append("] ").append(JSONObject.quote(s.optString("title"))).append(" ").append(JSONObject.quote(s.optString("location"))).append(": ").append(JSONObject.quote(s.optString("excerpt"))).append("\n");}return b.toString();}
    static JSONArray citationMetadata(JSONArray sources)throws JSONException{JSONArray list=new JSONArray();for(int i=0;i<sources.length();i++){JSONObject s=sources.getJSONObject(i);list.put(new JSONObject().put("title",s.getString("title")).put("location",s.getString("location")));}return list;}
}
