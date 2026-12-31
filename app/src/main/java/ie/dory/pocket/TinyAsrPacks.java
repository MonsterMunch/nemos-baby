package ie.dory.pocket;

import java.io.*;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.HttpsURLConnection;

/** Version-pinned, independently downloaded speech weights. No microphone data is sent. */
final class TinyAsrPacks {
    // Keep this directory unchanged for upgrades from the bundled TinyASR APK.
    static final String DIRECTORY="tinyasr-444b8ff";
    static final String BASE="https://huggingface.co/TelegramMessenger/TinyASR/resolve/444b8ff30da9237f4b0e9532bf483d158dde40cb/models/";
    static final Pack ASR=new Pack("en-es-it-pt.tzf",32201841L,36923569L,
        "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20",
        "93d31b5893148bc52012611ad0075fd84d1b51eee5b32bac8fca39fa1c8afdf3");
    static final Pack VAD=new Pack("silero_vad.onnx",1936861L,2204103L,
        "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
        "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31");
    private static final Object LOCK=new Object(), SCHEDULE=new Object();
    private static volatile boolean verified,preparing;
    private static volatile String status="Voice pack needs initial download";
    private static long retryAt;
    static String status(){return status;}
    static boolean preparing(){return preparing;}
    static boolean hasLocalFiles(File root){File dir=new File(root,DIRECTORY);return correctSize(new File(dir,ASR.name),ASR.rawBytes)&&correctSize(new File(dir,VAD.name),VAD.rawBytes);}
    static boolean ready(File root){return verified&&hasLocalFiles(root);}
    static void prefetch(File root,boolean online,boolean manual){
        if(!online&&!hasLocalFiles(root))return;
        synchronized(SCHEDULE){
            long now=TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
            if(ready(root)||preparing||(!manual&&retryAt!=0&&now<retryAt))return;
            preparing=true;status="Checking offline voice pack…";
            new Thread(()->{
                try{ensure(root,online);status="TinyASR ready offline";}
                catch(Exception e){status=online?"Voice pack setup failed · "+e.getClass().getSimpleName()+" · retry":"Voice pack needs internet to repair";}
                finally{synchronized(SCHEDULE){retryAt=TimeUnit.NANOSECONDS.toMillis(System.nanoTime())+60000L;preparing=false;}}
            },"nemo-voice-pack").start();
        }
    }
    static void ensure(File root,boolean online)throws IOException{
        synchronized(LOCK){
            if(ready(root))return;
            verified=false;File dir=new File(root,DIRECTORY);
            if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create voice cache");
            // Interrupted downloads from a terminated app are never considered installed.
            File[] stale=dir.listFiles((d,n)->n.startsWith("voice-pack-")&&n.endsWith(".tmp"));
            if(stale!=null)for(File f:stale)f.delete();
            Source source=p->{if(!online)throw new IOException("Voice pack needs internet");return openHttps(BASE+p.name+".gz");};
            install(dir,ASR,source,s->status=s);
            install(dir,VAD,source,s->status=s);
            verified=true;status="TinyASR ready offline";
        }
    }
    static final class Pack {
        final String name,packedHash,rawHash;final long packedBytes,rawBytes;
        Pack(String name,long packedBytes,long rawBytes,String packedHash,String rawHash){
            this.name=name;this.packedBytes=packedBytes;this.rawBytes=rawBytes;this.packedHash=packedHash;this.rawHash=rawHash;
        }
    }
    interface Source {InputStream open(Pack pack)throws IOException;}
    private static boolean correctSize(File f,long bytes){return f.isFile()&&f.length()==bytes;}
    private static MessageDigest sha256(){try{return MessageDigest.getInstance("SHA-256");}catch(Exception e){throw new AssertionError(e);}}
    private static String hex(byte[] data){StringBuilder s=new StringBuilder();for(byte b:data){int n=b&255;s.append(Character.forDigit(n>>>4,16)).append(Character.forDigit(n&15,16));}return s.toString();}
    private static boolean matches(File file,long length,String hash)throws IOException{
        if(!correctSize(file,length))return false;
        MessageDigest sha=sha256();try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)sha.update(b,0,n);}
        return hash.equals(hex(sha.digest()));
    }
    private static void copyVerified(InputStream in,File output,long expected,String hash,Consumer<Long> progress)throws IOException{
        MessageDigest sha=sha256();long total=0;long last=0;
        try(FileOutputStream out=new FileOutputStream(output)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){
            total+=n;if(total>expected)throw new IOException("Voice pack exceeds expected size");
            out.write(b,0,n);sha.update(b,0,n);
            if(total-last>=262144||total==expected){progress.accept(total);last=total;}
        }if(total!=expected||!hash.equals(hex(sha.digest())))throw new IOException("Voice pack integrity check failed");out.getFD().sync();}
    }
    static File install(File dir,Pack pack,Source source,Consumer<String> progress)throws IOException{
        File dest=new File(dir,pack.name);
        // Includes the exact raw weights already unpacked by older releases.
        if(matches(dest,pack.rawBytes,pack.rawHash))return dest;
        if(dir.getUsableSpace()<pack.packedBytes+pack.rawBytes+8*1024*1024L)throw new IOException("Not enough storage for voice pack");
        File packed=File.createTempFile("voice-pack-", ".tmp",dir),raw=null;
        try{
            raw=File.createTempFile("voice-pack-", ".tmp",dir);
            progress.accept("Downloading "+pack.name+" · 0%");
            try(InputStream in=source.open(pack)){copyVerified(in,packed,pack.packedBytes,pack.packedHash,
                n->progress.accept("Downloading TinyASR "+(100*n/pack.packedBytes)+"%"));}
            progress.accept("Verifying TinyASR offline weights…");
            try(InputStream in=new GZIPInputStream(new FileInputStream(packed))){copyVerified(in,raw,pack.rawBytes,pack.rawHash,n->{});}
            Files.move(raw.toPath(),dest.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            return dest;
        }finally{packed.delete();if(raw!=null)raw.delete();}
    }
    private static InputStream openHttps(String location)throws IOException{
        URL url=new URL(location);
        for(int i=0;i<8;i++){
            if(!"https".equals(url.getProtocol()))throw new IOException("Unencrypted model redirect");
            HttpsURLConnection c=(HttpsURLConnection)url.openConnection();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestProperty("Accept-Encoding","identity");
            try{
                int code=c.getResponseCode();
                if(code>=300&&code<400){String next=c.getHeaderField("Location");if(next==null)throw new IOException("Voice pack redirect missing");url=new URL(url,next);c.disconnect();continue;}
                if(code!=200)throw new IOException("Voice pack HTTP "+code);
                return new FilterInputStream(c.getInputStream()){@Override public void close()throws IOException{try{super.close();}finally{c.disconnect();}}};
            }catch(IOException|RuntimeException e){c.disconnect();throw e;}
        }
        throw new IOException("Too many voice pack redirects");
    }
}
