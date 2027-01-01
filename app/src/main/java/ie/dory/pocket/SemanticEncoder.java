package ie.dory.pocket;

import android.content.Context;
import android.os.SystemClock;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Independent, optional model pack: no text ever goes to a remote endpoint. */
final class SemanticEncoder implements AutoCloseable {
    static final int DIM=384;
    static final long MODEL_BYTES=25008064L,RESERVE=256L*1024*1024;
    private static final String HASH="263215c3cadd6e16740741a7624ab4cbb6c8e777688bd5331ecfbf5681c2f8ed";
    private static final String URL="https://huggingface.co/second-state/All-MiniLM-L6-v2-Embedding-GGUF/resolve/aa38cf2db8c4ed51280bd0acc6509e8d3b1e284e/all-MiniLM-L6-v2-Q8_0.gguf";
    private static volatile String status="Semantic model not downloaded";
    private static volatile boolean downloading;
    private static long nextAttempt;
    private final String key=UUID.randomUUID().toString();
    private Process process;private int port;
    private static File model(Context c){return new File(c.getNoBackupFilesDir(),"minilm-q8-"+HASH+".gguf");}
    static boolean ready(Context c){File f=model(c);return f.isFile()&&f.length()==MODEL_BYTES&&c.getSharedPreferences("semantic-model",0).getLong("verified",0)==f.lastModified();}
    static boolean downloading(){return downloading;}
    static String status(Context c){return ready(c)?"MiniLM embedding model cached · 25 MB":status;}
    static synchronized void prefetch(Context c,boolean online){
        if(!online||ready(c)||downloading||SystemClock.elapsedRealtime()<nextAttempt)return;
        Context ctx=c.getApplicationContext();File target=model(ctx);if(target.getParentFile().getUsableSpace()<MODEL_BYTES+RESERVE){status="Insufficient storage · keyword search remains available";return;}
        downloading=true;nextAttempt=SystemClock.elapsedRealtime()+120000;
        new Thread(()->{File part=new File(target.getPath()+".part");try{
            if(target.isFile()&&target.length()==MODEL_BYTES&&verify(target)){ctx.getSharedPreferences("semantic-model",0).edit().putLong("verified",target.lastModified()).commit();return;}
            status="Downloading semantic model · 25 MB";HttpURLConnection connection=(HttpURLConnection)new URL(URL).openConnection();connection.setConnectTimeout(15000);connection.setReadTimeout(20000);connection.setInstanceFollowRedirects(true);
            try{if(connection.getResponseCode()!=200)throw new IOException("Model unavailable");try(InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(part)){byte[] buffer=new byte[65536];long bytes=0;int n;while((n=in.read(buffer))!=-1){bytes+=n;if(bytes>MODEL_BYTES)throw new IOException("Unexpected model length");if(!ctx.getSharedPreferences("semantic-model",0).getBoolean("enabled",true))throw new InterruptedIOException("Semantic download disabled");if(target.getParentFile().getUsableSpace()<RESERVE+MODEL_BYTES-bytes)throw new IOException("Storage reserve reached");out.write(buffer,0,n);}out.getFD().sync();}}finally{connection.disconnect();}
            if(part.length()!=MODEL_BYTES||!verify(part))throw new IOException("Semantic model integrity failure");if(!part.renameTo(target))throw new IOException("Cannot save semantic model");
            if(!ctx.getSharedPreferences("semantic-model",0).edit().putLong("verified",target.lastModified()).commit())throw new IOException("Cannot persist verification");status="Semantic model ready";
        }catch(Exception e){part.delete();status="Semantic model deferred · "+e.getClass().getSimpleName();}finally{downloading=false;}}, "nemo-semantic-pack").start();
    }
    static synchronized boolean remove(Context c){if(downloading)return false;File f=model(c);c.getSharedPreferences("semantic-model",0).edit().remove("verified").commit();return !f.exists()||f.delete();}
    private static boolean verify(File f)throws Exception{MessageDigest md=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(f)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)md.update(b,0,n);}StringBuilder hex=new StringBuilder();for(byte b:md.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));return HASH.equals(hex.toString());}
    SemanticEncoder(Context c)throws Exception{
        if(!ready(c))throw new IOException("Embedding model not cached");
        try{
            try(ServerSocket s=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){port=s.getLocalPort();}
            File bin=new File(c.getApplicationInfo().nativeLibraryDir,"libdory.so");
            process=new ProcessBuilder(bin.getAbsolutePath(),"-m",model(c).getAbsolutePath(),"--host","127.0.0.1","--port",String.valueOf(port),"--api-key",key,"--no-webui","--embedding","--pooling","mean","-c","512","-b","512","-ub","512","-t","2","-ngl","0","-np","1").redirectErrorStream(true).start();
            final Process p=process;new Thread(()->{try(InputStream in=p.getInputStream()){byte[] b=new byte[4096];while(in.read(b)!=-1){}}catch(Exception ignored){}},"nemo-embedding-drain").start();
            long until=SystemClock.elapsedRealtime()+20000;while(SystemClock.elapsedRealtime()<until&&process.isAlive()){HttpURLConnection connection=local("/health",1000);try{if(connection.getResponseCode()==200)return;}catch(IOException ignored){}finally{connection.disconnect();}Thread.sleep(150);}
            throw new IOException("Local embedding engine unavailable");
        }catch(Exception e){close();throw e;}
    }
    private HttpURLConnection local(String path,int timeout)throws IOException{HttpURLConnection c=(HttpURLConnection)new URL("http://127.0.0.1:"+port+path).openConnection(Proxy.NO_PROXY);c.setConnectTimeout(timeout);c.setReadTimeout(timeout);c.setRequestProperty("Authorization","Bearer "+key);return c;}
    float[] encode(String text)throws Exception{
        // MiniLM is intended for short passages. Bound input to avoid context overflow.
        if(text.length()>800)text=text.substring(0,800);
        HttpURLConnection c=local("/v1/embeddings",30000);try{c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
            JSONObject body=new JSONObject().put("input",text).put("model","minilm");try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes(StandardCharsets.UTF_8));}
            if(c.getResponseCode()!=200)throw new IOException("Embedding HTTP error");ByteArrayOutputStream data=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(data.size()+n>1000000)throw new IOException("Embedding response too large");data.write(b,0,n);}}
            JSONArray v=new JSONObject(data.toString("UTF-8")).getJSONArray("data").getJSONObject(0).getJSONArray("embedding");
            if(v.length()!=DIM)throw new IOException("Unexpected embedding dimensions");float[] vector=new float[DIM];double norm=0;for(int i=0;i<DIM;i++){double x=v.getDouble(i);if(!Double.isFinite(x))throw new IOException("Invalid vector");vector[i]=(float)x;norm+=x*x;}if(norm<=0)throw new IOException("Empty embedding");float scale=(float)(1/Math.sqrt(norm));for(int i=0;i<DIM;i++)vector[i]*=scale;return vector;
        }finally{c.disconnect();}
    }
    @Override public void close(){if(process!=null){process.destroyForcibly();process=null;}}
}
