package ie.dory.pocket;
import android.content.*;
import androidx.annotation.NonNull;
import androidx.work.*;
import java.util.concurrent.TimeUnit;

/** Durable network-constrained reporting independent of a visible Activity. */
public final class BackgroundReceiptWorker extends Worker {
    private static final String PERIODIC="orak-background-receipts",IMMEDIATE="orak-background-receipt-wakeup";
    private static final Object SEND_LOCK=new Object();
    public BackgroundReceiptWorker(@NonNull Context c,@NonNull WorkerParameters params){super(c,params);}
    static void schedule(Context c,boolean immediate){
        Constraints network=new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        WorkManager wm=WorkManager.getInstance(c);
        wm.enqueueUniquePeriodicWork(PERIODIC,ExistingPeriodicWorkPolicy.KEEP,new PeriodicWorkRequest.Builder(BackgroundReceiptWorker.class,15,TimeUnit.MINUTES).setConstraints(network).build());
        if(immediate)wm.enqueueUniqueWork(IMMEDIATE,ExistingWorkPolicy.KEEP,new OneTimeWorkRequest.Builder(BackgroundReceiptWorker.class).setConstraints(network).build());
    }
    static void deliver(Context c,SharedPreferences p)throws Exception{
        synchronized(SEND_LOCK){DefectReporter reporter=new DefectReporter(c);if(!reporter.enabled())return;
            DefectJournal journal=new DefectJournal(c);
            try{if(journal.summary().pending>0)reporter.submitPending(journal);}
            finally{reporter.submitAcceptanceOutbox(p);}
        }
    }
    @NonNull @Override public Result doWork(){
        Context c=getApplicationContext();
        try{SharedPreferences p=AutoUpdateInstaller.activityState(c);String version=Long.toString(UpdateEvidence.installed(c).getLongVersionCode());DefectReporter.recordLifecycle(p,version,DefectReporter.Lifecycle.INSTALLED_OBSERVED);deliver(c,p);return Result.success();}
        catch(Exception e){MainActivity.appLog(c.getFilesDir(),"Background QA delivery deferred · "+e.getClass().getSimpleName());return Result.retry();}
    }
}
