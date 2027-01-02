package ie.dory.pocket;
import android.content.*;
import android.content.pm.PackageInstaller;
import android.app.NotificationManager;

/** Non-exported installer callback and system package-replacement wake-up; never trusts a download as an install. */
public final class AutoUpdateResultReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent intent){
        SharedPreferences p=AutoUpdateInstaller.state(c);
        if(Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())){
            try{long installed=UpdateEvidence.installed(c).getLongVersionCode();
                AutoUpdateInstaller.confirmInstalled(p,installed,UpdateEvidence.exactUpgrade(c,UpdateEvidence.installed(c))&&UpdateEvidence.identityPreserved(c,UpdateEvidence.installed(c)));
                SharedPreferences qa=AutoUpdateInstaller.activityState(c);qa.edit().putLong("qa_package_replaced_code",installed).commit();
                DefectReporter.recordLifecycle(qa,Long.toString(installed),DefectReporter.Lifecycle.PACKAGE_REPLACED);
                NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(nm!=null){nm.cancel(AutoUpdateInstaller.NOTICE);nm.cancel(AutoUpdateInstaller.NOTICE+1);}
                BackgroundReceiptWorker.schedule(c,true);BackgroundAcceptanceWorker.schedule(c,true);BackgroundUpdateWorker.schedule(c,true);
            }catch(Exception e){MainActivity.appLog(c.getFilesDir(),"Package replacement checkpoint deferred");}
            return;
        }
        if(!AutoUpdateInstaller.ACTION.equals(intent.getAction()))return;
        long code=intent.getLongExtra("expected_code",-1);int session=intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,-1);
        if(code!=p.getLong("code",-2)||session!=p.getInt("session",-2)||"INSTALLED".equals(p.getString("status","")))return;
        int status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
            if("PENDING_USER_ACTION".equals(p.getString("status","")))return;
            p.edit().putString("status","PENDING_USER_ACTION").putBoolean("required_user_action",true).commit();AutoUpdateInstaller.notifyApproval(c,intent.getParcelableExtra(Intent.EXTRA_INTENT),session);
            try{DefectReporter.recordLifecycle(AutoUpdateInstaller.activityState(c),Long.toString(UpdateEvidence.installed(c).getLongVersionCode()),DefectReporter.Lifecycle.UPDATE_APPROVAL_REQUIRED);BackgroundReceiptWorker.schedule(c,true);}catch(Exception ignored){}
        }else if(status==PackageInstaller.STATUS_SUCCESS){
            // The callback can precede package metadata visibility. Persist the correlated
            // success first; promote only after the actual matching signed package is observed.
            if(!AutoUpdateInstaller.recordSessionSuccess(p,code,session))return;
            try{AutoUpdateInstaller.confirmInstalled(p,UpdateEvidence.installed(c).getLongVersionCode(),UpdateEvidence.exactUpgrade(c,UpdateEvidence.installed(c))&&UpdateEvidence.identityPreserved(c,UpdateEvidence.installed(c)));}catch(Exception ignored){}
            BackgroundReceiptWorker.schedule(c,true);BackgroundAcceptanceWorker.schedule(c,true);BackgroundUpdateWorker.schedule(c,true);
        }else AutoUpdateInstaller.failed(c,code);
    }
}
