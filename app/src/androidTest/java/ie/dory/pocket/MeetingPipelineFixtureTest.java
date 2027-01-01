package ie.dory.pocket;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import org.junit.runner.RunWith;
import org.json.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import static org.junit.Assert.*;

/** Actual two-voice generated speech, native recognition, timing, vault and local index. */
@RunWith(AndroidJUnit4.class)
public final class MeetingPipelineFixtureTest {
    private static byte[] read(InputStream input)throws Exception{try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();}}
    private static String[] tokens(String s){return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}']+"," ").trim().split("\\s+");}
    private static double wer(String ref,String hyp){String[] a=tokens(ref),b=tokens(hyp);int[] row=new int[b.length+1];for(int j=0;j<row.length;j++)row[j]=j;for(int i=1;i<=a.length;i++){int[] next=new int[b.length+1];next[0]=i;for(int j=1;j<=b.length;j++)next[j]=Math.min(Math.min(row[j]+1,next[j-1]+1),row[j-1]+(a[i-1].equals(b[j-1])?0:1));row=next;}return (double)row[b.length]/a.length;}
    @Test public void twoVoiceNativePipeline()throws Exception{
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();Context test=InstrumentationRegistry.getInstrumentation().getContext();
        Assume.assumeTrue("Download TinyASR packs on the device before running this offline fixture",TinyAsr.packsReady(c));
        byte[] raw=read(new GZIPInputStream(test.getAssets().open("two-speaker.pcm.gz")));short[] pcm=new short[raw.length/2];ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
        JSONArray reference=new JSONObject(new String(read(test.getAssets().open("two-speaker.json")),java.nio.charset.StandardCharsets.UTF_8)).getJSONArray("turns");StringBuilder expected=new StringBuilder();for(int i=0;i<reference.length();i++)expected.append(reference.getJSONObject(i).getString("text")).append(' ');
        JSONObject result=TinyAsr.transcribePcm(c,pcm);String transcript=result.getString("transcript");assertFalse(transcript.trim().isEmpty());double wordError=wer(expected.toString(),transcript);assertTrue("WER="+wordError,wordError<.55);
        JSONArray segments=result.getJSONArray("speakerSegments");assertTrue(segments.length()>0);Set<Integer> speakers=new HashSet<>();Map<Integer,long[]> overlap=new HashMap<>();long assigned=0,total=0;boolean hasDecoderScore=false;
        for(int i=0;i<segments.length();i++){JSONObject segment=segments.getJSONObject(i);long start=segment.getLong("startMs"),end=segment.getLong("endMs");assertTrue(end>=start&&end<=pcm.length*1000L/16000+1000);int speaker=segment.getInt("speaker");JSONArray words=segment.getJSONArray("words");for(int j=0;j<words.length();j++)if(words.getJSONObject(j).has("decoderLogp"))hasDecoderScore=true;if(speaker>0)speakers.add(speaker);for(int j=0;j<reference.length();j++){JSONObject turn=reference.getJSONObject(j);long ol=Math.max(0,Math.min(end,turn.getLong("endMs"))-Math.max(start,turn.getLong("startMs")));total+=ol;if(speaker>0){assigned+=ol;overlap.computeIfAbsent(speaker,k->new long[2])[turn.getInt("speaker")-1]+=ol;}}}
        assertTrue("Native decoder score missing",hasDecoderScore);assertTrue("Expected at least two estimated voices",speakers.size()>=2);long best=0;for(int a:speakers)for(int b:speakers)if(a!=b)best=Math.max(best,overlap.getOrDefault(a,new long[2])[0]+overlap.getOrDefault(b,new long[2])[1]);assertTrue("Speaker alignment below 50%, assigned="+assigned+" total="+total,total>0&&best*2>=total);
        String id=UUID.randomUUID().toString();ChatVault vault=ChatVault.isolatedAcceptance(c,true);vault.load();LocalDocuments library=LocalDocuments.isolatedAcceptance(c);try{result.put("id",id).put("title","Atlas fixture").put("created",System.currentTimeMillis()).put("updated",System.currentTimeMillis()).put("complete",true);vault.save(result,false);library.importMeetingEntry(id,"transcript","Atlas fixture",transcript);assertEquals(transcript,vault.read(id).getString("transcript"));assertTrue(library.search("Atlas agenda",3).length()>0);}finally{library.deleteOrigin("meeting:"+id);vault.delete(id);}
    }
}
