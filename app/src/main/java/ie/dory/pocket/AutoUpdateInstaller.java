package ie.dory.pocket;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Locale;

/** Stage only CI-published, same-package, same-signer APKs. Android retains final install authority. */
final class AutoUpdateInstaller {
    static final String ACTION="ie.dory.pocket.AUTO_UPDATE_RESULT";
    private static final String PREF="orak-unattended-update-v1";
    static final int NOTICE=156;
    private static volatile Intent pendingApproval;
    static SharedPreferences state(Context c){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE);}
    static SharedPreferences activityState(Context c){
        String name=MainActivity.class.getName(),prefix=c.getPackageName()+".";
        return c.getSharedPreferences(name.startsWith(prefix)?name.substring(prefix.length()):name,Context.MODE_PRIVATE);
    }
    static boolean eligible(int sdk,int target,boolean optedIn,boolean permission,boolean idle){
        int minimum=sdk>=37?35:sdk==36?34:sdk==35?33:sdk==34?31:sdk==33?30:29;
        return sdk>=31&&target>=minimum&&optedIn&&permission&&idle;
    }
    static boolean mayAttempt(SharedPreferences p,long code,long now){
        if(code!=p.getLong("code",-1))return !"COMMITTED".equals(p.getString("status",""))&&!"PENDING_USER_ACTION".equals(p.getString("status",""));
        String status=p.getString("status","");
        if("PENDING_USER_ACTION".equals(status)||"COMMITTED".equals(status)||"INSTALLED".equals(status))return false;
        return p.getInt("attempts",0)<3&&now>=p.getLong("retry_at",0);
    }
    static String assetKey(String pkg){return "ie.orak.mobile".equals(pkg)?"orak-mobile.apk":"app-release.apk";}
    static JSONObject verifiedEvidence(JSONObject e,long version,String pkg)throws Exception{
        if(e.optInt("schema")!=1||!e.optBoolean("release_ready")||!"PASSED".equals(e.optString("ci_status"))||e.optLong("run",-1)!=version||!e.optString("commit").matches("[a-f0-9]{40}"))throw new SecurityException("Unverified release evidence");
        JSONObject apk=e.getJSONObject("apks").getJSONObject(assetKey(pkg));
        if(apk.optLong("bytes",0)<=0||apk.optLong("bytes")>32000000L||!apk.optString("sha256").matches("[a-f0-9]{64}"))throw new SecurityException("Invalid release APK evidence");
        return apk;
    }
    static JSONObject fetchEvidence(long version,String pkg)throws Exception{
        URL url=new URL("https://github.com/MonsterMunch/orak/releases/download/android-build-"+version+"/engineering-evidence-v"+version+".json");
        HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setConnectTimeout(10000);c.setReadTimeout(10000);c.setRequestProperty("User-Agent","ORAK-Android");
        try{if(c.getResponseCode()!=200||!"https".equals(c.getURL().getProtocol()))throw new IOException("Release evidence unavailable");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>262144)throw new IOException("Release evidence oversized");out.write(buf,0,n);}return verifiedEvidence(new JSONObject(out.toString("UTF-8")),version,pkg);}
        }finally{c.disconnect();}
    }
    static String hex(byte[] bytes){StringBuilder b=new StringBuilder();for(byte v:bytes)b.append(String.format(Locale.ROOT,"%02x",v&255));return b.toString();}
    static boolean matchesArtifact(JSONObject evidence,long size,String sha){return evidence.optLong("bytes",-1)==size&&evidence.optString("sha256").equals(sha);}
    static int stage(Context c,File apk,long version)throws Exception{
        PackageInfo installed=UpdateEvidence.installed(c),candidate=UpdateEvidence.inspectCandidate(c,apk,installed,version);
        JSONObject evidence=fetchEvidence(version,c.getPackageName());if(apk.length()!=evidence.getLong("bytes"))throw new SecurityException("APK size mismatch");
        PackageInstaller installer=c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);params.setSize(apk.length());
        int id=installer.createSession(params);
        try(PackageInstaller.Session session=installer.openSession(id);InputStream in=new FileInputStream(apk);OutputStream out=session.openWrite("base.apk",0,apk.length())){
            MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] buf=new byte[131072];int n;long bytes=0;
            while((n=in.read(buf))!=-1){out.write(buf,0,n);digest.update(buf,0,n);bytes+=n;}
            if(!matchesArtifact(evidence,bytes,hex(digest.digest())))throw new SecurityException("APK digest mismatch");
            session.fsync(out);UpdateEvidence.prepare(c,installed,candidate);
        }catch(Exception e){abandon(c,id);throw e;}
        return id;
    }
    static boolean recordSessionSuccess(SharedPreferences p,long code,int session){
        if(code!=p.getLong("code",-1)||session!=p.getInt("session",-1)||code<=0||session<0)return false;
        String status=p.getString("status","");
        return ("COMMITTED".equals(status)||"PENDING_USER_ACTION".equals(status)||"INSTALLED".equals(status))&&p.edit().putBoolean("session_success",true).commit();
    }
    static boolean confirmInstalled(SharedPreferences p,long observed,boolean exactUpgrade){
        return exactUpgrade&&observed==p.getLong("code",-1)&&p.getBoolean("session_success",false)&&p.edit().putString("status","INSTALLED").commit();
    }
    static void reconcile(Context c){
        SharedPreferences p=state(c);String status=p.getString("status","");
        if(!"COMMITTED".equals(status)&&!"PENDING_USER_ACTION".equals(status))return;
        long code=p.getLong("code",-1);
        try{
            PackageInfo actual=UpdateEvidence.installed(c);
            if(actual.getLongVersionCode()>=code){confirmInstalled(p,actual.getLongVersionCode(),UpdateEvidence.exactUpgrade(c,actual)&&UpdateEvidence.identityPreserved(c,actual));return;}
            int id=p.getInt("session",-1);
            if(System.currentTimeMillis()-p.getLong("submitted_at",0)>600000L&&c.getPackageManager().getPackageInstaller().getSessionInfo(id)==null)failed(c,code);
        }catch(Exception ignored){}
    }
    static void abandon(Context c,int id){try{c.getPackageManager().getPackageInstaller().abandonSession(id);}catch(Exception ignored){}}
    static void commit(Context c,int id,long code)throws Exception{
        SharedPreferences p=state(c);int attempts=code==p.getLong("code",-1)?p.getInt("attempts",0):0;
        if(!p.edit().putLong("code",code).putInt("session",id).putInt("attempts",attempts+1).putString("status","COMMITTED").putLong("submitted_at",System.currentTimeMillis()).putBoolean("required_user_action",false).putBoolean("session_success",false).commit())throw new IOException("Install state not saved");
        Intent callback=new Intent(c,AutoUpdateResultReceiver.class).setAction(ACTION).putExtra("expected_code",code);
        PendingIntent pending=PendingIntent.getBroadcast(c,id,callback,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE);
        try(PackageInstaller.Session session=c.getPackageManager().getPackageInstaller().openSession(id)){session.commit(pending.getIntentSender());}
        catch(Exception e){failed(c,code);abandon(c,id);throw e;}
    }
    static void failed(Context c,long code){SharedPreferences p=state(c);int attempts=code==p.getLong("code",-1)?Math.max(1,p.getInt("attempts",0)):1;p.edit().putLong("code",code).putInt("attempts",attempts).putString("status","FAILED").putLong("retry_at",System.currentTimeMillis()+3600000L).commit();}
    static boolean permissionNoticeDue(long installed,long offered,long notified){return offered>installed&&offered!=notified;}
    static void notifyInstallPermission(Context c,long offered){
        try{
            long installed=UpdateEvidence.installed(c).getLongVersionCode();SharedPreferences p=state(c);
            if(!permissionNoticeDue(installed,offered,p.getLong("permission_notified_code",-1)))return;
            SharedPreferences qa=activityState(c);
            DefectReporter.recordLifecycle(qa,Long.toString(installed),DefectReporter.Lifecycle.UPDATE_PERMISSION_REQUIRED);
            BackgroundReceiptWorker.schedule(c,true);
            NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(nm==null||!nm.areNotificationsEnabled())return;
            String channel="orak-update-approval";nm.createNotificationChannel(new NotificationChannel(channel,"ORAK system update approval",NotificationManager.IMPORTANCE_DEFAULT));
            Intent settings=new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,android.net.Uri.parse("package:"+c.getPackageName()));
            PendingIntent action=PendingIntent.getActivity(c,NOTICE+1,settings,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            nm.notify(NOTICE+1,new Notification.Builder(c,channel).setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("ORAK update needs Android permission").setContentText("Allow ORAK to install signed updates in Android Settings.").setContentIntent(action).setAutoCancel(true).build());
            p.edit().putLong("permission_notified_code",offered).commit();
        }catch(Exception ignored){}
    }
    static void showPendingApproval(Activity activity){
        Intent approval=pendingApproval;if(approval==null)return;
        if(!"PENDING_USER_ACTION".equals(state(activity).getString("status",""))) {pendingApproval=null;return;}
        NotificationManager nm=(NotificationManager)activity.getSystemService(Context.NOTIFICATION_SERVICE);
        if(nm!=null&&nm.areNotificationsEnabled())return;
        pendingApproval=null;try{activity.startActivity(approval);}catch(RuntimeException ignored){pendingApproval=approval;}
    }
    static void notifyApproval(Context c,Intent approval,int session){
        if(approval==null)return;pendingApproval=approval;NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(nm==null||!nm.areNotificationsEnabled())return;
        String channel="orak-update-approval";nm.createNotificationChannel(new NotificationChannel(channel,"ORAK system update approval",NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent action=PendingIntent.getActivity(c,session,approval,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        nm.notify(NOTICE,new Notification.Builder(c,channel).setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("ORAK update requires Android approval").setContentText("Tap to confirm the signed update. Testing resumes automatically.").setContentIntent(action).setAutoCancel(true).build());
    }
}
