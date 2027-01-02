package ie.dory.pocket;

import android.app.DownloadManager;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import androidx.annotation.NonNull;
import androidx.work.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.TimeUnit;
import org.json.*;

/** Fetch and stage a stable release even when there is no live Activity. Uses the existing durable download queue. */
public final class BackgroundUpdateWorker extends Worker {
    private static final String PERIODIC="orak-background-update",IMMEDIATE="orak-background-update-wakeup";
    private static final Object LOCK=new Object();
    static final Object ACTIVITY_GATE=new Object();
    private static volatile boolean activityAlive, activityStaging;
    private static volatile boolean workerStaging;
    static void activityStarted(){synchronized(ACTIVITY_GATE){activityAlive=true;}}
    static void activityStopped(){synchronized(ACTIVITY_GATE){activityAlive=false;}}
    static void activityStaging(boolean active){activityStaging=active;}
    static boolean headlessIdle(boolean activity,boolean staging,boolean meeting,boolean backup,boolean thermal,boolean battery){return !activity&&!staging&&!meeting&&!backup&&thermal&&battery;}
    static void schedule(Context c,boolean immediate){
        Constraints constraints=new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build();
        WorkManager wm=WorkManager.getInstance(c);
        wm.enqueueUniquePeriodicWork(PERIODIC,ExistingPeriodicWorkPolicy.KEEP,new PeriodicWorkRequest.Builder(BackgroundUpdateWorker.class,15,TimeUnit.MINUTES).setConstraints(constraints).setBackoffCriteria(BackoffPolicy.LINEAR,15,TimeUnit.SECONDS).build());
        if(immediate)wm.enqueueUniqueWork(IMMEDIATE,ExistingWorkPolicy.KEEP,new OneTimeWorkRequest.Builder(BackgroundUpdateWorker.class).setConstraints(constraints).setBackoffCriteria(BackoffPolicy.LINEAR,15,TimeUnit.SECONDS).build());
    }
    public BackgroundUpdateWorker(@NonNull Context c,@NonNull WorkerParameters p){super(c,p);}
    static boolean idle(Context c){
        BatteryManager bm=(BatteryManager)c.getSystemService(Context.BATTERY_SERVICE);PowerManager pm=(PowerManager)c.getSystemService(Context.POWER_SERVICE);
        return headlessIdle(activityAlive,activityStaging||workerStaging,MeetingService.active||MeetingService.finishing,ScheduledBackup.running,pm!=null&&pm.getCurrentThermalStatus()<PowerManager.THERMAL_STATUS_SEVERE,bm!=null&&bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)>=20);
    }
    static boolean offerCurrent(long installed,long selected,long known,long queued){return selected>installed&&UpdateEvidence.nonRegressing(selected,known,queued);}
    // A real queued download gets a bounded short follow-up, not a second 15-minute wait.
    static boolean retryDownload(int status,int attempts){return attempts<4&&(status==DownloadManager.STATUS_PENDING||status==DownloadManager.STATUS_RUNNING||status==DownloadManager.STATUS_PAUSED);}
    private static MainActivity.ReleaseChoice newest(Context c)throws Exception{
        HttpURLConnection conn=(HttpURLConnection)new URL("https://api.github.com/repos/MonsterMunch/orak/releases?per_page=20").openConnection();
        conn.setConnectTimeout(8000);conn.setReadTimeout(10000);conn.setRequestProperty("User-Agent","ORAK-Android");conn.setRequestProperty("Accept","application/vnd.github+json");conn.setUseCaches(false);
        try{
            if(conn.getResponseCode()!=200||!"https".equals(conn.getURL().getProtocol()))throw new IOException("Release lookup unavailable");
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>2097152)throw new IOException("Release metadata oversized");out.write(buf,0,n);}
                return MainActivity.selectPublishedRelease(new JSONArray(out.toString("UTF-8")),"ie.orak.mobile".equals(c.getPackageName()));
            }
        }finally{conn.disconnect();}
    }
    private static boolean allowed(Context c,SharedPreferences p){
        return AutoUpdateInstaller.eligible(Build.VERSION.SDK_INT,c.getApplicationInfo().targetSdkVersion,p.getBoolean("auto_app_updates",true),c.getPackageManager().canRequestPackageInstalls(),idle(c)&&!BackgroundAcceptanceWorker.running);
    }
    private static int status(DownloadManager dm,long id){
        try(Cursor cursor=dm.query(new DownloadManager.Query().setFilterById(id))){return cursor!=null&&cursor.moveToFirst()?cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)):DownloadManager.STATUS_FAILED;}
    }
    private static void remove(DownloadManager dm,SharedPreferences p,long id){if(id>=0)dm.remove(id);p.edit().remove("apk_job").remove("apk_code").remove("apk_name").commit();}
    @NonNull @Override public Result doWork(){
        Context c=getApplicationContext();SharedPreferences p=AutoUpdateInstaller.activityState(c);
        synchronized(LOCK){int staged=-1;long code=-1;
            try{
                if(isStopped()||!p.getBoolean("auto_app_updates",true)||!idle(c)||BackgroundAcceptanceWorker.running)return Result.success();
                AutoUpdateInstaller.reconcile(c);
                MainActivity.ReleaseChoice release=newest(c);code=release.code;
                if(release.url==null||isStopped())return Result.success();
                if(!c.getPackageManager().canRequestPackageInstalls()){AutoUpdateInstaller.notifyInstallPermission(c,code);return Result.success();}
                DownloadManager dm=(DownloadManager)c.getSystemService(Context.DOWNLOAD_SERVICE);if(dm==null)return Result.retry();
                File dir=c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);if(dir==null)return Result.retry();
                String fileName="nemo-update-code"+code+".apk";File apk=new File(dir,fileName);
                long job;
                synchronized(ACTIVITY_GATE){
                    if(!allowed(c,p)||isStopped())return Result.success();
                    long installed=UpdateEvidence.installed(c).getLongVersionCode(),old=p.getLong("apk_job",-1),queued=p.getLong("apk_code",-1);
                    if(!offerCurrent(installed,code,p.getLong("latest_published_code",-1),queued))return Result.success();
                    if(!AutoUpdateInstaller.mayAttempt(AutoUpdateInstaller.state(c),code,System.currentTimeMillis()))return Result.success();
                    p.edit().putLong("latest_published_code",code).commit();
                    if(old>=0&&(queued!=code||status(dm,old)==DownloadManager.STATUS_FAILED)){remove(dm,p,old);old=-1;}
                    if(old<0){
                        if(apk.exists()&&!apk.delete())throw new IOException("Stale download cannot be removed");
                        long id=dm.enqueue(new DownloadManager.Request(Uri.parse(release.url)).setTitle("ORAK "+release.label).setMimeType("application/vnd.android.package-archive").setDestinationInExternalFilesDir(c,Environment.DIRECTORY_DOWNLOADS,fileName).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE).setAllowedOverMetered(true).setAllowedOverRoaming(true));
                        if(!p.edit().putLong("apk_job",id).putLong("apk_code",code).putString("apk_name",fileName).putString("apk_label",release.label).putString("apk_notes",release.notes).putBoolean("apk_auto",true).commit()){dm.remove(id);throw new IOException("Download checkpoint unavailable");}
                        return retryDownload(DownloadManager.STATUS_PENDING,getRunAttemptCount())?Result.retry():Result.success();
                    }
                    if(!p.getBoolean("apk_auto",false)||!fileName.equals(p.getString("apk_name","")))return Result.success();
                    int downloadStatus=status(dm,old);
                    if(downloadStatus!=DownloadManager.STATUS_SUCCESSFUL)return retryDownload(downloadStatus,getRunAttemptCount())?Result.retry():Result.success();
                    job=old;workerStaging=true;
                }
                staged=AutoUpdateInstaller.stage(c,apk,code);
                synchronized(ACTIVITY_GATE){
                    workerStaging=false;
                    if(isStopped()||!allowed(c,p)||!UpdateEvidence.stillCurrent(job,code,p.getLong("apk_job",-1),p.getLong("apk_code",-1),p.getLong("latest_published_code",-1)))return Result.success();
                    AutoUpdateInstaller.commit(c,staged,code);staged=-1;
                }
                return Result.success();
            }catch(SecurityException ex){if(code>0)AutoUpdateInstaller.failed(c,code);MainActivity.appLog(c.getFilesDir(),"Background update rejected");return Result.success();}
            catch(Exception ex){if(code>0&&staged>=0)AutoUpdateInstaller.failed(c,code);MainActivity.appLog(c.getFilesDir(),"Background update deferred · "+ex.getClass().getSimpleName());return Result.retry();}
            finally{workerStaging=false;if(staged>=0)AutoUpdateInstaller.abandon(c,staged);}
        }
    }
}
