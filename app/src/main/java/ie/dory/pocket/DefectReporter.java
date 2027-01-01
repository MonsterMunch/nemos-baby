package ie.dory.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Optional GitHub reporting with a user-provisioned, encrypted fine-grained credential. */
final class DefectReporter {
    private static final String REPO="https://api.github.com/repos/MonsterMunch/orak",ALIAS="orak.defect-report-token.v1";
    private final SharedPreferences prefs;
    DefectReporter(Context c){prefs=c.getSharedPreferences("orak-defect-report-settings",0);}
    boolean enabled(){return prefs.getBoolean("enabled",false)&&!prefs.getString("token","").isEmpty();}
    boolean configured(){return !prefs.getString("token","").isEmpty();}
    boolean credentialReadable(){
        if(!configured())return false;
        try{String value=token();return value.startsWith("github_pat_")&&value.length()>=30&&value.length()<=250;}catch(Exception e){return false;}
    }
    void disable(){prefs.edit().putBoolean("enabled",false).apply();}
    void setEnabled(boolean enable){prefs.edit().putBoolean("enabled",enable&&configured()).apply();}
    void clear()throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);ks.deleteEntry(ALIAS);prefs.edit().clear().commit();}
    private SecretKey key(boolean create)throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);SecretKey result=(SecretKey)ks.getKey(ALIAS,null);if(result!=null||!create)return result;KeyGenerator kg=KeyGenerator.getInstance("AES","AndroidKeyStore");kg.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return kg.generateKey();}
    void configure(String token,boolean automatic)throws Exception{
        if(!token.startsWith("github_pat_")||token.length()<30||token.length()>250)throw new IOException("Use a fine-grained GitHub token");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(true));byte[] raw=token.getBytes(StandardCharsets.UTF_8),enc;try{enc=c.doFinal(raw);}finally{Arrays.fill(raw,(byte)0);}byte[] iv=c.getIV();byte[] all=new byte[iv.length+enc.length];System.arraycopy(iv,0,all,0,iv.length);System.arraycopy(enc,0,all,iv.length,enc.length);if(!prefs.edit().putString("token",Base64.encodeToString(all,Base64.NO_WRAP)).putBoolean("enabled",automatic).commit())throw new IOException("Token could not be saved");
    }
    private String token()throws Exception{byte[] all=Base64.decode(prefs.getString("token",""),Base64.NO_WRAP);SecretKey key=key(false);if(key==null||all.length<29)throw new IOException("Token unavailable");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Arrays.copyOf(all,12)));byte[] raw=c.doFinal(all,12,all.length-12);try{return new String(raw,StandardCharsets.UTF_8);}finally{Arrays.fill(raw,(byte)0);}}
    private static String request(String url,String method,JSONObject payload,String token)throws Exception{
        HttpURLConnection conn=(HttpURLConnection)new URL(url).openConnection();conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(10000);conn.setReadTimeout(15000);conn.setRequestMethod(method);conn.setRequestProperty("Authorization","Bearer "+token);conn.setRequestProperty("Accept","application/vnd.github+json");conn.setRequestProperty("User-Agent","ORAK-device-self-tests");conn.setRequestProperty("X-GitHub-Api-Version","2022-11-28");
        try{if(payload!=null){conn.setDoOutput(true);conn.setRequestProperty("Content-Type","application/json");try(OutputStream out=conn.getOutputStream()){out.write(payload.toString().getBytes(StandardCharsets.UTF_8));}}
            int status=conn.getResponseCode();if(status<200||status>=300)throw new IOException("GitHub HTTP "+status);
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2*1024*1024)throw new IOException("Response size");out.write(b,0,n);}return out.toString("UTF-8");}
        }finally{conn.disconnect();}
    }
    /** Retry safe: first look for a previously created marker when no local receipt exists. */
    interface Transport { String request(String url,String method,JSONObject payload)throws Exception; }
    void submit(JSONObject row,DefectJournal journal)throws Exception{
        if(!DefectJournal.pending(row))return;
        String credential=token();
        submitWithTransport(row,journal,(url,method,payload)->request(url,method,payload,credential));
    }
    /** Shared submission protocol; isolated self-tests provide a no-network transport. */
    static void submitWithTransport(JSONObject row,DefectJournal journal,Transport transport)throws Exception{
        String id=row.getString("id");if(!id.matches("[A-Z]{2,6}-[0-9]{3}"))throw new IOException("Invalid check ID");
        int occurrence=row.optInt("count");if(!DefectJournal.pending(row))return;boolean failurePending=occurrence>row.optInt("reportedCount");
        int issue=row.optInt("issue");String marker="ORAK-SELFTEST-"+id;
        if(issue==0){
            String query=URLEncoder.encode("repo:MonsterMunch/orak is:issue in:body "+marker,"UTF-8");
            JSONObject search=new JSONObject(transport.request("https://api.github.com/search/issues?q="+query,"GET",null));if(search.optBoolean("incomplete_results"))throw new IOException("Incomplete duplicate search");
            JSONArray items=search.getJSONArray("items");for(int i=0;i<items.length();i++){JSONObject item=items.getJSONObject(i);if(item.optString("body").contains(marker)){issue=item.getInt("number");break;}}
        }
        if(issue==0){JSONObject result=new JSONObject(transport.request(REPO+"/issues","POST",new JSONObject().put("title",DefectJournal.title(row)).put("body",DefectJournal.body(row))));issue=result.getInt("number");}
        else if(failurePending){String commentMarker="ORAK-OCCURRENCE-"+id+"-"+occurrence+"-"+row.optString("lastRun");JSONArray comments=new JSONArray(transport.request(REPO+"/issues/"+issue+"/comments?per_page=100&sort=created&direction=desc","GET",null));boolean exists=false;for(int i=0;i<comments.length();i++)if(comments.getJSONObject(i).optString("body").contains(commentMarker))exists=true;
            if(!exists)transport.request(REPO+"/issues/"+issue+"/comments","POST",new JSONObject().put("body",commentMarker+"\n\n"+DefectJournal.body(row)));}
        journal.reported(id,issue,"https://github.com/MonsterMunch/orak/issues/"+issue,occurrence);
        if(DefectJournal.pendingPass(row)){
            String version=row.getString("passVersion");int passCount=row.getInt("passCount");
            // One evidence receipt per passing version and recorded failure count. Never closes an issue.
            JSONObject target=new JSONObject(transport.request(REPO+"/issues/"+issue,"GET",null));
            if("open".equals(target.optString("state"))){
                String passMarker="ORAK-PASS-"+id+"-"+version+"-"+passCount;
                JSONArray comments=new JSONArray(transport.request(REPO+"/issues/"+issue+"/comments?per_page=100&sort=created&direction=desc","GET",null));
                boolean exists=false;for(int i=0;i<comments.length();i++)if(comments.getJSONObject(i).optString("body").contains(passMarker))exists=true;
                if(!exists)transport.request(REPO+"/issues/"+issue+"/comments","POST",new JSONObject().put("body",passMarker+"\n\n"+DefectJournal.passBody(row)));
            }
            journal.reportedPass(id,version,passCount);
        }
    }
    /** A user-reviewed report, separate from source-free automatic self-test diagnostics. */
    int submitUserDefect(String requestId,String title,String description,String version,JSONObject diagnostics)throws Exception{
        String credential=token();
        return submitUserWithTransport(requestId,title,description,version,diagnostics,(url,method,payload)->request(url,method,payload,credential));
    }
    static int submitUserWithTransport(String requestId,String title,String description,String version,JSONObject diagnostics,Transport transport)throws Exception{
        if(!requestId.matches("[0-9a-fA-F-]{36}")||title.trim().isEmpty()||title.length()>120||description.trim().isEmpty()||description.length()>3000)throw new IOException("Invalid report");
        String marker="ORAK-USER-DEFECT-"+requestId;
        String query=URLEncoder.encode("repo:MonsterMunch/orak is:issue in:body "+marker,"UTF-8");
        JSONObject existing=new JSONObject(transport.request("https://api.github.com/search/issues?q="+query,"GET",null));
        if(existing.optBoolean("incomplete_results"))throw new IOException("Incomplete duplicate search");
        JSONArray items=existing.getJSONArray("items");for(int i=0;i<items.length();i++){JSONObject issue=items.getJSONObject(i);if(issue.optString("body").contains(marker))return issue.getInt("number");}
        String body=marker+"\n\nUser-reviewed in-app defect report\nApp version: "+version+"\n\n"+description+(diagnostics==null?"":"\n\n"+DefectDiagnostics.format(diagnostics));
        JSONObject issue=new JSONObject(transport.request(REPO+"/issues","POST",new JSONObject().put("title",title).put("body",body)));return issue.getInt("number");
    }
    void submitPending(DefectJournal journal)throws Exception{if(!enabled())return;JSONArray rows=journal.entries();int count=0;for(int i=0;i<rows.length()&&count<5;i++){JSONObject row=rows.getJSONObject(i);if(DefectJournal.pending(row)){submit(row,journal);count++;}}}
}
