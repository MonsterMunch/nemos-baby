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
import java.util.zip.GZIPInputStream;

/** Offline English recognition. The native model and captured PCM never leave the device. */
final class TinyAsr {
    interface Listener {
        void status(String value);
        void text(String value, boolean finished);
        void error(String type);
        void metrics(long firstMs, long totalMs, int chars);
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
    private File unpack(File dir,String name) throws IOException {
        File dest=new File(dir,name);
        if(dest.isFile() && dest.length()>0)return dest;
        File tmp=File.createTempFile("tinyasr-", ".tmp", dir);
        try(InputStream in=new GZIPInputStream(context.getAssets().open("tinyasr/"+name+".pack"));
            FileOutputStream out=new FileOutputStream(tmp)){
            byte[] b=new byte[32768];int n;long total=0;
            while((n=in.read(b))!=-1){if(cancelled)throw new InterruptedIOException();total+=n;if(total>128L*1024*1024)throw new IOException("Asset exceeds size limit");out.write(b,0,n);}
            out.getFD().sync();
        }catch(IOException e){tmp.delete();throw e;}
        if(!tmp.renameTo(dest)){tmp.delete();throw new IOException("Cannot cache voice pack");}
        return dest;
    }
    private static String words(JSONArray words) throws Exception {
        StringBuilder s=new StringBuilder();if(words!=null)for(int i=0;i<words.length();i++){
            JSONObject w=words.getJSONObject(i);String t=w.optString("text","");
            if(t.isEmpty())continue;if(s.length()>0&&!w.optBoolean("join",false))s.append(' ');s.append(t);
        }return s.toString();
    }
    private static String join(String a,String b){return a.isEmpty()?b:b.isEmpty()?a:a+" "+b;}
    static final class Transcript {
        String committed="",partial="";
        String apply(byte[] raw) throws Exception {
            if(raw==null)throw new IOException("Native response missing");
            JSONArray events=new JSONArray(new String(raw,StandardCharsets.UTF_8));
            for(int i=0;i<events.length();i++){
                JSONObject e=events.getJSONObject(i);String type=e.optString("type");
                if("commit".equals(type)){committed=join(committed,words(e.optJSONArray("words")));partial="";}
                else if("replace".equals(type)){committed=words(e.optJSONArray("words"));partial="";}
                else if("partial".equals(type))partial=join(words(e.optJSONArray("open")),words(e.optJSONArray("tail")));
            }return join(committed,partial);
        }
    }
    @SuppressLint("MissingPermission")
    private void run(){
        long started=SystemClock.elapsedRealtime(),first=-1,h=0,recordingStart=0;
        AudioRecord recorder=null;Transcript transcript=new Transcript();String last="";
        try {
            if(!AVAILABLE)throw new IllegalStateException("Engine missing");
            listener.status("Preparing TinyASR offline voice…");
            File dir=new File(context.getNoBackupFilesDir(),"tinyasr-444b8ff");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create voice cache");
            File asr=unpack(dir,"en-es-it-pt.tzf"),vad=unpack(dir,"silero_vad.onnx");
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
                String value=transcript.apply(push(h,pcm,n));
                if(!value.equals(last)){last=value;if(first<0&&!value.isEmpty())first=SystemClock.elapsedRealtime()-recordingStart;if(!cancelled)listener.text(value,false);}
            }
            recorder.stop();recorder.release();recorder=null;
            if(!cancelled){listener.status("Finalizing locally…");transcript.apply(finish(h));last=transcript.committed;listener.metrics(first,SystemClock.elapsedRealtime()-started,last.length());listener.text(last,true);}
        }catch(Exception|LinkageError e){if(!cancelled)listener.error(e.getClass().getSimpleName());}
        finally{
            if(recorder!=null){try{recorder.stop();}catch(Exception ignored){}recorder.release();}
            if(h!=0)release(h);
            if(stopping&&!cancelled&&recordingStart==0)listener.text("",true);
        }
    }
}
