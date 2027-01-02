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
    void clear()throws Exception{disable();KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);ks.deleteEntry(ALIAS);prefs.edit().clear().commit();}
    private SecretKey key(boolean create)throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);SecretKey result=(SecretKey)ks.getKey(ALIAS,null);if(result!=null||!create)return result;KeyGenerator kg=KeyGenerator.getInstance("AES","AndroidKeyStore");kg.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return kg.generateKey();}
    void configure(String token,boolean automatic)throws Exception{
        if(!token.startsWith("github_pat_")||token.length()<30||token.length()>250)throw new IOException("Use a fine-grained GitHub token");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(true));byte[] raw=token.getBytes(StandardCharsets.UTF_8),enc;try{enc=c.doFinal(raw);}finally{Arrays.fill(raw,(byte)0);}byte[] iv=c.getIV();byte[] all=new byte[iv.length+enc.length];System.arraycopy(iv,0,all,0,iv.length);System.arraycopy(enc,0,all,iv.length,enc.length);if(!prefs.edit().putString("token",Base64.encodeToString(all,Base64.NO_WRAP)).putBoolean("enabled",automatic).commit())throw new IOException("Token could not be saved");
    }
    private String token()throws Exception{byte[] all=Base64.decode(prefs.getString("token",""),Base64.NO_WRAP);SecretKey key=key(false);if(key==null||all.length<29)throw new IOException("Token unavailable");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Arrays.copyOf(all,12)));byte[] raw=c.doFinal(all,12,all.length-12);try{return new String(raw,StandardCharsets.UTF_8);}finally{Arrays.fill(raw,(byte)0);}}
    private static final okhttp3.OkHttpClient HTTP=new okhttp3.OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(10,java.util.concurrent.TimeUnit.SECONDS).readTimeout(15,java.util.concurrent.TimeUnit.SECONDS).callTimeout(30,java.util.concurrent.TimeUnit.SECONDS).build();
    private static String request(String url,String method,JSONObject payload,String token)throws Exception{
        okhttp3.HttpUrl target=okhttp3.HttpUrl.parse(url);if(target==null||!target.isHttps()||!target.host().equals("api.github.com"))throw new IOException("Invalid GitHub endpoint");
        okhttp3.RequestBody body=payload==null?null:okhttp3.RequestBody.create(okhttp3.MediaType.parse("application/json; charset=utf-8"),payload.toString());
        okhttp3.Request request=new okhttp3.Request.Builder().url(target).header("Authorization","Bearer "+token).header("Accept","application/vnd.github+json").header("User-Agent","ORAK-device-self-tests").header("X-GitHub-Api-Version","2022-11-28").method(method,body).build();
        try(okhttp3.Response response=HTTP.newCall(request).execute()){
            if(!response.isSuccessful())throw new IOException("GitHub HTTP "+response.code());
            okhttp3.ResponseBody data=response.body();if(data==null)throw new IOException("Missing GitHub response");
            try(InputStream in=data.byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2*1024*1024)throw new IOException("Response size");out.write(b,0,n);}return out.toString("UTF-8");}
        }
    }
    private static boolean marked(JSONObject item,String marker){for(String line:item.optString("body").split("\\R"))if(line.trim().equals(marker))return true;return false;}
    private static JSONObject matchingIssue(Transport transport,int issue,String marker)throws Exception{
        JSONObject target=new JSONObject(transport.request(REPO+"/issues/"+issue,"GET",null));
        if(target.optInt("number")!=issue||!marked(target,marker)||target.has("pull_request"))throw new IOException("GitHub issue identity mismatch");return target;
    }
    /** Retry safe: first look for a previously created marker when no local receipt exists. */
    interface Transport { String request(String url,String method,JSONObject payload)throws Exception; }
    void submit(JSONObject row,DefectJournal journal)throws Exception{
        if(!DefectJournal.pending(row))return;
        String credential=token();
        submitWithTransport(row,journal,(url,method,payload)->request(url,method,payload,credential));
    }
    /** Shared submission protocol; isolated self-tests provide a no-network transport. */
    static synchronized void submitWithTransport(JSONObject row,DefectJournal journal,Transport transport)throws Exception{
        String id=row.getString("id");if(!id.matches("[A-Z]{2,6}-[0-9]{3}"))throw new IOException("Invalid check ID");
        JSONObject current=journal.entry(id);if(current==null)return;row=current;int occurrence=row.optInt("count");if(!DefectJournal.pending(row))return;boolean failurePending=occurrence>row.optInt("reportedCount");
        int issue=row.optInt("issue");String marker="ORAK-SELFTEST-"+id;
        String commentMarker="ORAK-OCCURRENCE-"+id+"-"+occurrence+"-"+row.optString("lastRun");
        if(issue==0){
            String query=URLEncoder.encode("repo:MonsterMunch/orak is:issue in:body "+marker,"UTF-8");
            JSONObject search=new JSONObject(transport.request("https://api.github.com/search/issues?q="+query,"GET",null));if(search.optBoolean("incomplete_results"))throw new IOException("Incomplete duplicate search");
            JSONArray items=search.getJSONArray("items");for(int i=0;i<items.length();i++){JSONObject item=items.getJSONObject(i);if(marked(item,marker)&&!item.has("pull_request")){issue=item.getInt("number");break;}}
        }
        JSONObject target;
        if(issue==0){
            JSONObject result=new JSONObject(transport.request(REPO+"/issues","POST",new JSONObject().put("title",DefectJournal.title(row)).put("body",DefectJournal.body(row)+"\n\n"+commentMarker)));issue=result.getInt("number");
            if(issue<=0||!marked(result,marker))throw new IOException("Invalid created issue receipt");target=result;
        }else{
            target=matchingIssue(transport,issue,marker);
            if(failurePending){
                if("closed".equals(target.optString("state"))){
                    JSONObject reopened=new JSONObject(transport.request(REPO+"/issues/"+issue,"PATCH",new JSONObject().put("state","open")));
                    if(reopened.optInt("number")!=issue||!marked(reopened,marker)||!"open".equals(reopened.optString("state")))throw new IOException("GitHub reopen not confirmed");target=reopened;
                }
                if(!"open".equals(target.optString("state")))throw new IOException("GitHub issue not open");
                if(!marked(target,commentMarker)){
                    JSONArray comments=new JSONArray(transport.request(REPO+"/issues/"+issue+"/comments?per_page=100&sort=created&direction=desc","GET",null));boolean exists=false;for(int i=0;i<comments.length();i++)if(marked(comments.getJSONObject(i),commentMarker))exists=true;
                    if(!exists)transport.request(REPO+"/issues/"+issue+"/comments","POST",new JSONObject().put("body",commentMarker+"\n\n"+DefectJournal.body(row)));
                }
            }
        }
        journal.reported(id,issue,"https://github.com/MonsterMunch/orak/issues/"+issue,occurrence);
        if(DefectJournal.pendingPass(row)){
            String version=row.getString("passVersion");int passCount=row.getInt("passCount");
            // Recovery evidence never changes issue state. Verify identity before any write.
            if("open".equals(target.optString("state"))){
                String passMarker="ORAK-PASS-"+id+"-"+version+"-"+passCount;
                JSONArray comments=new JSONArray(transport.request(REPO+"/issues/"+issue+"/comments?per_page=100&sort=created&direction=desc","GET",null));
                boolean exists=false;for(int i=0;i<comments.length();i++)if(marked(comments.getJSONObject(i),passMarker))exists=true;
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
    private static final class ConsentRevoked extends IOException {}
    static Transport consentGuard(java.util.function.BooleanSupplier allowed,Transport underlying){
        return (url,method,payload)->{if(!allowed.getAsBoolean())throw new ConsentRevoked();return underlying.request(url,method,payload);};
    }
    void submitPending(DefectJournal journal)throws Exception{
        if(!enabled())return;
        String encrypted=prefs.getString("token","");String credential=token();
        submitPendingWithTransport(journal,consentGuard(()->enabled()&&encrypted.equals(prefs.getString("token","")),(url,method,payload)->request(url,method,payload,credential)));
    }
    private static final Object ACCEPTANCE_LOCK=new Object();
    private static final String ACCEPTANCE_PREFIX="qa_pending_";
    private static String acceptanceKey(String version,boolean full){return ACCEPTANCE_PREFIX+version+"_"+(full?"full":"smoke");}
    /** Persist the safe receipt atomically with the completed local profile, even when offline. */
    static boolean commitAcceptance(SharedPreferences state,SharedPreferences.Editor completed,String version,boolean full,String report)throws Exception{
        String body=PhoneSelfTest.publicAcceptanceReceipt(version,full,report);
        synchronized(ACCEPTANCE_LOCK){seedAcceptanceOutbox(state);return completed.putString(acceptanceKey(version,full),body).commit();}
    }
    /** Never let a later interactive receipt overwrite undelivered independent execution evidence. */
    static boolean commitHeadlessAcceptance(SharedPreferences state,SharedPreferences.Editor completed,String version,boolean full,String report)throws Exception{
        String body=PhoneSelfTest.publicAcceptanceReceipt(version,full,report);
        synchronized(ACCEPTANCE_LOCK){seedAcceptanceOutbox(state);return completed.putString(acceptanceKey(version,full)+"_headless",body).commit();}
    }
    /** Import last completed profiles from older releases once; never persist their raw reports in the outbox. */
    static void seedAcceptanceOutbox(SharedPreferences state)throws Exception{
        synchronized(ACCEPTANCE_LOCK){
            if(state.getBoolean("qa_outbox_migrated",false))return;
            SharedPreferences.Editor edit=state.edit();
            for(String profile:new String[]{"smoke","full"}){
                boolean full="full".equals(profile);String version=state.getString("selftest_last_version_"+profile,""),report=state.getString("selftest_last_"+profile,"");
                if(version.matches("[0-9]{1,12}")&&!report.isEmpty()&&!state.contains(acceptanceKey(version,full)))edit.putString(acceptanceKey(version,full),PhoneSelfTest.publicAcceptanceReceipt(version,full,report));
            }
            if(!edit.putBoolean("qa_outbox_migrated",true).commit())throw new IOException("QA outbox migration failed");
        }
    }
    void submitAcceptanceOutbox(SharedPreferences state)throws Exception{
        if(!enabled())return;
        seedAcceptanceOutbox(state);
        String encrypted=prefs.getString("token",""),credential=token();
        Transport guarded=consentGuard(()->enabled()&&encrypted.equals(prefs.getString("token","")),(url,method,payload)->request(url,method,payload,credential));
        try{flushAcceptanceOutbox(state,guarded);}finally{flushLifecycle(state,guarded);}
    }
    static void flushAcceptanceOutbox(SharedPreferences state,Transport transport)throws Exception{
        int attempts=0,failures=0;
        Map<String,?> snapshot=state.getAll();List<String> keys=new ArrayList<>();
        for(String key:snapshot.keySet())if(key.matches("qa_pending_[0-9]{1,12}_(smoke|full)(_headless)?")&&snapshot.get(key) instanceof String)keys.add(key);
        // Oldest versions first, with a bounded number of network submissions per cycle.
        keys.sort(Comparator.comparingLong(key->Long.parseLong(key.split("_")[2])));
        int start=keys.indexOf(state.getString("qa_outbox_cursor",""));
        for(int offset=0;offset<keys.size()&&attempts++<4;offset++){
            String key=keys.get((start+1+offset)%keys.size());
            if(!state.edit().putString("qa_outbox_cursor",key).commit())throw new IOException("QA outbox cursor failed");
            String[] parts=key.split("_");String body=(String)snapshot.get(key);
            try{
                submitAcceptanceBody(parts[2],"full".equals(parts[3]),body,transport);
                synchronized(ACCEPTANCE_LOCK){
                    if(body.equals(state.getString(key,""))&&!state.edit().remove(key).commit())throw new IOException("QA outbox acknowledgement failed");
                }
            }catch(ConsentRevoked stopped){return;}catch(Exception failure){failures++;}
        }
        if(failures>0)throw new IOException("One or more QA receipts deferred");
    }
    /** Source-free intermediate evidence; never a completed acceptance or a PASS. */
    enum Lifecycle { PACKAGE_REPLACED, INSTALLED_OBSERVED, HEADLESS_SMOKE_STARTED, HEADLESS_FULL_STARTED, HEADLESS_FOREGROUND_DEFERRED, UPDATE_PERMISSION_REQUIRED, UPDATE_APPROVAL_REQUIRED }
    private static String lifecycleKey(String version,Lifecycle event){return "qa_lifecycle_"+version+"_"+event.name();}
    static boolean recordLifecycle(SharedPreferences state,String version,Lifecycle event){
        if(!version.matches("[0-9]{1,12}")||event==null)return false;
        String key=lifecycleKey(version,event);
        synchronized(ACCEPTANCE_LOCK){return state.contains(key)||state.edit().putBoolean(key,false).commit();}
    }
    static void flushLifecycle(SharedPreferences state,Transport transport)throws Exception{
        int sent=0,failed=0;
        Map<String,?> snapshot=state.getAll();
        List<String> keys=new ArrayList<>(snapshot.keySet());Collections.sort(keys);
        for(String key:keys){
            if(!key.matches("qa_lifecycle_[0-9]{1,12}_[A-Z_]+")||!Boolean.FALSE.equals(snapshot.get(key)))continue;
            String[] parts=key.split("_",4);String version=parts[2];Lifecycle event;
            try{event=Lifecycle.valueOf(parts[3]);}catch(IllegalArgumentException unsafe){continue;}
            if(sent++>=4)break;
            String marker="ORAK-LIFECYCLE-"+version+"-"+event.name(),endpoint=REPO+"/issues/141/comments";
            String body=marker+"\n\nInstalled version: "+version+"\nEvent: "+event.name()+"\nLifecycle checkpoint only; no completed acceptance claimed.";
            try{
                JSONArray comments=new JSONArray(transport.request(endpoint+"?per_page=100&sort=created&direction=desc","GET",null));boolean found=false;
                for(int n=0;n<comments.length();n++)if(marked(comments.getJSONObject(n),marker)){found=true;break;}
                if(!found){JSONObject receipt=new JSONObject(transport.request(endpoint,"POST",new JSONObject().put("body",body)));if(receipt.optLong("id")<=0||!marked(receipt,marker))throw new IOException("Lifecycle receipt not confirmed");}
                synchronized(ACCEPTANCE_LOCK){if(!state.edit().putBoolean(key,true).commit())throw new IOException("Lifecycle acknowledgement failed");}
            }catch(ConsentRevoked stopped){return;}catch(Exception error){failed++;}
        }
        if(failed>0)throw new IOException("Lifecycle receipts deferred");
    }
    private static String acceptanceMarker(String version,boolean full,String body)throws Exception{
        byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8));
        StringBuilder id=new StringBuilder();for(int i=0;i<12;i++)id.append(String.format(Locale.ROOT,"%02x",hash[i]&255));
        return "ORAK-QA-"+version+"-"+(full?"FULL":"SMOKE")+"-"+id;
    }
    static void submitAcceptanceWithTransport(String version,boolean full,String report,Transport transport)throws Exception{
        submitAcceptanceBody(version,full,PhoneSelfTest.publicAcceptanceReceipt(version,full,report),transport);
    }
    private static void submitAcceptanceBody(String version,boolean full,String body,Transport transport)throws Exception{
        String[] lines=body.split("\n",-1);
        String ids="(?: none| [A-Z]{2,6}-[0-9]{3}(?:, [A-Z]{2,6}-[0-9]{3})*)";
        if(body.length()>12000||lines.length!=7||!lines[0].equals("ORAK device acceptance · version "+version+" · "+(full?"full":"smoke"))||
            !lines[1].matches("Pass: [0-9]+ · Fail: [0-9]+ · NoRun: [0-9]+ · Harness failures: [0-9]+")||
            !lines[2].matches("Requirements fully passed: [0-9]+/[0-9]+")||!lines[3].matches("Controlled faults detected: [0-9]+/[0-9]+")||
            !lines[4].matches("PASS:"+ids)||!lines[5].matches("FAIL:"+ids)||!lines[6].matches("NORUN:"+ids))throw new IOException("Unsafe QA receipt rejected");
        String marker=acceptanceMarker(version,full,body),endpoint=REPO+"/issues/141/comments";
        JSONArray comments=new JSONArray(transport.request(endpoint+"?per_page=100&sort=created&direction=desc","GET",null));
        for(int i=0;i<comments.length();i++)if(marked(comments.getJSONObject(i),marker))return;
        JSONObject receipt=new JSONObject(transport.request(endpoint,"POST",new JSONObject().put("body",marker+"\n\n"+body)));
        if(receipt.optLong("id")<=0||!marked(receipt,marker))throw new IOException("QA receipt not confirmed");
    }
    static void submitPendingWithTransport(DefectJournal journal,Transport transport)throws Exception{
        JSONArray rows=journal.entries();int size=rows.length(),start=0,attempts=0,failures=0;String cursor=journal.dispatchCursor();
        for(int i=0;i<size;i++)if(cursor.equals(rows.getJSONObject(i).optString("id"))){start=(i+1)%size;break;}
        for(int offset=0;offset<size&&attempts<5;offset++){
            JSONObject row=rows.getJSONObject((start+offset)%size);if(!DefectJournal.pending(row))continue;
            attempts++;journal.advanceDispatch(row.getString("id"));
            try{submitWithTransport(row,journal,transport);}catch(ConsentRevoked stopped){return;}catch(Exception failure){failures++;}
        }
        if(failures>0)throw new IOException("One or more defect reports deferred");
    }
}
