package ie.dory.pocket;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class TinyAsrPacksTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private static String hash(byte[] bytes)throws Exception{
        StringBuilder s=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(bytes))s.append(String.format("%02x",b&255));return s.toString();
    }
    private static byte[] gzip(byte[] bytes)throws IOException{
        ByteArrayOutputStream data=new ByteArrayOutputStream();try(GZIPOutputStream gz=new GZIPOutputStream(data)){gz.write(bytes);}return data.toByteArray();
    }
    private static final byte[] RAW="synthetic voice model".getBytes(StandardCharsets.UTF_8);
    private TinyAsrPacks.Pack pack(byte[] packed)throws Exception{return new TinyAsrPacks.Pack("test.tzf",packed.length,RAW.length,hash(packed),hash(RAW));}
    @Test public void existingUnpackedWeightsAreReusedWithoutNetwork()throws Exception{
        File dir=temp.newFolder();byte[] gz=gzip(RAW);TinyAsrPacks.Pack p=pack(gz);
        Files.write(new File(dir,p.name).toPath(),RAW);
        File f=TinyAsrPacks.install(dir,p,x->{throw new AssertionError("Unexpected network download");},s->{});
        assertArrayEquals(RAW,Files.readAllBytes(f.toPath()));
    }
    @Test public void freshInstallDownloadsOnceAndVerifiesBothHashes()throws Exception{
        File dir=temp.newFolder();byte[] gz=gzip(RAW);TinyAsrPacks.Pack p=pack(gz);
        AtomicInteger downloads=new AtomicInteger();
        TinyAsrPacks.Source source=x->{downloads.incrementAndGet();return new ByteArrayInputStream(gz);};
        File installed=TinyAsrPacks.install(dir,p,source,s->{});
        TinyAsrPacks.install(dir,p,source,s->{});
        assertEquals(1,downloads.get());assertArrayEquals(RAW,Files.readAllBytes(installed.toPath()));
        assertEquals(1,dir.list().length);
    }
    @Test public void corruptDownloadCannotReplaceExistingFileAndIsRetried()throws Exception{
        File dir=temp.newFolder();byte[] gz=gzip(RAW);TinyAsrPacks.Pack p=pack(gz);
        byte[] badRaw=RAW.clone();badRaw[0]^=1;File dest=new File(dir,p.name);Files.write(dest.toPath(),badRaw);
        byte[] corrupt=gz.clone();corrupt[3]^=1;
        try{TinyAsrPacks.install(dir,p,x->new ByteArrayInputStream(corrupt),s->{});fail("Corrupt pack accepted");}catch(IOException expected){}
        assertArrayEquals(badRaw,Files.readAllBytes(dest.toPath()));assertEquals(1,dir.list().length);
        TinyAsrPacks.install(dir,p,x->new ByteArrayInputStream(gz),s->{});
        assertArrayEquals(RAW,Files.readAllBytes(dest.toPath()));
    }
    @Test public void truncatedAndWrongRawHashNeverInstall()throws Exception{
        File dir=temp.newFolder();byte[] gz=gzip(RAW);TinyAsrPacks.Pack p=pack(gz);
        try{TinyAsrPacks.install(dir,p,x->new ByteArrayInputStream(new byte[4]),s->{});fail("Truncated pack accepted");}catch(IOException expected){}
        assertFalse(new File(dir,p.name).exists());assertEquals(0,dir.list().length);
        TinyAsrPacks.Pack wrong=new TinyAsrPacks.Pack(p.name,p.packedBytes,p.rawBytes,p.packedHash,"bad");
        try{TinyAsrPacks.install(dir,wrong,x->new ByteArrayInputStream(gz),s->{});fail("Wrong raw hash accepted");}catch(IOException expected){}
        assertFalse(new File(dir,p.name).exists());assertEquals(0,dir.list().length);
    }
}
