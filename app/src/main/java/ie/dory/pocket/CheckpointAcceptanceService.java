package ie.dory.pocket;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import org.json.JSONArray;

/** Non-exported secondary process. Writes only a synthetic checkpoint, then terminates itself.
 * Never opens the live vault, captures audio, or kills the main app process. */
public final class CheckpointAcceptanceService extends Service {
    static final String FIXTURE="Synthetic interrupted Quivarn recording checkpoint.";
    static final int RUN=IBinder.FIRST_CALL_TRANSACTION;
    static SharedPreferences source(Context c,String id){return c.getSharedPreferences("orak-process-source-"+id,MODE_PRIVATE);}
    static SharedPreferences curation(Context c,String id){return c.getSharedPreferences("orak-process-curation-"+id,MODE_PRIVATE);}
    @Override public IBinder onBind(Intent intent){
        final String id=intent.getStringExtra("probe");
        try{if(!java.util.UUID.fromString(id).toString().equals(id))return null;}catch(Exception e){return null;}
        return new Binder(){
            private boolean started;
            @Override protected synchronized boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws android.os.RemoteException{
                if(code!=RUN)return super.onTransact(code,data,reply,flags);
                if(started)return true;started=true;
                new Thread(()->{
                    try{ChatVault vault=ChatVault.processAcceptance(CheckpointAcceptanceService.this,id);vault.initialize();
                        MeetingCheckpoint.save(vault,source(CheckpointAcceptanceService.this,id),curation(CheckpointAcceptanceService.this,id),id,"Synthetic interrupted recording",System.currentTimeMillis(),FIXTURE,false,new JSONArray());
                    }catch(Exception ignored){}finally{Process.killProcess(Process.myPid());}
                },"orak-qa-checkpoint-process").start();
                return true;
            }
        };
    }
}
