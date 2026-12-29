package ie.dory.pocket;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.graphics.Color;
import android.graphics.Typeface;
import android.speech.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private static final String MODEL = "Nemotron-Labs-Dory2.0-4B-Q4_K_M.gguf";
    private static final String URL_MODEL = "https://huggingface.co/netprojects/Nemotron-Labs-Dory2.0-4B-GGUF/resolve/5f4c3ff3cbfacf3e965e1728b6901357b083245f/" + MODEL;
    private static final String SHA256 = "8213078d65d599a17607644bca1a70f336d62f21f4a09152c0ccb309f787229c";
    private static final long MODEL_SIZE = 2776273856L;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<JSONObject> history = new ArrayList<>();
    private final String key = UUID.randomUUID().toString();
    private volatile Process engine;
    private volatile HttpURLConnection active;
    private volatile boolean closed, ready, busy;
    private int port;
    private TextView status;
    private LinearLayout messages;
    private ScrollView scroll;
    private EditText input;
    private Button start, send, mic, reset;
    private SpeechRecognizer speech;
    private int dp(int x) { return Math.round(x * getResources().getDisplayMetrics().density); }
    private TextView text(String value, int size, int color) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t;
    }
    private Button button(String name) { Button b = new Button(this); b.setText(name); b.setAllCaps(false); return b; }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(0xff101619);
        root.setPadding(dp(16),dp(12),dp(16),dp(12));
        root.setOnApplyWindowInsetsListener((v,i)-> {
            android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            v.setPadding(dp(16)+a.left,dp(12)+a.top,dp(16)+a.right,dp(12)+a.bottom); return i;
        });
        TextView title = text("Nemo's Baby", 26, 0xffe6f4f2); title.setTypeface(null, Typeface.BOLD);
        root.addView(title);
        status = text("Dory 2.0 · local on-device AI", 14, 0xff96c2ba); root.addView(status);
        LinearLayout toolbar = new LinearLayout(this);
        start = button("Download & start"); reset = button("New chat");
        toolbar.addView(start, new LinearLayout.LayoutParams(0,-2,1)); toolbar.addView(reset);
        root.addView(toolbar);
        scroll = new ScrollView(this); messages = new LinearLayout(this); messages.setOrientation(1);
        scroll.addView(messages); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.BOTTOM);
        input = new EditText(this); input.setHint("Ask Dory anything"); input.setTextColor(Color.WHITE);
        input.setHintTextColor(0xff9caab0); input.setMaxLines(5); input.setTextSize(17);
        row.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        mic = button("Mic"); send = button("Send");
        row.addView(mic); row.addView(send); root.addView(row);
        setContentView(root);
        start.setOnClickListener(v -> boot());
        reset.setOnClickListener(v -> { if (!busy) { history.clear(); messages.removeAllViews(); } });
        send.setOnClickListener(v -> ask());
        mic.setOnClickListener(v -> dictate());
        send.setEnabled(false); reset.setEnabled(false);
        if(new File(getFilesDir(), MODEL).isFile()) boot();
    }
    private void state(String value) { runOnUiThread(() -> { if (!closed) status.setText(value); }); }
    private void controls() {
        runOnUiThread(() -> { if (!closed) {
            start.setEnabled(!busy && !ready); send.setEnabled(ready && !busy);
            reset.setEnabled(ready && !busy);
        }});
    }
    private void boot() {
        if (busy || ready) return;
        busy = true; controls();
        worker.execute(()->{
            try {
                File file = model();
                state("Loading Dory · please wait");
                try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) { port=socket.getLocalPort(); }
                File bin = new File(getApplicationInfo().nativeLibraryDir,"libdory.so");
                if (!bin.canExecute()) throw new IOException("Native inference engine missing from APK");
                ProcessBuilder pb = new ProcessBuilder(bin.getAbsolutePath(),
                    "-m",file.getAbsolutePath(), "--host","127.0.0.1","--port",String.valueOf(port),
                    "--api-key",key,"--no-webui","-c","4096","-t","6","-ngl","0","-np","1",
                    "--jinja","--reasoning","on","--override-kv","dory2.num_loops=int:2");
                pb.redirectErrorStream(true); pb.redirectOutput(new File(getFilesDir(),"engine.log"));
                engine=pb.start();
                long end=SystemClock.elapsedRealtime()+180000;
                while (!closed && SystemClock.elapsedRealtime()<end) {
                    if (!engine.isAlive()) throw new IOException("Engine exited. See engine.log in app files.");
                    try {
                        HttpURLConnection c=local("/health"); c.setReadTimeout(1000);
                        try { if(c.getResponseCode()==200) { ready=true; break; } } finally { c.disconnect(); }
                    } catch(IOException ignored) {}
                    Thread.sleep(800);
                }
                if (!ready) throw new IOException("Model startup timed out");
                state("Ready · offline · Q4 · 2 loops");
            } catch(Exception e) { stopEngine(); state("Setup failed: "+e.getMessage()); }
            finally { busy=false; controls(); }
        });
    }
    private File model() throws Exception {
        File target=new File(getFilesDir(),MODEL);
        if(target.isFile() && target.length()==MODEL_SIZE) return target;
        if(target.exists()) target.delete();
        File partial=new File(getFilesDir(),MODEL+".part");
        long offset=partial.length();
        if(offset>MODEL_SIZE) { partial.delete(); offset=0; }
        if(getFilesDir().getUsableSpace()<MODEL_SIZE-offset+256*1024*1024L) throw new IOException("Free at least 3 GB of storage");
        if(offset<MODEL_SIZE) {
            HttpURLConnection c=(HttpURLConnection)new URL(URL_MODEL).openConnection();
            c.setConnectTimeout(20000); c.setReadTimeout(45000);
            if(offset>0)c.setRequestProperty("Range","bytes="+offset+"-");
            active=c;
            try {
                int code=c.getResponseCode();
                if(code==200) offset=0;
                else if(code!=206 || !String.valueOf(c.getHeaderField("Content-Range")).startsWith("bytes "+offset+"-"))
                    throw new IOException("Download HTTP "+code);
                try(InputStream in=c.getInputStream(); OutputStream out=new FileOutputStream(partial,offset>0)) {
                    byte[] buf=new byte[262144]; int n; long done=offset, last=0;
                    while((n=in.read(buf))!=-1) {
                        if(closed) throw new InterruptedIOException("Cancelled");
                        out.write(buf,0,n); done+=n;
                        if(done>MODEL_SIZE)throw new IOException("Unexpected model size");
                        if(SystemClock.elapsedRealtime()-last>800){
                            last=SystemClock.elapsedRealtime();
                            state("Downloading model · "+(done*100/MODEL_SIZE)+"%");
                        }
                    }
                }
            } finally { c.disconnect(); active=null; }
        }
        if(partial.length()!=MODEL_SIZE)throw new IOException("Download incomplete; tap to resume");
        state("Verifying model checksum");
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(partial)) { byte[] b=new byte[262144]; int n; while((n=in.read(b))!=-1){if(closed)throw new InterruptedIOException();md.update(b,0,n);} }
        StringBuilder hash=new StringBuilder(); for(byte b:md.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
        if(!SHA256.equals(hash.toString())){partial.delete();throw new IOException("Model checksum failed; retry download");}
        if(!partial.renameTo(target))throw new IOException("Cannot save model");
        return target;
    }
    private HttpURLConnection local(String path) throws IOException {
        HttpURLConnection c=(HttpURLConnection)new URL("http://127.0.0.1:"+port+path).openConnection();
        c.setRequestProperty("Authorization","Bearer "+key); c.setConnectTimeout(5000); c.setReadTimeout(180000); return c;
    }
    private TextView bubble(String who,String value) {
        TextView t=text(who+"\n"+value,17,0xffe6f4f2);
        t.setTextIsSelectable(true); t.setPadding(dp(12),dp(12),dp(12),dp(12));
        t.setBackgroundColor(who.equals("You")?0xff253b40:0xff1a2529);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2); p.bottomMargin=dp(10);
        messages.addView(t,p); scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN)); return t;
    }
    private JSONObject message(String role,String value)throws JSONException { return new JSONObject().put("role",role).put("content",value); }
    private void ask() {
        String q=input.getText().toString().trim(); if(q.isEmpty()||!ready||busy)return;
        busy=true; controls(); input.setText(""); bubble("You",q); TextView result=bubble("Dory","");
        worker.execute(()->{
            StringBuilder answer=new StringBuilder(); HttpURLConnection c=null;
            long time=SystemClock.elapsedRealtime();
            try {
                JSONArray context=new JSONArray();
                for(int i=Math.max(0,history.size()-8);i<history.size();i++)context.put(history.get(i));
                context.put(message("user",q));
                JSONObject body=new JSONObject().put("model","dory").put("messages",context)
                    .put("stream",true).put("max_tokens",1024).put("temperature",1.0).put("top_p",0.95);
                c=local("/v1/chat/completions"); active=c; c.setRequestMethod("POST");c.setDoOutput(true);
                c.setRequestProperty("Content-Type","application/json");
                try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}
                if(c.getResponseCode()!=200)throw new IOException("Inference HTTP "+c.getResponseCode());
                state("Dory is thinking…");
                try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),java.nio.charset.StandardCharsets.UTF_8))){
                    String line;
                    while((line=r.readLine())!=null && !closed) {
                        if(!line.startsWith("data:"))continue;
                        String data=line.substring(5).trim(); if(data.equals("[DONE]"))break;
                        JSONArray choices=new JSONObject(data).optJSONArray("choices");
                        if(choices==null||choices.length()==0)continue;
                        JSONObject delta=choices.getJSONObject(0).optJSONObject("delta");
                        if(delta==null)continue;
                        String part=delta.isNull("content")?"":delta.optString("content","");
                        if(!part.isEmpty()){
                            answer.append(part); String current=answer.toString();
                            runOnUiThread(()->{if(!closed){result.setText("Dory\n"+current);scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));}});
                        }
                    }
                }
                if(answer.length()==0)throw new IOException("No answer returned; try a shorter question");
                history.add(message("user",q));history.add(message("assistant",answer.toString()));
                state(String.format(Locale.ROOT,"Ready · %.1f s · offline",(SystemClock.elapsedRealtime()-time)/1000.0));
            }catch(Exception e){state("Inference failed: "+e.getMessage());runOnUiThread(()->{if(!closed)result.setText("Dory\n"+answer+"\n[Response interrupted]");});}
            finally{if(c!=null)c.disconnect();active=null;busy=false;controls();}
        });
    }
    private void dictate() {
        if(!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){state("Offline speech recognition unavailable. Use keyboard dictation or type.");return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},10);return;
        }
        if(speech!=null)speech.destroy();
        speech=SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
        speech.setRecognitionListener(new RecognitionListener(){
            public void onReadyForSpeech(Bundle p){state("Listening…");}
            public void onBeginningOfSpeech(){} public void onRmsChanged(float v){} public void onBufferReceived(byte[] b){}
            public void onEndOfSpeech(){state("Transcribing locally…");}
            public void onError(int e){state("Offline speech error "+e+". Check that offline English speech is installed.");}
            public void onResults(Bundle b){ArrayList<String> a=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);if(a!=null&&!a.isEmpty())input.setText(a.get(0));state(ready?"Ready · press Send":"Start Dory to chat");}
            public void onPartialResults(Bundle b){} public void onEvent(int a,Bundle b){}
        });
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"en-IE");
        i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
        speech.startListening(i);
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==10&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)dictate();}
    private void stopEngine(){Process p=engine;if(p!=null)p.destroy();engine=null;ready=false;}
    @Override protected void onDestroy(){closed=true;if(speech!=null)speech.destroy();if(active!=null)active.disconnect();stopEngine();worker.shutdownNow();super.onDestroy();}
}
