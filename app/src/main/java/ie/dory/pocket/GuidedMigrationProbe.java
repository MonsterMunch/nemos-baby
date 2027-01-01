package ie.dory.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import androidx.core.content.FileProvider;
import org.json.*;
import java.io.*;
import java.util.*;

/** Explicit cross-package transfer of synthetic data only, through the same portable archive
 * encryption and logical document/graph restoration as real migration. */
final class GuidedMigrationProbe {
    static final String MIME="application/vnd.orak.qa-migration";
    private static final String PHRASE="Synthetic Quivarn orchard evidence.";
    private static final String PASS="orak-fixture-only"; // not a secret; archive contains no personal data
    private GuidedMigrationProbe(){}
    static String peer(Context c){return "ie.orak.mobile".equals(c.getPackageName())?"ie.dory.pocket":"ie.orak.mobile";}
    static boolean peerInstalled(Context c){
        try{return c.getPackageManager().checkSignatures(c.getPackageName(),peer(c))==PackageManager.SIGNATURE_MATCH;}catch(Exception e){return false;}
    }
    static boolean sameBuild(Context c,String version){try{return peerInstalled(c)&&version.equals(c.getPackageManager().getPackageInfo(peer(c),0).versionName);}catch(Exception e){return false;}}
    static boolean validProvider(Context c,Uri uri){
        if(uri==null||!"content".equals(uri.getScheme())||!peerInstalled(c)||!(peer(c)+".qa-fixtures").equals(uri.getAuthority()))return false;
        ProviderInfo provider=c.getPackageManager().resolveContentProvider(uri.getAuthority(),0);
        return provider!=null&&peer(c).equals(provider.packageName)&&uri.getPath()!=null&&uri.getPath().matches("/qa-fixtures/migration-probe-[0-9a-f-]{36}[.]orakqa");
    }
    static Uri create(Context c,String version)throws Exception{
        if(!sameBuild(c,version))throw new IOException("Matching signed peer package unavailable");
        String transfer=UUID.randomUUID().toString(),origin="tutorial:qa-transfer-"+transfer;
        LocalDocuments vault=LocalDocuments.isolatedAcceptance(c);char[] password=PASS.toCharArray();File dir=new File(c.getCacheDir(),"orak-qa-fixtures");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Fixture directory unavailable");
        File[] prior=dir.listFiles();if(prior!=null)for(File old:prior)if(old.getName().matches("migration-probe-[0-9a-f-]{36}[.]orakqa")&&System.currentTimeMillis()-old.lastModified()>86400000L)old.delete();
        try{
            vault.clear();vault.importKnowledgeEntry(origin,"one","QA migration source",PHRASE,"",true);vault.indexEntityBatch(2);vault.indexGraphBatch(2);
            JSONObject data=new JSONObject().put("version",2).put("transferId",transfer).put("qaOnly",true).put("sourcePackage",c.getPackageName()).put("sourceVersion",version).put("documents",vault.exportIndex()).put("graph",vault.exportMigrationGraph());
            File file=new File(dir,"migration-probe-"+transfer+".orakqa");try(OutputStream out=new FileOutputStream(file)){PortableBackup.write(out,data,password);}
            return FileProvider.getUriForFile(c,c.getPackageName()+".qa-fixtures",file);
        }finally{Arrays.fill(password,'\0');vault.clear();}
    }
    static void verify(Context c,Uri uri,String version)throws Exception{
        if(!validProvider(c,uri))throw new IOException("Untrusted probe provider");
        char[] password=PASS.toCharArray();JSONObject data;
        try(InputStream in=c.getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Synthetic transfer unavailable");data=PortableBackup.read(in,password);}finally{Arrays.fill(password,'\0');}
        if(!data.optBoolean("qaOnly")||data.getInt("version")!=2||!peer(c).equals(data.optString("sourcePackage"))||!version.equals(data.optString("sourceVersion")))throw new IOException("Requires matching signed version");
        String transfer=data.getString("transferId");if(!UUID.fromString(transfer).toString().equals(transfer))throw new IOException("Invalid probe ID");
        String origin="tutorial:qa-transfer-"+transfer;
        JSONArray docs=data.getJSONArray("documents");if(docs.length()!=1)throw new IOException("Unexpected synthetic source count");
        JSONObject doc=docs.getJSONObject(0);JSONArray chunks=doc.getJSONArray("chunks");
        if(!origin.equals(doc.optString("origin"))||chunks.length()!=1||!PHRASE.equals(chunks.getJSONObject(0).optString("text")))throw new IOException("Non-fixture source rejected");
        LocalDocuments vault=LocalDocuments.isolatedAcceptance(c);
        try{vault.clear();vault.restoreMigrationDocuments(docs);vault.restoreMigrationGraph(data.getJSONObject("graph"));
            JSONArray hits=vault.search("demo Quivarn orchard",3);if(hits.length()!=1||!PHRASE.equals(hits.getJSONObject(0).optString("excerpt"))||!doc.getString("id").equals(hits.getJSONObject(0).getString("id")))throw new IOException("Transferred source not preserved");
        }finally{vault.clear();}
    }
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("orak-guided-transfer-acceptance",Context.MODE_PRIVATE);}
    static boolean save(Context c,String version,boolean passed){return prefs(c).edit().putString("version",version).putBoolean("passed",passed).putLong("time",System.currentTimeMillis()).commit();}
    static Boolean result(Context c,String version){SharedPreferences p=prefs(c);return version.equals(p.getString("version",""))&&p.contains("passed")?p.getBoolean("passed",false):null;}
}
