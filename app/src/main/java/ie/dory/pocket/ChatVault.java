package ie.dory.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** One authenticated encrypted file and independent Keystore key per conversation. */
final class ChatVault {
    // AtomicFile requires caller-side mutual exclusion. All instances sharing a
    // live vault share a lock; synthetic stores never hold a production lock.
    private static final Object CHAT_LOCK=new Object(),MEETING_LOCK=new Object(),QA_CHAT_LOCK=new Object(),QA_MEETING_LOCK=new Object();
    private final Object lock;
    private final String PREFIX;private final boolean meetings;
    private final File root, dir;
    private final SharedPreferences prefs;
    private final KeyStore keys;
    ChatVault(Context context) throws Exception {this(context,false);}
    ChatVault(Context context,boolean meetings) throws Exception {this(context,meetings,false);}
    static ChatVault isolatedAcceptance(Context context,boolean meetings)throws Exception{return new ChatVault(context,meetings,true);}
    static ChatVault updateAcceptance(Context context)throws Exception{return new ChatVault(context,false,"update-probe");}
    static ChatVault processAcceptance(Context context,String id)throws Exception{return new ChatVault(context,true,"process-"+validId(id));}
    private ChatVault(Context context,boolean meetings,boolean qa)throws Exception {
        this(context,meetings,qa?"qa":"");
    }
    private ChatVault(Context context,boolean meetings,String scope)throws Exception {
        this.meetings=meetings;lock=scope.isEmpty()?(meetings?MEETING_LOCK:CHAT_LOCK):(meetings?QA_MEETING_LOCK:QA_CHAT_LOCK);PREFIX=(scope.isEmpty()?"":"orak."+scope+".")+(meetings?"nemo.meeting.v1.":"nemo.chat.v1.");
        root=scope.isEmpty()?context.getFilesDir():new File(context.getFilesDir(),"qa".equals(scope)?"acceptance-sandbox":scope.startsWith("process-")?"acceptance-process/"+scope:"update-probe");
        dir=new File(root,meetings?"meeting-vault":"chat-vault");
        if(!dir.isDirectory()&&!dir.mkdirs()&&!dir.isDirectory())throw new IOException("Chat vault unavailable");
        prefs=context.getSharedPreferences((scope.isEmpty()?"":"orak-"+scope+"-")+(meetings?"meeting-vault":"chat-vault"),Context.MODE_PRIVATE);
        keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);
    }
    private static String validId(String id) throws IOException {
        try { if(UUID.fromString(id).toString().equals(id))return id; }catch(Exception ignored){}
        throw new IOException("Invalid chat identifier");
    }
    private AtomicFile file(String id) throws IOException { return new AtomicFile(new File(dir,validId(id)+".enc")); }
    private SecretKey key(String id,boolean create)throws Exception {
        String alias=PREFIX+validId(id);
        SecretKey existing=(SecretKey)keys.getKey(alias,null);
        if(existing!=null||!create)return existing;
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
    private boolean committedCiphertext(String id)throws IOException {File base=new File(dir,validId(id)+".enc");return base.exists()||new File(dir,id+".enc.bak").exists();}
    void save(JSONObject chat,boolean active)throws Exception {synchronized(lock){saveLocked(chat,active,null);}}
    interface CommitPause {void beforeCommit()throws Exception;}
    void saveForAcceptance(JSONObject chat,boolean active,CommitPause pause)throws Exception {
        if(!PREFIX.startsWith("orak.qa."))throw new IllegalStateException("Isolated acceptance only");
        synchronized(lock){saveLocked(chat,active,pause);}
    }
    private void saveLocked(JSONObject chat,boolean active,CommitPause pause)throws Exception {
        String id=validId(chat.getString("id"));Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        SecretKey existing=key(id,false);if(existing==null&&committedCiphertext(id))throw new IOException("Encrypted record key unavailable; ciphertext preserved");
        cipher.init(Cipher.ENCRYPT_MODE,existing==null?key(id,true):existing);cipher.updateAAD(id.getBytes(StandardCharsets.UTF_8));
        byte[] iv=cipher.getIV(), plain=chat.toString().getBytes(StandardCharsets.UTF_8), encrypted;
        try{encrypted=cipher.doFinal(plain);}finally{Arrays.fill(plain,(byte)0);}
        AtomicFile target=file(id);FileOutputStream out=null;
        try{out=target.startWrite();out.write(iv.length);out.write(iv);out.write(encrypted);out.getFD().sync();if(pause!=null)pause.beforeCommit();target.finishWrite(out);out=null;}
        finally{if(out!=null)target.failWrite(out);}
        // AtomicFile.finishWrite logs some commit failures rather than throwing.
        // Check the commit identity against the actual base file without decrypting or copying the record.
        verifyCommittedCiphertext(target.getBaseFile(),iv,encrypted);
        if(active&&!id.equals(active())&&!prefs.edit().putString("active",id).commit())throw new IOException("Could not save active chat");
    }
    private static void verifyCommittedCiphertext(File base,byte[] iv,byte[] encrypted)throws IOException{
        try(RandomAccessFile committed=new RandomAccessFile(base,"r")){
            if(committed.length()!=1L+iv.length+encrypted.length||committed.readUnsignedByte()!=iv.length)throw new IOException("Encrypted record commit not visible");
            byte[] actualIv=new byte[iv.length],actualTag=new byte[16];committed.readFully(actualIv);
            committed.seek(committed.length()-actualTag.length);committed.readFully(actualTag);
            if(!java.security.MessageDigest.isEqual(actualIv,iv)||!java.security.MessageDigest.isEqual(actualTag,Arrays.copyOfRange(encrypted,encrypted.length-16,encrypted.length)))throw new IOException("Encrypted record commit not visible");
        }
    }
    JSONObject read(String id)throws Exception {synchronized(lock){return readLocked(id);}}
    private JSONObject readLocked(String id)throws Exception {
        SecretKey secret=key(id,false);if(secret==null){if(committedCiphertext(id))throw new IOException("Encrypted record key unavailable; ciphertext preserved");return null;}
        byte[] all=file(id).readFully();if(all.length<29||(all[0]&255)!=12)throw new IOException("Invalid encrypted chat");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,secret,new GCMParameterSpec(128,Arrays.copyOfRange(all,1,13)));
        cipher.updateAAD(id.getBytes(StandardCharsets.UTF_8));byte[] plain=cipher.doFinal(all,13,all.length-13);
        try{JSONObject chat=new JSONObject(new String(plain,StandardCharsets.UTF_8));if(!id.equals(chat.getString("id")))throw new IOException("Chat identifier mismatch");return chat;}
        finally{Arrays.fill(plain,(byte)0);}
    }
    String active(){return prefs.getString("active","");}
    boolean migrated(){return prefs.getBoolean("migrated",false);}
    private void migrate()throws Exception {
        if(migrated())return;
        if(meetings){if(!prefs.edit().putBoolean("migrated",true).commit())throw new IOException("Could not initialize meeting vault");return;}
        AtomicFile legacy=new AtomicFile(new File(root,"chats.json"));JSONObject data=null;
        try{data=new JSONObject(new String(legacy.readFully(),StandardCharsets.UTF_8));}catch(FileNotFoundException ignored){}
        if(data!=null){
            JSONArray chats=data.getJSONArray("chats");String selected=data.optString("active","");
            for(int i=0;i<chats.length();i++){JSONObject chat=chats.getJSONObject(i);save(chat,selected.equals(chat.getString("id")));}
        }
        // Never re-import an old plaintext file after deletion, even if cleanup was interrupted.
        if(!prefs.edit().putBoolean("migrated",true).commit())throw new IOException("Could not finish legacy migration");
    }
    void initialize()throws Exception {synchronized(lock){migrate();}}
    static final class ReadableRecords {
        final JSONArray records;final int unreadable;
        ReadableRecords(JSONArray records,int unreadable){this.records=records;this.unreadable=unreadable;}
        boolean allUnreadable(){return unreadable>0&&records.length()==0;}
    }
    /** Strict by default for backups, migrations and reconciliation. */
    JSONArray load()throws Exception{return loadRecords(false).records;}
    /** Interactive browsing only: keep healthy records accessible; never delete damaged ciphertext or keys. */
    ReadableRecords loadReadable()throws Exception{return loadRecords(true);}
    private ReadableRecords loadRecords(boolean isolate)throws Exception {synchronized(lock){return loadRecordsLocked(isolate);}}
    private ReadableRecords loadRecordsLocked(boolean isolate)throws Exception {
        migrate();JSONArray chats=new JSONArray();Set<String> ids=new TreeSet<>();int unreadable=0;
        File[] paths=dir.listFiles();if(paths==null)throw new IOException("Vault listing unavailable");
        for(File path:paths){String n=path.getName();int end=n.indexOf(".enc");if(end>0){try{ids.add(validId(n.substring(0,end)));}catch(IOException ignored){}}}
        for(String id:ids){
            File base=new File(dir,id+".enc");if(!base.exists()&&!new File(dir,id+".enc.bak").exists())continue;
            try{JSONObject chat=read(id);if(chat!=null)chats.put(chat);}
            catch(Exception failure){if(!isolate)throw failure;unreadable++;}
        }
        // Wipe known redundant plaintext sidecars only after encrypted migration and complete restore succeed.
        if(unreadable==0)cleanLegacy(false);return new ReadableRecords(chats,unreadable);
    }
    private boolean overwriteAndRemove(File path){
        if(!path.exists())return true;if(!path.isFile())return false;
        try(RandomAccessFile f=new RandomAccessFile(path,"rw")){long length=f.length();byte[] overwrite=new byte[65536];java.security.SecureRandom rng=new java.security.SecureRandom();
            f.seek(0);while(length>0){rng.nextBytes(overwrite);int n=(int)Math.min(length,overwrite.length);f.write(overwrite,0,n);length-=n;}f.getFD().sync();
        }catch(Exception e){return false;}return path.delete()||!path.exists();
    }
    boolean cleanLegacy(boolean includeUnreadable){synchronized(lock){return cleanLegacyLocked(includeUnreadable);}}
    private boolean cleanLegacyLocked(boolean includeUnreadable){
        if(meetings)return true;
        boolean ok=true;File[] paths=root.listFiles();if(paths==null)return false;
        for(File f:paths){String n=f.getName();if(n.equals("chats.json")||n.equals("chats.json.bak")||n.equals("chats.json.new")||(includeUnreadable&&n.startsWith("chats.unreadable-")&&n.endsWith(".json")))ok=overwriteAndRemove(f)&&ok;}
        return ok;
    }
    boolean legacyCopiesRemain(){synchronized(lock){return legacyCopiesRemainLocked();}}
    private boolean legacyCopiesRemainLocked(){
        if(meetings)return false;
        File[] files=root.listFiles();if(files==null)return true;
        for(File f:files){String n=f.getName();if(n.equals("chats.json")||n.equals("chats.json.bak")||n.equals("chats.json.new")||(n.startsWith("chats.unreadable-")&&n.endsWith(".json")))return true;}return false;
    }
    boolean delete(String id)throws Exception {synchronized(lock){return deleteLocked(id);}}
    private boolean deleteLocked(String id)throws Exception {
        if(!migrated())throw new IOException("Legacy migration unfinished");
        String alias=PREFIX+validId(id);
        // Clear the active reference before destroying its key, so retrying
        // after a failed preferences write cannot re-create a deleted chat.
        if(id.equals(active())&&!prefs.edit().remove("active").commit())throw new IOException("Could not clear active chat");
        keys.deleteEntry(alias);
        if(keys.containsAlias(alias))throw new IOException("Vault key deletion not verified");
        file(id).delete(); // Key first; any stranded ciphertext is unreadable to the app.
        return !committedCiphertext(id)&&!new File(dir,id+".enc.new").exists()&&cleanLegacy(false)&&!legacyCopiesRemain();
    }
    boolean deleteAll()throws Exception {synchronized(lock){return deleteAllLocked();}}
    private boolean deleteAllLocked()throws Exception {
        // Commit the migration barrier first so old data cannot be restored after an interruption.
        if(!prefs.edit().putBoolean("migrated",true).remove("active").commit())throw new IOException("Could not commit deletion barrier");
        ArrayList<String> aliases=Collections.list(keys.aliases());
        for(String alias:aliases)if(alias.startsWith(PREFIX)){keys.deleteEntry(alias);if(keys.containsAlias(alias))throw new IOException("Vault key deletion not verified");}
        boolean removed=true;File[] paths=dir.listFiles();if(paths==null)removed=false;else for(File path:paths){String n=path.getName();if(n.endsWith(".enc")||n.endsWith(".enc.bak")||n.endsWith(".enc.new"))removed=(path.delete()||!path.exists())&&removed;}
        return cleanLegacy(true)&&!legacyCopiesRemain()&&removed;
    }
}
