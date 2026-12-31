package ie.dory.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Fixture-only device regression. Never opens live chat, meeting or document vaults. */
final class PhoneSelfTest {
    interface Inference { String run(String input,String instruction,int tokens,long timeoutMs) throws Exception; }
    private interface Check { void run() throws Exception; }
    private static final class Blocked extends Exception { Blocked(String reason){super(reason);} }
    private static final class Assertion extends Exception {Assertion(String reason){super(reason);} }
    private final StringBuilder report=new StringBuilder();
    private final Consumer<String> progress;
    private final BooleanSupplier cancelled;
    private final boolean full;private String metric="";
    private void measured(String value){metric=value;}
    private PhoneSelfTest(boolean full,Consumer<String> progress,BooleanSupplier cancelled){this.full=full;this.progress=progress;this.cancelled=cancelled;}
    private void publish(String value){try{progress.accept(value);}catch(RuntimeException ignored){}}
    private static void require(boolean value,String reason)throws Assertion{if(!value)throw new Assertion(reason);}
    private static void needs(boolean value,String reason)throws Blocked{if(!value)throw new Blocked(reason);}
    private boolean check(String id,String name,Check check){
        long start=SystemClock.elapsedRealtime();
        if(cancelled.getAsBoolean()){record(id,name,"BLOCKED (cancelled)",start);return false;}
        publish(report.toString()+id+" "+name+": RUNNING\n");
        try{metric="";check.run();if(cancelled.getAsBoolean()){record(id,name,"BLOCKED (cancelled)",start);return false;}record(id,name,metric.isEmpty()?"PASS":"PASS ("+metric+")",start);return true;}
        catch(Blocked e){record(id,name,"BLOCKED ("+e.getMessage()+")",start);}
        catch(Assertion e){record(id,name,"FAIL ("+e.getMessage()+")",start);}
        catch(Exception e){record(id,name,cancelled.getAsBoolean()?"BLOCKED (cancelled)":"FAIL ("+e.getClass().getSimpleName()+")",start);}
        return false;
    }
    private void record(String id,String name,String result,long start){report.append(id).append(" ").append(name).append(": ").append(result).append(" · ").append(SystemClock.elapsedRealtime()-start).append("ms\n");publish(report.toString());}
    private void blocked(String id,String name,String reason){record(id,name,"BLOCKED ("+reason+")",SystemClock.elapsedRealtime());}
    static String run(Context context,Inference inference,boolean full,Consumer<String> progress,BooleanSupplier cancelled){
        PhoneSelfTest test=new PhoneSelfTest(full,progress,cancelled);test.exercise(context,inference);test.publish(test.report.toString());return test.report.toString();
    }
    private static JSONObject meeting(String id,String name,String transcript)throws Exception{return new JSONObject().put("id",id).put("title",name).put("transcript",transcript).put("complete",true).put("demo",true);}
    private static boolean noHits(LocalDocuments lib,String q)throws Exception{
        try{return lib.searchHybrid(q,10).length()==0;}catch(IOException e){if("No relevant text in your local library; try different search terms".equals(e.getMessage()))return true;throw e;}
    }
    private static JSONObject node(LocalDocuments lib,long row)throws Exception{return lib.graphNeighborhood(row).optJSONObject(0);}
    private static String canonical(LocalDocuments lib,long row)throws Exception{JSONObject n=node(lib,row);return n==null?"":n.optString("canonicalId");}
    private static long[] pair(LocalDocuments lib)throws Exception{
        JSONArray nodes=lib.graphNodes("",-1,0,true);JSONObject first=null;
        for(int i=0;i<nodes.length();i++){JSONObject n=nodes.getJSONObject(i);if(!"Maeve".equalsIgnoreCase(n.optString("label")))continue;if(first==null)first=n;else if(!first.optString("id").equals(n.optString("id")))return new long[]{Math.min(first.getLong("row"),n.getLong("row")),Math.max(first.getLong("row"),n.getLong("row"))};}
        throw new Assertion("expected two source-specific Maeve mentions");
    }
    private static void sourceHits(LocalDocuments lib,JSONArray hits)throws Exception{
        require(hits.length()>0,"no evidence returned");
        for(int i=0;i<hits.length();i++){JSONObject hit=hits.getJSONObject(i),doc=lib.detail(hit.getString("id"));require(doc!=null,"missing source document");JSONObject part=doc.getJSONArray("chunks").getJSONObject(hit.getInt("part"));require(part.getString("text").equals(hit.getString("excerpt")),"excerpt not verbatim source");}
    }
    private void policies(Context context){
        check("POL-001","Context budget",()->{int prompt=3000,output=InferencePolicy.outputBudget(2048,prompt);require(output>0&&prompt+output+InferencePolicy.TEMPLATE_RESERVE<=InferencePolicy.CONTEXT,"context exceeds limit");require(InferencePolicy.outputBudget(512,4096)==0,"oversize prompt accepted");});
        check("POL-002","First output and idle timeout boundaries",()->{require(InferencePolicy.timeout(89999,89999,false)==null,"early first timeout");require(InferencePolicy.timeout(90000,90000,false)!=null,"missing first timeout");require(InferencePolicy.timeout(100000,44999,true)==null,"early idle timeout");require(InferencePolicy.timeout(100000,45000,true)!=null,"missing idle timeout");require(InferencePolicy.timeout(600000,1,true)!=null,"missing total timeout");});
        check("POL-003","Resumable download range validation",()->{require(InferencePolicy.validRange("bytes 50-99/100",50,100,50),"valid range rejected");require(!InferencePolicy.validRange("bytes 0-99/100",50,100,100)&&!InferencePolicy.validRange("bytes 50-98/100",50,100,49),"unsafe range accepted");});
        check("POL-004","Model storage reserve and ranking",()->{List<ModelStoragePolicy.Candidate> ordered=ModelStoragePolicy.ranked(Arrays.asList(new ModelStoragePolicy.Candidate(2,100,4,0),new ModelStoragePolicy.Candidate(1,200,0,1)));require(ordered.get(0).index==1&&ModelStoragePolicy.recommend(ordered,150)[0],"wrong cleanup recommendation");require(ModelStoragePolicy.downloadSpace(100)==200+256L*1024*1024,"storage reserve lost");});
        check("POL-005","Meeting title sanitation",()->{require(MeetingTitle.clean("Title: **Project Lantern**\nOther").equals("Project Lantern"),"title not sanitized");require(MeetingTitle.generic("Meeting")&&MeetingTitle.fallback("").equals("Untitled meeting"),"fallback incorrect");});
        check("POL-006","Source grounding rejects hallucinated evidence",()->{String source="Maeve works with Omar.";JSONObject evidence=new JSONObject().put("entities",new JSONArray().put(new JSONObject().put("name","Maeve").put("type","person").put("quote",source)).put(new JSONObject().put("name","Fabricated").put("type","person").put("quote","Fabricated works here."))).put("relations",new JSONArray()).put("claims",new JSONArray());JSONArray valid=ModelEvidence.validate(source,evidence.toString()).getJSONArray("entities");require(valid.length()==1&&valid.getJSONObject(0).getString("name").equals("Maeve"),"unsupported entity survived");});
        check("DEV-001","Android native engine payload",()->{File lib=new File(context.getApplicationInfo().nativeLibraryDir,"libdory.so");require(lib.isFile()&&lib.length()>0,"native inference payload missing");});
        check("DEV-002","TinyASR native library loading",()->require(TinyAsr.available(),"native speech library unavailable"));
    }
    private void exercise(Context context,Inference inference){
        policies(context);
        if(full){backup();vectorCrypto(context);}
        else blocked("BAK-001","Encrypted backup and adverse cases","full regression only");
        LocalDocuments lib=null;ChatVault chat=null,meetings=null;SharedPreferences queue=context.getSharedPreferences("orak-qa-meeting-source",Context.MODE_PRIVATE);
        try {
            lib=LocalDocuments.isolatedAcceptance(context);chat=ChatVault.isolatedAcceptance(context,false);meetings=ChatVault.isolatedAcceptance(context,true);
            final LocalDocuments vault=lib;final ChatVault cv=chat,mv=meetings;
            boolean reset=check("ISO-001","Reset isolated fixture stores",()->{vault.clear();require(cv.deleteAll()&&mv.deleteAll()&&queue.edit().clear().commit(),"fixture reset failed");require(vault.count()==0&&cv.load().length()==0&&mv.load().length()==0,"fixture store not empty");});
            final String c=UUID.randomUUID().toString();final String launch=UUID.randomUUID().toString(),supplier=UUID.randomUUID().toString(),pilot=UUID.randomUUID().toString();
            final JSONObject launchNote=meeting(launch,"DEMO Project Lantern launch",DemoMeeting.TRANSCRIPT);
            boolean chatSaved=check("CHAT-001","Encrypted conversation save and reopen",()->{needs(reset,"fixture reset failed");JSONObject original=new JSONObject().put("id",c).put("title","QA conversation").put("messages",new JSONArray().put(new JSONObject().put("role","user").put("content","Fixture private marker").put("complete",true)));cv.save(original,true);ChatVault reopen=ChatVault.isolatedAcceptance(context,false);require(reopen.read(c).toString().equals(original.toString())&&reopen.active().equals(c),"conversation did not reopen exactly");});
            check("CHAT-002","Delete conversation and prevent resurrection",()->{needs(chatSaved,"conversation save failed");require(cv.delete(c)&&cv.read(c)==null&&cv.active().isEmpty(),"conversation deletion did not clear state");require(ChatVault.isolatedAcceptance(context,false).load().length()==0,"deleted conversation reopened");});
            boolean sources=check("MTG-001","Saved meeting to production source queue",()->{needs(reset,"fixture reset failed");mv.save(launchNote,false);MeetingSourceIndex.enqueue(queue,launch);require(MeetingSourceIndex.pending(queue),"queue missing saved meeting");require(MeetingSourceIndex.reconcile(queue,mv,vault,false)==1,"wrong first import count");require(vault.meetingSourceStatus(launch,DemoMeeting.TRANSCRIPT)==1,"raw transcript not searchable");require(!MeetingSourceIndex.pending(queue),"source receipt not committed");});
            check("MTG-002","Restart with no new meeting work",()->{needs(sources,"source import failed");LocalDocuments reopened=LocalDocuments.isolatedAcceptance(context);ChatVault reopenedMeetings=ChatVault.isolatedAcceptance(context,true);require(!MeetingSourceIndex.pending(queue)&&MeetingSourceIndex.reconcile(queue,reopenedMeetings,reopened,false)==0&&reopened.count()==1,"restart regenerated completed work");});
            boolean allSources=check("MTG-003","New meetings and duplicate reconciliation",()->{needs(sources,"first source import failed");mv.save(meeting(supplier,"DEMO Project Lantern supplier review",DemoMeeting.SUPPLIER_REVIEW),false);mv.save(meeting(pilot,"DEMO Project Lantern pilot review",DemoMeeting.PILOT_REVIEW),false);MeetingSourceIndex.enqueue(queue,supplier);MeetingSourceIndex.enqueue(queue,pilot);require(MeetingSourceIndex.reconcile(queue,mv,vault,false)==2&&vault.count()==3,"new meeting sources missing");require(MeetingSourceIndex.reconcile(queue,mv,vault,true)==0&&vault.count()==3,"duplicate sources created");});
            check("MTG-004","AI notes are not required for retrieval",()->{needs(allSources,"meeting fixtures unavailable");JSONArray hits=vault.search("Project Lantern Ember Beans",10);sourceHits(vault,hits);require(vault.count()==3,"unexpected generated notes");});
            check("RAG-001","BM25 exact source provenance",()->{needs(allSources,"meeting fixtures unavailable");JSONArray hits=vault.search("Harbour Hall",10);sourceHits(vault,hits);boolean known=false;for(int i=0;i<hits.length();i++)known|=hits.getJSONObject(i).getString("excerpt").contains("Harbour Hall");require(known,"expected phrase absent");});
            boolean graph=check("RAG-002","Entity and graph index saved meetings",()->{needs(allSources,"meeting fixtures unavailable");require(vault.indexEntityBatch(10)==3,"not every meeting entity-indexed");require(vault.entityCounts()[2]>0,"no source entities");require(vault.indexGraphBatch(10)==3,"not every meeting graph-indexed");require(vault.meetingSourceStatus(launch,DemoMeeting.TRANSCRIPT)==2&&vault.meetingSourceStatus(supplier,DemoMeeting.SUPPLIER_REVIEW)==2&&vault.meetingSourceStatus(pilot,DemoMeeting.PILOT_REVIEW)==2,"meeting graph receipt missing");});
            check("RAG-003","Graph and entity receipts survive reopening",()->{needs(graph,"graph fixture unavailable");LocalDocuments reopened=LocalDocuments.isolatedAcceptance(context);require(reopened.indexEntityBatch(10)==0&&reopened.indexGraphBatch(10)==0&&reopened.count()==3,"completed graph reran");});
            check("RAG-004","Fictional scope isolation",()->{needs(graph,"graph fixture unavailable");require(noHits(vault,"Project Lantern"),"fictional material leaked into real search");sourceHits(vault,vault.searchHybrid("demo Project Lantern",10));});
            check("RAG-005","Graph expansion returns source passages",()->{needs(graph,"graph fixture unavailable");JSONArray hits=vault.searchHybrid("demo Maeve",10);sourceHits(vault,hits);boolean linked=false;for(int i=0;i<hits.length();i++)linked|=hits.getJSONObject(i).optInt("graphDepth",0)>0;require(linked,"graph traversal returned no linked evidence");});
            check("RAG-006","Temporal source evidence",()->{needs(graph,"graph fixture unavailable");JSONArray claims=vault.claimTimeline("demo Project Lantern");require(claims.length()>0,"no temporal evidence");for(int i=0;i<claims.length();i++)require(vault.detail(claims.getJSONObject(i).getString("id"))!=null,"claim missing source");});
            check("RAG-007","Cross-source review and undo",()->{needs(graph,"graph fixture unavailable");long[] p=pair(vault);long a=p[0],b=p[1];vault.compareEntityMentions(a,b);String before=canonical(vault,a),other=canonical(vault,b);require(!before.isEmpty()&&!other.isEmpty()&&!before.equals(other),"ambiguous names silently merged");vault.answerEntityQuestion(a,b,1);try{require(canonical(vault,a).equals(canonical(vault,b)),"confirmed merge failed");}finally{vault.answerEntityQuestion(a,b,0);}require(before.equals(canonical(vault,a))&&other.equals(canonical(vault,b)),"undo failed");});
            if(full){
                check("RAG-008","Alias survives index reopening",()->{needs(graph,"graph fixture unavailable");long row=pair(vault)[0];vault.correctEntityAlias(row,"QA Maeve");try{require("QA Maeve".equals(node(LocalDocuments.isolatedAcceptance(context),row).optString("alias")),"alias not persisted");}finally{vault.correctEntityAlias(row,"");}});
                check("MIG-001","Logical migration preserves documents and decisions",()->{needs(graph,"graph fixture unavailable");long[] p=pair(vault);vault.compareEntityMentions(p[0],p[1]);vault.answerEntityQuestion(p[0],p[1],1);vault.correctEntityAlias(p[0],"QA Maeve");JSONArray docs=vault.exportIndex();JSONObject decisions=vault.exportMigrationGraph();vault.clear();vault.restoreMigrationDocuments(docs);vault.restoreMigrationGraph(decisions);require(vault.count()==3,"transfer lost documents");long[] restored=pair(vault);require(canonical(vault,restored[0]).equals(canonical(vault,restored[1])),"transfer lost reviewed identity");JSONArray nodes=vault.graphNodes("",-1,0,true);boolean alias=false;for(int i=0;i<nodes.length();i++)alias|="QA Maeve".equals(nodes.getJSONObject(i).optString("alias"));require(alias,"transfer lost alias");});
            }else{blocked("RAG-008","Alias persistence","full regression only");blocked("MIG-001","Logical migration","full regression only");}
            check("MTG-005","Meeting deletion removes indexed evidence",()->{needs(allSources,"meeting fixtures unavailable");vault.deleteOrigin("meeting:"+launch);require(mv.delete(launch),"meeting encrypted deletion failed");require(vault.count()==2&&mv.read(launch)==null&&vault.meetingSourceStatus(launch,DemoMeeting.TRANSCRIPT)==0,"deleted meeting still indexed");require(MeetingSourceIndex.reconcile(queue,mv,vault,true)==0&&vault.count()==2,"deleted source resurrected");});
            check("MTG-006","Interrupted save leaves no phantom queued source",()->{needs(allSources,"meeting fixtures unavailable");int count=vault.count();MeetingSourceIndex.enqueue(queue,UUID.randomUUID().toString());require(MeetingSourceIndex.reconcile(queue,mv,vault,false)==0&&vault.count()==count&&!MeetingSourceIndex.pending(queue),"phantom meeting survived queue reconciliation");});
        }catch(Exception e){record("ISO-002","Fixture setup","FAIL ("+e.getClass().getSimpleName()+")",SystemClock.elapsedRealtime());}
        finally{
            long started=SystemClock.elapsedRealtime();try{boolean ok=true;if(lib!=null){lib.clear();ok=lib.count()==0;}if(chat!=null)ok=chat.deleteAll()&&ok;if(meetings!=null)ok=meetings.deleteAll()&&ok;ok=queue.edit().clear().commit()&&ok;record("ISO-003","Fixture cleanup",ok?"PASS":"FAIL (fixture remains)",started);}catch(Exception e){record("ISO-003","Fixture cleanup","FAIL ("+e.getClass().getSimpleName()+")",started);}
        }
        check("LLM-001","Local inference exact arithmetic",()->{needs(inference!=null,"loaded model required");require(inference.run("What is 7 times 8?","Reply only with the number.",16,30000).trim().matches("56[.\\s]*"),"expected 56");});
        if(full){
            check("LLM-002","Long fictional meeting fact extraction",()->{needs(inference!=null,"loaded model required");String answer=inference.run(DemoMeeting.TRANSCRIPT,"Read source data. Return the approved budget in euro as digits only, no commas or currency sign.",24,90000);require(answer.replaceAll("[,€\\s.]","").equals("4800"),"expected source-backed 4800");});
            check("LLM-003","Temporal update in second meeting",()->{needs(inference!=null,"loaded model required");String answer=inference.run(DemoMeeting.PILOT_REVIEW,"What is the revised opening day of February? Reply only with the day number.",16,60000);require(answer.trim().matches("17[.\\s]*"),"expected revised day 17");});
            check("SEM-001","Local MiniLM vector dimension and repeatability",()->{needs(SemanticEncoder.ready(context),"downloaded verified MiniLM required");try(SemanticEncoder encoder=new SemanticEncoder(context)){float[] x=encoder.encode("Project Lantern coffee kiosk"),y=encoder.encode("Project Lantern coffee kiosk");require(x.length==SemanticEncoder.DIM&&y.length==x.length,"unexpected vector shape");double norm=0,dot=0;for(int i=0;i<x.length;i++){require(Float.isFinite(x[i])&&Float.isFinite(y[i]),"nonfinite vector");norm+=(double)x[i]*x[i];dot+=(double)x[i]*y[i];}require(Math.abs(norm-1)<0.01&&dot>0.99,"embedding normalization/repeatability failed");}});
            check("SEM-004","Encrypted semantic index and hybrid retrieval",()->{needs(SemanticEncoder.ready(context),"downloaded verified MiniLM required");LocalDocuments semantic=LocalDocuments.isolatedSemanticAcceptance(context);try{semantic.clear();semantic.importKnowledgeEntry("chat:qa-semantic","turn 0","QA semantic source","The community coffee kiosk serves espresso and cappuccino.","");require(semantic.indexSemanticBatch(3)==1&&semantic.semanticCounts()[0]==1,"vector index missing");JSONArray hits=LocalDocuments.isolatedSemanticAcceptance(context).searchHybrid("coffee kiosk",5);sourceHits(semantic,hits);boolean similarity=false;for(int i=0;i<hits.length();i++)similarity|=hits.getJSONObject(i).has("similarity");require(similarity,"semantic contribution missing");}finally{semantic.clear();}});
        }else{blocked("LLM-002","Long meeting inference","full regression only");blocked("LLM-003","Temporal inference","full regression only");blocked("SEM-001","Embedding engine","full regression only");}
        if(full)speech(context);else blocked("ASR-002","Synthetic native speech pipeline","full regression only");
        blocked("ASR-001","Live microphone transcription","requires explicit microphone interaction");
        blocked("UI-001","Real touch and accessibility flows","requires Android UI instrumentation");
        blocked("UPD-001","Signed APK replacement and restart","requires an actual update across versions");
        blocked("RES-001","Process death during live recording","requires Android lifecycle instrumentation");
        blocked("MIG-002","Cross-package installation and restore","requires both installed packages and explicit transfer");
    }
    private static byte[] readBounded(InputStream input,int limit)throws Exception{
        try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] block=new byte[8192];int n;while((n=in.read(block))!=-1){if(out.size()+n>limit)throw new IOException("Fixture too large");out.write(block,0,n);}return out.toByteArray();}
    }
    private static String[] tokens(String s){String clean=s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}']+"," ").trim();return clean.isEmpty()?new String[0]:clean.split("\\s+");}
    private static double wer(String reference,String hypothesis){String[] a=tokens(reference),b=tokens(hypothesis);if(a.length==0)return 1;int[] row=new int[b.length+1];for(int j=0;j<row.length;j++)row[j]=j;for(int i=1;i<=a.length;i++){int[] next=new int[b.length+1];next[0]=i;for(int j=1;j<=b.length;j++)next[j]=Math.min(Math.min(row[j]+1,next[j-1]+1),row[j-1]+(a[i-1].equals(b[j-1])?0:1));row=next;}return (double)row[b.length]/a.length;}
    private void speech(Context context){
        final JSONObject[] result={null};final JSONArray[] reference={null};final short[][] pcm={null};
        boolean decoded=check("ASR-002","Native two-speaker synthetic audio",()->{needs(TinyAsr.packsReady(context),"verified offline voice packs required");byte[] raw=readBounded(new java.util.zip.GZIPInputStream(context.getAssets().open("two-speaker.pcm.gz")),8*1024*1024);require(raw.length>0&&raw.length%2==0,"invalid fixture PCM");pcm[0]=new short[raw.length/2];java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm[0]);reference[0]=new JSONObject(new String(readBounded(context.getAssets().open("two-speaker.json"),65536),java.nio.charset.StandardCharsets.UTF_8)).getJSONArray("turns");long start=SystemClock.elapsedRealtime();result[0]=TinyAsr.transcribePcm(context,pcm[0]);require(!result[0].getString("transcript").trim().isEmpty(),"native recognizer returned no speech");measured("audio="+pcm[0].length/16+"ms; decode="+(SystemClock.elapsedRealtime()-start)+"ms");});
        check("ASR-003","Word error rate against reference",()->{needs(decoded,"native speech fixture unavailable");StringBuilder ref=new StringBuilder();for(int i=0;i<reference[0].length();i++)ref.append(reference[0].getJSONObject(i).getString("text")).append(' ');double error=wer(ref.toString(),result[0].getString("transcript"));String metric=String.format(Locale.ROOT,"WER %.1f%%",error*100);measured(metric);require(error<.55,metric+" exceeds 55% fixture ceiling");});
        check("ASR-004","Speaker timing and decoder confidence",()->{needs(decoded,"native speech fixture unavailable");JSONArray segments=result[0].getJSONArray("speakerSegments");require(segments.length()>0,"no speaker segments");Set<Integer> speakers=new HashSet<>();Map<Integer,long[]> overlap=new HashMap<>();long total=0;boolean score=false;for(int i=0;i<segments.length();i++){JSONObject segment=segments.getJSONObject(i);long start=segment.getLong("startMs"),end=segment.getLong("endMs");require(start>=0&&end>=start&&end<=pcm[0].length*1000L/16000+1000,"invalid segment timestamp");int speaker=segment.getInt("speaker");JSONArray words=segment.getJSONArray("words");for(int j=0;j<words.length();j++)score|=words.getJSONObject(j).has("decoderLogp");if(speaker>0)speakers.add(speaker);for(int j=0;j<reference[0].length();j++){JSONObject turn=reference[0].getJSONObject(j);long ol=Math.max(0,Math.min(end,turn.getLong("endMs"))-Math.max(start,turn.getLong("startMs")));total+=ol;if(speaker>0)overlap.computeIfAbsent(speaker,k->new long[2])[turn.getInt("speaker")-1]+=ol;}}require(score,"decoder score missing");require(speakers.size()>=2,"expected two estimated voices");long best=0;for(int a:speakers)for(int b:speakers)if(a!=b)best=Math.max(best,overlap.getOrDefault(a,new long[2])[0]+overlap.getOrDefault(b,new long[2])[1]);measured("voices="+speakers.size()+"; alignment="+(total==0?0:best*100/total)+"%");require(total>0&&best*2>=total,"speaker alignment below fixture threshold");});
        check("ASR-005","Transcription to encrypted meeting and retrieval",()->{needs(decoded,"native speech fixture unavailable");ChatVault meetings=ChatVault.isolatedAcceptance(context,true);LocalDocuments lib=LocalDocuments.isolatedAcceptance(context);SharedPreferences q=context.getSharedPreferences("orak-qa-meeting-source",Context.MODE_PRIVATE);try{require(meetings.deleteAll()&&q.edit().clear().commit(),"fixture reset failed");lib.clear();String id=UUID.randomUUID().toString();JSONObject note=result[0].put("id",id).put("title","DEMO Atlas synthetic speech").put("demo",true).put("complete",true);meetings.save(note,false);MeetingSourceIndex.enqueue(q,id);require(MeetingSourceIndex.reconcile(q,meetings,lib,false)==1,"ASR source import failed");require(note.getString("transcript").equals(meetings.read(id).getString("transcript")),"saved transcript changed");sourceHits(lib,lib.search("Atlas agenda",3));require(lib.indexEntityBatch(10)==1&&lib.indexGraphBatch(10)==1&&lib.meetingSourceStatus(id,note.getString("transcript"))==2,"ASR graph index missing");require(!MeetingSourceIndex.pending(q),"ASR source receipt missing");}finally{try{lib.clear();}finally{meetings.deleteAll();q.edit().clear().commit();}}});
    }
    private void vectorCrypto(Context context){
        long started=SystemClock.elapsedRealtime();
        try {
            VectorCrypto.reset(context,true);
            check("SEM-002","Encrypted vector storage and authenticated source binding",()->{VectorCrypto crypto=new VectorCrypto(context,true);float[] vector=new float[SemanticEncoder.DIM];vector[0]=1;byte[] encrypted=crypto.encrypt("qa-source",2,vector);require(Arrays.equals(vector,new VectorCrypto(context,true).decrypt("qa-source",2,encrypted)),"vector persistence mismatch");try{crypto.decrypt("qa-other-source",2,encrypted);throw new Assertion("vector accepted wrong source");}catch(javax.crypto.AEADBadTagException expected){}});
        }catch(Exception e){record("SEM-002","Encrypted vector storage","FAIL ("+e.getClass().getSimpleName()+")",started);}
        finally{try{VectorCrypto.reset(context,true);}catch(Exception e){record("SEM-003","Vector fixture cleanup","FAIL ("+e.getClass().getSimpleName()+")",started);}}
    }
    private void backup(){
        final char[] password="QA-fixture-password-123".toCharArray(),wrong="QA-wrong-password-456".toCharArray();
        final byte[][] bytes={null};
        try{
            boolean saved=check("BAK-001","Encrypted backup round-trip",()->{JSONObject sample=new JSONObject().put("version",2).put("marker","fictional-qa-private-marker");ByteArrayOutputStream out=new ByteArrayOutputStream();PortableBackup.write(out,sample,password);bytes[0]=out.toByteArray();require(!new String(bytes[0],java.nio.charset.StandardCharsets.ISO_8859_1).contains("fictional-qa-private-marker"),"plaintext in archive");require(PortableBackup.read(new ByteArrayInputStream(bytes[0]),password).toString().equals(sample.toString()),"archive round-trip failed");});
            check("BAK-002","Wrong backup password rejected",()->{needs(saved,"archive creation failed");try{PortableBackup.read(new ByteArrayInputStream(bytes[0]),wrong);throw new Assertion("wrong password accepted");}catch(javax.crypto.AEADBadTagException expected){}});
            check("BAK-003","Tampered archive rejected",()->{needs(saved,"archive creation failed");byte[] corrupt=bytes[0].clone();corrupt[corrupt.length-1]^=1;try{PortableBackup.read(new ByteArrayInputStream(corrupt),password);throw new Assertion("tampered archive accepted");}catch(javax.crypto.AEADBadTagException expected){}});
        }finally{Arrays.fill(password,'\0');Arrays.fill(wrong,'\0');}
    }
}
