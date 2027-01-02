package ie.dory.pocket;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import androidx.annotation.NonNull;
import androidx.work.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** Exact installed-version acceptance without launching an Activity. Fixtures and native inference remain local. */
public final class BackgroundAcceptanceWorker extends Worker {
    private static final String PERIODIC="orak-acceptance-periodic",IMMEDIATE="orak-acceptance-wakeup",CHANNEL="orak-acceptance";
    static volatile boolean running;
    public BackgroundAcceptanceWorker(@NonNull Context c,@NonNull WorkerParameters p){super(c,p);}
    static void schedule(Context c,boolean immediate){
        Constraints constraints=new Constraints.Builder().setRequiresBatteryNotLow(true).build();
        WorkManager wm=WorkManager.getInstance(c);
        wm.enqueueUniquePeriodicWork(PERIODIC,ExistingPeriodicWorkPolicy.KEEP,new PeriodicWorkRequest.Builder(BackgroundAcceptanceWorker.class,15,TimeUnit.MINUTES).setConstraints(constraints).build());
        if(immediate)wm.enqueueUniqueWork(IMMEDIATE,ExistingWorkPolicy.KEEP,new OneTimeWorkRequest.Builder(BackgroundAcceptanceWorker.class).setConstraints(constraints).build());
    }
    static boolean due(String current,String completed,boolean previouslyMissing,boolean modelAvailable,int attempts){
        // Interactive completion is not proof of the independent worker path.
        return (!current.equals(completed)||previouslyMissing&&modelAvailable)&&attempts<3;
    }
    private static boolean enabled(SharedPreferences p,String version){return p.getBoolean("auto_selftest",true)&&!version.equals(p.getString("selftest_stop_version",""));}
    private static boolean charging(Context c){BatteryManager bm=(BatteryManager)c.getSystemService(Context.BATTERY_SERVICE);return bm!=null&&bm.isCharging();}
    private ForegroundInfo foreground(Context c){
        NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Automatic device tests",NotificationManager.IMPORTANCE_LOW));
        Notification n=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("ORAK automatic device tests").setContentText("Testing this installed version locally").setOngoing(true).build();
        return new ForegroundInfo(4361,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
    }
    @NonNull @Override public Result doWork(){
        Context c=getApplicationContext();SharedPreferences p=AutoUpdateInstaller.activityState(c);
        String version;try{version=Long.toString(UpdateEvidence.installed(c).getLongVersionCode());}catch(Exception e){return Result.retry();}
        if(!enabled(p,version))return Result.success();
        int slot=p.getInt("variant",0),threads=InferencePolicy.threads(p.getInt("threads_"+slot,6),Runtime.getRuntime().availableProcessors());
        File model=HeadlessQaEngine.verifiedCachedModel(c,p,slot);
        boolean full=false;
        String smoke="qa_headless_smoke_",regression="qa_headless_full_";
        if(!due(version,p.getString(smoke+"done",""),p.getBoolean(smoke+"missing",false),model!=null,attempts(p,smoke,version))){
            if(!charging(c)||!p.getBoolean("auto_full_selftest",true)||!due(version,p.getString(regression+"done",""),p.getBoolean(regression+"missing",false),model!=null,attempts(p,regression,version)))return Result.success();
            full=true;
        }
        final boolean selectedFull=full;final String profile=full?"full":"smoke",prefix=full?regression:smoke;
        synchronized(BackgroundUpdateWorker.ACTIVITY_GATE){
            if(isStopped()||!BackgroundUpdateWorker.idle(c)||!MainActivity.SELF_TEST_PROCESS_ACTIVE.compareAndSet(false,true))return Result.success();
            running=true;
        }
        HeadlessQaEngine engine=null;
        BooleanSupplier cancelled=()->isStopped()||!enabled(p,version)||!BackgroundUpdateWorker.idle(c)||selectedFull&&!charging(c);
        try{
            try{setForegroundAsync(foreground(c)).get(10,TimeUnit.SECONDS);}catch(Exception unavailable){DefectReporter.recordLifecycle(p,version,DefectReporter.Lifecycle.HEADLESS_FOREGROUND_DEFERRED);return Result.retry();}
            if(cancelled.getAsBoolean())return Result.success();
            if(!p.edit().putString(prefix+"version",version).putInt(prefix+"attempts",attempts(p,prefix,version)+1).putString(prefix+"partial","").commit())return Result.retry();
            DefectReporter.recordLifecycle(p,version,full?DefectReporter.Lifecycle.HEADLESS_FULL_STARTED:DefectReporter.Lifecycle.HEADLESS_SMOKE_STARTED);
            BackgroundReceiptWorker.schedule(c,true);
            if(model!=null){
                engine=new HeadlessQaEngine(c,model,slot,threads,cancelled);
                try{engine.start();}catch(Exception startup){engine.close();MainActivity.appLog(c.getFilesDir(),"Background native startup unavailable · "+startup.getClass().getSimpleName());}
            }
            final HeadlessQaEngine nativeEngine=engine;
            final String run=UUID.randomUUID().toString();
            final DefectJournal journal=new DefectJournal(c);
            Map<String,JSONObject> evidence=new HashMap<>();
            String report=PhoneSelfTest.run(c,nativeEngine!=null&&nativeEngine.alive()?nativeEngine:null,full,progress->{
                String terminal=PhoneSelfTest.latestTerminalLine(progress);
                if(!terminal.isEmpty()){
                    p.edit().putString(prefix+"partial",progress).commit();
                    try{journal.capture(run,version,profile,terminal,System.currentTimeMillis(),evidence);}catch(Exception e){MainActivity.appLog(c.getFilesDir(),"Background defect checkpoint deferred");}
                }
            },cancelled,(id,error)->evidence.put(id,DefectDiagnostics.capture(c,slot,threads,nativeEngine!=null&&nativeEngine.alive(),nativeEngine!=null&&nativeEngine.alive(),false,false,nativeEngine==null?0:nativeEngine.session(),nativeEngine==null?-1:nativeEngine.age(),error)));
            if(cancelled.getAsBoolean()){
                // Normal foreground use is a yield, not a failed attempt.
                p.edit().putInt(prefix+"attempts",Math.max(0,attempts(p,prefix,version)-1)).commit();return Result.success();
            }
            journal.capture(run,version,profile,report,System.currentTimeMillis(),evidence);
            boolean missing=nativeEngine==null||!nativeEngine.alive();
            SharedPreferences.Editor receipt=p.edit().putString(prefix+"done",version).putBoolean(prefix+"missing",missing).putString(prefix+"report",report).remove(prefix+"partial");
            if(!DefectReporter.commitHeadlessAcceptance(p,receipt,version,full,report))return Result.retry();
            return Result.success();
        }catch(Exception e){MainActivity.appLog(c.getFilesDir(),"Background acceptance deferred · "+e.getClass().getSimpleName());return Result.retry();}
        finally{
            if(engine!=null)engine.close();
            synchronized(BackgroundUpdateWorker.ACTIVITY_GATE){running=false;MainActivity.SELF_TEST_PROCESS_ACTIVE.set(false);}
            BackgroundReceiptWorker.schedule(c,true);
        }
    }
    private static int attempts(SharedPreferences p,String prefix,String version){return version.equals(p.getString(prefix+"version",""))?p.getInt(prefix+"attempts",0):0;}
}
