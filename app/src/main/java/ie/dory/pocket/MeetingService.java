package ie.dory.pocket;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.*;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Explicit user-started foreground meeting transcription; encrypted snapshots, no audio file. */
public final class MeetingService extends Service {
    static volatile boolean active,finishing;
    static volatile String status="Not recording";
    static volatile String transcript="";
    private static final String CHANNEL="nemo_meeting";
    private static final int NOTICE=7302;
    private final Handler main=new Handler(Looper.getMainLooper());
    private TinyAsr asr;
    private ChatVault vault;
    private String id,title,lastSaved="";private JSONArray speakerSegments=new JSONArray();
    private long lastWrite,created;
    private boolean ending;
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null&&"stop".equals(intent.getAction())){stopRecording();return START_NOT_STICKY;}
        if(asr!=null)return START_NOT_STICKY;
        try{
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Meeting transcription",NotificationManager.IMPORTANCE_LOW));
            PendingIntent open=PendingIntent.getActivity(this,7302,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            PendingIntent stop=PendingIntent.getService(this,7303,new Intent(this,MeetingService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("ORAK · meeting transcription").setContentText("Microphone active · offline · tap Stop to finish").setContentIntent(open).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();
            if(Build.VERSION.SDK_INT>=34)startForeground(NOTICE,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);else startForeground(NOTICE,n);
            vault=new ChatVault(this,true);vault.initialize();id=UUID.randomUUID().toString();created=System.currentTimeMillis();title="Meeting";lastSaved="";lastWrite=0;speakerSegments=new JSONArray();MainActivity.appLog(getFilesDir(),"Meeting record start · id="+id);transcript="";status="Preparing TinyASR…";active=true;finishing=false;ending=false;
            asr=new TinyAsr(this,new TinyAsr.Listener(){
                public void status(String value){MeetingService.status=value;}
                public void text(String value,boolean finished){main.post(()->{if(ending)return;transcript=value;if(finished){finishMeeting("Meeting saved",true);}else if(SystemClock.elapsedRealtime()-lastWrite>=10000)checkpoint(false);});}
                public void error(String type){main.post(()->{if(!ending)finishMeeting("Microphone error · "+type+" · partial transcript kept",false);});}
                public boolean meetingSegments(){return true;}
                public void segments(JSONArray value){main.post(()->speakerSegments=value);}
                public void metrics(long first,long total,int chars){MainActivity.appLog(getFilesDir(),"Meeting ASR complete · id="+id+" · firstMs="+first+" · totalMs="+total+" · chars="+chars);}
            },7200000L);asr.start();
        }catch(Exception e){active=false;finishing=false;status="Meeting microphone unavailable · "+e.getClass().getSimpleName();stopSelf();}
        return START_NOT_STICKY;
    }
    private boolean checkpoint(boolean done){
        if(vault==null||id==null||transcript.trim().isEmpty())return false;
        if(!done&&!ending&&transcript.equals(lastSaved))return true;
        try{
            MeetingCheckpoint.save(vault,getSharedPreferences("meeting-source-index-v1",MODE_PRIVATE),
                getSharedPreferences("meeting-curation",MODE_PRIVATE),id,title,created,transcript,done,speakerSegments);
            MainActivity.appLog(getFilesDir(),"Meeting checkpoint · id="+id+" · complete="+done+" · curation queued");
            lastSaved=transcript;lastWrite=SystemClock.elapsedRealtime();return true;
        }catch(Exception e){
            status="Meeting transcript or queue could not be saved";
            MainActivity.appLog(getFilesDir(),"Meeting checkpoint failed · id="+id+" · "+e.getClass().getSimpleName());return false;
        }
    }
    private void stopRecording(){if(asr!=null&&!ending){finishing=true;status="Finalizing meeting…";MainActivity.appLog(getFilesDir(),"Meeting stop requested · id="+id);asr.stop();}else stopSelf();}
    private void finishMeeting(String message,boolean complete){ending=true;if(transcript.trim().isEmpty()){status=lastSaved.isEmpty()?"No speech detected · no meeting saved":"No final speech result · earlier checkpoint kept";}else if(checkpoint(complete)){status=message+" · AI notes queued";}else{status=lastSaved.isEmpty()?"Meeting save failed · no confirmed checkpoint":"Final save failed · earlier checkpoint kept";}asr=null;active=false;finishing=false;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onDestroy(){if(asr!=null){asr.cancel();ending=true;boolean saved=checkpoint(false);asr=null;status=saved||!lastSaved.isEmpty()?"Meeting interrupted · last confirmed checkpoint kept":"Meeting interrupted · no confirmed transcript";}active=false;finishing=false;main.removeCallbacksAndMessages(null);stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
