package ie.dory.pocket;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Offline English recognition. The native model and captured PCM never leave the device. */
final class TinyAsr {
    interface Listener {
        void status(String value);
        void text(String value, boolean finished);
        void error(String type);
        void metrics(long firstMs, long totalMs, int chars);
        default boolean meetingSegments(){return false;}
        default void segments(JSONArray segments){}
    }
    private static final boolean AVAILABLE;
    static { boolean ok; try { System.loadLibrary("nemo_asr"); ok=true; } catch (LinkageError e) { ok=false; } AVAILABLE=ok; }
    static boolean available(){return AVAILABLE;}
    private static native long open(String asr,String vad);
    private static native byte[] push(long h,short[] pcm,int n);
    private static native byte[] finish(long h);
    private static native void release(long h);
    private final Context context;
    private final Listener listener;private final long durationMs;
    private volatile boolean stopping,cancelled;
    TinyAsr(Context context,Listener listener){this(context,listener,300000L);}
    TinyAsr(Context context,Listener listener,long durationMs){this.context=context.getApplicationContext();this.listener=listener;this.durationMs=durationMs;}
    void stop(){stopping=true;}
    void cancel(){cancelled=true;stopping=true;}
    void start(){new Thread(this::run,"nemo-tinyasr").start();}
    static boolean packsReady(Context context){return AVAILABLE&&TinyAsrPacks.ready(context.getNoBackupFilesDir());}
    static void preparePacks(Context context,boolean online,boolean manual){if(AVAILABLE)TinyAsrPacks.prefetch(context.getNoBackupFilesDir(),online,manual);}
    static String packStatus(){return AVAILABLE?TinyAsrPacks.status():"TinyASR native engine unavailable";}
    private static String words(JSONArray words) throws Exception {
        StringBuilder s=new StringBuilder();if(words!=null)for(int i=0;i<words.length();i++){
            JSONObject w=words.getJSONObject(i);String t=w.optString("text","");
            if(t.isEmpty())continue;if(s.length()>0&&!w.optBoolean("join",false))s.append(' ');s.append(t);
        }return s.toString();
    }
    private static String join(String a,String b){return a.isEmpty()?b:b.isEmpty()?a:a+" "+b;}
    static final class Transcript {
        String committed="",partial="";final JSONArray finalWords=new JSONArray();
        String apply(byte[] raw) throws Exception {
            if(raw==null)throw new IOException("Native response missing");JSONArray events=new JSONArray(new String(raw,StandardCharsets.UTF_8));
            for(int i=0;i<events.length();i++){JSONObject e=events.getJSONObject(i);String type=e.optString("type");JSONArray w=e.optJSONArray("words");
                if("commit".equals(type)){committed=join(committed,words(w));partial="";if(w!=null)for(int j=0;j<w.length();j++)finalWords.put(w.getJSONObject(j));}
                else if("replace".equals(type)){committed=words(w);partial="";while(finalWords.length()>0)finalWords.remove(finalWords.length()-1);if(w!=null)for(int j=0;j<w.length();j++)finalWords.put(w.getJSONObject(j));}
                else if("partial".equals(type))partial=join(words(e.optJSONArray("open")),words(e.optJSONArray("tail")));
            }return join(committed,partial);
        }
        JSONArray aligned(SpeakerClusters acoustic)throws Exception{
            JSONArray segments=new JSONArray();JSONObject current=null;StringBuilder content=new StringBuilder();JSONArray uncertain=null,details=null;int lastSpeaker=-1;long lastEnd=0;
            for(int i=0;i<finalWords.length();i++){JSONObject word=finalWords.getJSONObject(i);String value=word.optString("text");if(value.trim().isEmpty())continue;long start=Math.round(word.optDouble("start",-1)*1000),end=Math.round(word.optDouble("end",-1)*1000);int speaker=start>=0&&end>=start?acoustic.speakerAt(start,end):0;
                if(current==null||speaker!=lastSpeaker||start-lastEnd>850){if(current!=null){current.put("text",content.toString()).put("endMs",lastEnd);segments.put(current);}current=new JSONObject().put("speaker",speaker).put("startMs",Math.max(0,start)).put("estimated",true);content=new StringBuilder();uncertain=new JSONArray();details=new JSONArray();current.put("uncertain",uncertain).put("words",details);lastSpeaker=speaker;}
                if(content.length()>0&&!word.optBoolean("join"))content.append(' ');content.append(value);lastEnd=Math.max(0,end);
                double lp=word.optDouble("decoder_logp",Double.NaN);JSONObject detail=new JSONObject().put("text",value).put("startMs",Math.max(0,start)).put("endMs",lastEnd);if(Double.isFinite(lp)&&lp<=0){detail.put("decoderLogp",lp);if(lp<Math.log(.65)){detail.put("uncertain",true);uncertain.put(value);}}else detail.put("confidenceUnavailable",true);details.put(detail);
            }
            if(current!=null){current.put("text",content.toString()).put("endMs",lastEnd);segments.put(current);}return segments;
        }
    }
    static JSONObject transcribePcm(Context context,short[] pcm)throws Exception{
        File dir=new File(context.getNoBackupFilesDir(),TinyAsrPacks.DIRECTORY);TinyAsrPacks.ensure(context.getNoBackupFilesDir(),false);long h=open(new File(dir,TinyAsrPacks.ASR.name).getAbsolutePath(),new File(dir,TinyAsrPacks.VAD.name).getAbsolutePath());if(h==0)throw new IOException("ASR unavailable");
        try{Transcript transcript=new Transcript();SpeakerClusters acoustic=new SpeakerClusters();for(int at=0;at<pcm.length;at+=1600){short[] block=java.util.Arrays.copyOfRange(pcm,at,Math.min(at+1600,pcm.length));acoustic.add(block,block.length);transcript.apply(push(h,block,block.length));}acoustic.finish();transcript.apply(finish(h));return new JSONObject().put("transcript",transcript.committed).put("speakerSegments",transcript.aligned(acoustic));}finally{release(h);}
    }
    @SuppressLint("MissingPermission")
    private void run(){
        long started=SystemClock.elapsedRealtime(),first=-1,h=0,recordingStart=0;
        AudioRecord recorder=null;Transcript transcript=new Transcript();String last="";SpeakerClusters acoustic=listener.meetingSegments()?new SpeakerClusters():null;
        try {
            if(!AVAILABLE)throw new IllegalStateException("Engine missing");
            listener.status("Preparing TinyASR offline voice…");
            // Recording is deliberately offline-only. Startup preparation must have
            // verified the assets before recording begins.
            TinyAsrPacks.ensure(context.getNoBackupFilesDir(),false);
            File dir=new File(context.getNoBackupFilesDir(),TinyAsrPacks.DIRECTORY);
            File asr=new File(dir,TinyAsrPacks.ASR.name),vad=new File(dir,TinyAsrPacks.VAD.name);
            if(stopping)return;
            h=open(asr.getAbsolutePath(),vad.getAbsolutePath());
            if(h==0)throw new IllegalStateException("Voice engine failed");
            if(stopping)return;
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IOException("Audio format unsupported");
            recorder=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,32000));
            if(recorder.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("Microphone unavailable");
            recorder.startRecording();if(recorder.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Mic did not start");
            recordingStart=SystemClock.elapsedRealtime();listener.status("Listening · TinyASR · tap mic to finish");
            short[] pcm=new short[1600];
            while(!stopping&&SystemClock.elapsedRealtime()-recordingStart<durationMs){
                int n=recorder.read(pcm,0,pcm.length,AudioRecord.READ_BLOCKING);
                if(n<0)throw new IOException("Microphone read failed");
                if(n==0)continue;
                if(acoustic!=null)acoustic.add(pcm,n);String value=transcript.apply(push(h,pcm,n));
                if(!value.equals(last)){last=value;if(first<0&&!value.isEmpty())first=SystemClock.elapsedRealtime()-recordingStart;if(!cancelled)listener.text(value,false);}
            }
            recorder.stop();recorder.release();recorder=null;
            if(!cancelled){listener.status("Finalizing locally…");transcript.apply(finish(h));if(acoustic!=null){acoustic.finish();listener.segments(transcript.aligned(acoustic));}last=transcript.committed;listener.metrics(first,SystemClock.elapsedRealtime()-started,last.length());listener.text(last,true);}
        }catch(Exception|LinkageError e){if(!cancelled)listener.error(e.getClass().getSimpleName());}
        finally{
            if(recorder!=null){try{recorder.stop();}catch(Exception ignored){}recorder.release();}
            if(h!=0)release(h);
            if(stopping&&!cancelled&&recordingStart==0)listener.text("",true);
        }
    }
}
