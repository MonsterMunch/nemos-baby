package ie.dory.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import androidx.annotation.NonNull;
import androidx.work.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Opt-in daily locally encrypted portable backups with explicit SAF location. */
public final class ScheduledBackup extends Worker {
    static volatile boolean running;
    private static final String WORK="nemo-daily-encrypted-backup",ALIAS="nemo.scheduled.backup.password.v1";
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("scheduled-backup",Context.MODE_PRIVATE);}
    public ScheduledBackup(@NonNull Context c,@NonNull WorkerParameters parameters){super(c,parameters);}
    private static SecretKey key(boolean create)throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);SecretKey old=(SecretKey)store.getKey(ALIAS,null);
        if(old!=null||!create)return old;KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return generator.generateKey();
    }
    static void enable(Context c,Uri tree,char[] password)throws Exception{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(true));byte[] plain=new String(password).getBytes(StandardCharsets.UTF_8);byte[] packet;
        try{byte[] encrypted=cipher.doFinal(plain);packet=new byte[12+encrypted.length];System.arraycopy(cipher.getIV(),0,packet,0,12);System.arraycopy(encrypted,0,packet,12,encrypted.length);}finally{Arrays.fill(plain,(byte)0);}
        String generation=UUID.randomUUID().toString();SharedPreferences p=prefs(c);String previous=p.getString("tree","");
        SharedPreferences.Editor edit=p.edit().putString("tree",tree.toString()).putString("protectedPassword",Base64.encodeToString(packet,Base64.NO_WRAP)).putString("generation",generation).putString("status","Scheduled daily");
        if(!previous.equals(tree.toString()))edit.remove("retained");if(!edit.commit())throw new IOException("Could not save schedule");
        Constraints constraints=new Constraints.Builder().setRequiresStorageNotLow(true).build();
        PeriodicWorkRequest request=new PeriodicWorkRequest.Builder(ScheduledBackup.class,1,TimeUnit.DAYS).setConstraints(constraints).setInputData(new Data.Builder().putString("generation",generation).build()).build();WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK,ExistingPeriodicWorkPolicy.UPDATE,request);
    }
    static boolean enabled(Context c){return !prefs(c).getString("generation","").isEmpty();}
    static String status(Context c){SharedPreferences p=prefs(c);long last=p.getLong("last",0);return p.getString("status","Not scheduled")+(last>0?"\nLast verified backup: "+new Date(last):"");}
    static void disable(Context c)throws Exception{
        prefs(c).edit().remove("generation").remove("protectedPassword").putString("status","Disabled").commit();WorkManager.getInstance(c).cancelUniqueWork(WORK);KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);store.deleteEntry(ALIAS);
    }
    private char[] password(SharedPreferences p)throws Exception{
        byte[] source=Base64.decode(p.getString("protectedPassword",""),Base64.NO_WRAP);if(source.length<29)throw new IOException("Backup password missing");SecretKey key=key(false);if(key==null)throw new IOException("Backup encryption key unavailable");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Arrays.copyOf(source,12)));byte[] plain=c.doFinal(source,12,source.length-12);try{return new String(plain,StandardCharsets.UTF_8).toCharArray();}finally{Arrays.fill(plain,(byte)0);}
    }
    @NonNull @Override public Result doWork(){
        synchronized(BackgroundUpdateWorker.ACTIVITY_GATE){running=true;}
        Context c=getApplicationContext();SharedPreferences p=prefs(c);String generation=getInputData().getString("generation");Uri created=null;char[] password=null;boolean committed=false;
        try{
            if(generation==null||!generation.equals(p.getString("generation","")))return Result.success();password=password(p);
            Uri tree=Uri.parse(p.getString("tree",""));Uri directory=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
            JSONObject settings=new JSONObject();for(Map.Entry<String,?> entry:c.getSharedPreferences("MainActivity",Context.MODE_PRIVATE).getAll().entrySet()){String name=entry.getKey();if(name.matches("(thinking|threads|temp|max_tokens|prompt)_[0-9]+")||name.equals("tinyasr")||name.equals("auto_read_reply")||name.equals("auto_send_voice"))settings.put(name,entry.getValue());}
            JSONObject snapshot=new JSONObject().put("version",1).put("chats",new ChatVault(c).load()).put("documents",new LocalDocuments(c).exportIndex()).put("meetings",new ChatVault(c,true).load()).put("settings",settings);
            if(isStopped()||!generation.equals(p.getString("generation","")))return Result.success();
            String name="nemo-auto-"+new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.ROOT).format(new Date())+"-"+UUID.randomUUID().toString().substring(0,8)+".nemobak";
            created=DocumentsContract.createDocument(c.getContentResolver(),directory,"application/octet-stream",name);if(created==null)throw new IOException("Backup destination unavailable");
            try(OutputStream out=c.getContentResolver().openOutputStream(created,"wt")){if(out==null)throw new IOException("Could not open backup");PortableBackup.write(out,snapshot,password);}
            try(InputStream in=c.getContentResolver().openInputStream(created)){if(in==null)throw new IOException("Cannot verify backup");JSONObject verified=PortableBackup.read(in,password);if(!snapshot.toString().equals(verified.toString()))throw new IOException("Backup verification mismatch");}
            if(isStopped()||!generation.equals(p.getString("generation","")))return Result.success();
            JSONArray retained=new JSONArray(p.getString("retained","[]"));retained.put(created.toString());while(retained.length()>3){String oldest=retained.getString(0);try{if(!DocumentsContract.deleteDocument(c.getContentResolver(),Uri.parse(oldest)))break;retained.remove(0);}catch(Exception e){break;}}
            if(!p.edit().putString("retained",retained.toString()).putLong("last",System.currentTimeMillis()).putString("status",retained.length()>3?"Verified; older backup cleanup failed":"Verified · keeps 3 latest backups").commit())throw new IOException("Backup state not saved");committed=true;return Result.success();
        }catch(Exception e){if(generation!=null&&generation.equals(p.getString("generation","")))p.edit().putString("status","Backup failed · "+e.getClass().getSimpleName()+" · will retry").apply();return Result.retry();}
        finally{if(password!=null)Arrays.fill(password,'\0');if(!committed&&created!=null)try{DocumentsContract.deleteDocument(c.getContentResolver(),created);}catch(Exception ignored){}running=false;}
    }
}
