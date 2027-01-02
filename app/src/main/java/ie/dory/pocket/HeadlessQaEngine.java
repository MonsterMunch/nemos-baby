package ie.dory.pocket;

import android.content.*;
import android.os.SystemClock;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import okhttp3.*;

/** Same native executable, command and local SSE completion policy as interactive inference. */
final class HeadlessQaEngine implements PhoneSelfTest.Inference, AutoCloseable {
    private final Context context;private final File model;private final int variant,threads;private final BooleanSupplier cancelled;
    private final String key=UUID.randomUUID().toString();
    private Process child;private int port;private long session,startedAt;
    HeadlessQaEngine(Context c,File model,int variant,int threads,BooleanSupplier cancelled){context=c;this.model=model;this.variant=variant;this.threads=threads;this.cancelled=cancelled;}
    static File verifiedCachedModel(Context c,SharedPreferences p,int variant){
        String name=p.getString("verified_model_"+variant,"");long length=p.getLong("verified_size_"+variant,-1);
        String hash=p.getString("verified_hash_"+variant,"");long stamp=p.getLong("verified_mtime_"+variant,-1);
        if(!name.matches("[A-Za-z0-9._-]+[.]gguf")||length<=0||!hash.matches("[a-f0-9]{64}"))return null;
        File file=new File(c.getFilesDir(),name);return file.isFile()&&file.length()==length&&file.lastModified()==stamp?file:null;
    }
    boolean alive(){return child!=null&&child.isAlive();}
    long session(){return session;} long age(){return startedAt>0?SystemClock.elapsedRealtime()-startedAt:-1;}
    void start()throws Exception{
        if(cancelled.getAsBoolean())throw new InterruptedIOException("Background acceptance yielded");
        if(alive())throw new IOException("Native engine already running");
        try(ServerSocket s=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){port=s.getLocalPort();}
        File bin=new File(context.getApplicationInfo().nativeLibraryDir,"libdory.so");
        if(!bin.canExecute())throw new IOException("Native inference engine missing");
        child=new ProcessBuilder(MainActivity.nativeCommand(bin,model,port,key,threads,variant<2)).redirectErrorStream(true).start();
        Process owned=child;Thread drain=new Thread(()->{try(InputStream in=owned.getInputStream()){byte[] b=new byte[8192];while(in.read(b)!=-1){}}catch(IOException ignored){}},"orak-headless-native-drain");drain.setDaemon(true);drain.start();
        startedAt=SystemClock.elapsedRealtime();session++;
        long deadline=startedAt+180000L;
        while(!cancelled.getAsBoolean()&&SystemClock.elapsedRealtime()<deadline){
            if(!alive())throw new IOException("Native engine exited during boot");
            HttpURLConnection c=(HttpURLConnection)new URL("http://127.0.0.1:"+port+"/health").openConnection();c.setRequestProperty("Authorization","Bearer "+key);c.setConnectTimeout(1000);c.setReadTimeout(1000);
            try{if(c.getResponseCode()==200)return;}catch(IOException ignored){}finally{c.disconnect();}
            Thread.sleep(800);
        }
        throw new InterruptedIOException(cancelled.getAsBoolean()?"Background acceptance yielded":"Native engine boot deadline");
    }
    @Override public String run(String text,String instruction,int tokens,long timeout)throws Exception{return run(text,instruction,tokens,timeout,null);}
    private String run(String text,String instruction,int tokens,long timeout,Runnable first)throws Exception{
        if(cancelled.getAsBoolean()||!alive())throw new PhoneSelfTest.InferenceUnavailable();
        JSONObject body=new JSONObject().put("model","dory").put("stream",true).put("temperature",0.25).put("max_tokens",tokens)
            .put("messages",new JSONArray().put(new JSONObject().put("role","system").put("content",instruction)).put(new JSONObject().put("role","user").put("content",text)));
        if(variant<2)body.put("reasoning_budget_tokens",0).put("chat_template_kwargs",new JSONObject().put("enable_thinking",false));
        OkHttpClient client=CurationTransport.client(Math.min(95000L,timeout),timeout);
        Call call=client.newCall(new Request.Builder().url("http://127.0.0.1:"+port+"/v1/chat/completions").header("Authorization","Bearer "+key).post(RequestBody.create(MediaType.parse("application/json; charset=utf-8"),body.toString())).build());
        java.util.Timer guard=new java.util.Timer("orak-headless-yield",true);
        guard.scheduleAtFixedRate(new java.util.TimerTask(){public void run(){if(cancelled.getAsBoolean())call.cancel();}},0,250);
        long started=SystemClock.elapsedRealtime();StringBuilder result=new StringBuilder();CurationTransport.Terminal terminal=new CurationTransport.Terminal();
        try(Response response=call.execute()){
            if(!response.isSuccessful()||response.body()==null)throw new IOException("Native response unavailable");
            try(BufferedReader reader=new BufferedReader(response.body().charStream())){
                String line;while((line=reader.readLine())!=null&&!cancelled.getAsBoolean()){
                    if(!line.startsWith("data:"))continue;String data=line.substring(5).trim();if("[DONE]".equals(data))break;
                    JSONObject event=new JSONObject(data);if(event.has("error"))throw new IOException("Native stream error");
                    JSONArray choices=event.optJSONArray("choices");if(choices==null||choices.length()==0)continue;
                    JSONObject choice=choices.getJSONObject(0),delta=choice.optJSONObject("delta");String part=delta==null||delta.isNull("content")?"":delta.optString("content","");
                    if(!part.isEmpty()){boolean empty=result.length()==0;result.append(part);if(empty&&first!=null)first.run();}
                    terminal.observe(choice);
                }
            }
            if(cancelled.getAsBoolean())throw new InterruptedIOException("Background acceptance yielded");
            terminal.requireComplete();if(result.toString().trim().isEmpty())throw new IOException("No native content");
            return result.toString().trim();
        }catch(Exception e){
            // Preserve the actual failure and retire a stalled child. A bounded later profile may restart it.
            if(!cancelled.getAsBoolean())close();
            throw new PhoneSelfTest.InferenceFailure(e.getClass().getSimpleName()+" · background native request · elapsed "+(SystemClock.elapsedRealtime()-started)+"ms",e);
        }
        finally{guard.cancel();client.connectionPool().evictAll();client.dispatcher().executorService().shutdown();}
    }
    @Override public long nativeRecovery()throws Exception{
        if(!alive()||cancelled.getAsBoolean())throw new PhoneSelfTest.InferenceUnavailable();
        long started=SystemClock.elapsedRealtime(),prior=session;Process original=child;java.util.concurrent.atomic.AtomicBoolean injected=new java.util.concurrent.atomic.AtomicBoolean();
        boolean rejected=false;try{run("List the numbers from one to two hundred, one per line.","Return only the requested sequence.",256,45000,()->{injected.set(true);original.destroyForcibly();});}catch(Exception e){rejected=true;}
        if(cancelled.getAsBoolean())throw new PhoneSelfTest.InferenceUnavailable();
        if(!injected.get()||!rejected||!original.waitFor(5,TimeUnit.SECONDS))throw new IOException("Interrupted native response not rejected");
        start();if(session<=prior||!alive()||!run("What is 6 times 7?","Reply only with the number.",16,30000).matches("42[.\\s]*"))throw new IOException("Native engine restart failed");
        return SystemClock.elapsedRealtime()-started;
    }
    @Override public void close(){if(child!=null){child.destroyForcibly();try{child.waitFor(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}child=null;}}
}
