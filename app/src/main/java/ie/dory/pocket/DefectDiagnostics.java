package ie.dory.pocket;

import android.app.ActivityManager;
import android.content.Context;
import android.os.PowerManager;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Public-report evidence. Never reads the raw application or native logs. */
final class DefectDiagnostics {
    static final String LOG="defect-events.log", PREVIOUS="defect-events.previous.log";
    static final int LOG_LIMIT=64*1024, MAX_EVENTS=24, MAX_FRAMES=8, MAX_REPORT=6500;
    private static final long MAX_AGE=30*60*1000L;
    private static final Pattern NUMERIC=Pattern.compile("^(?:Native engine exited · code=-?[0-9]{1,10}|Native engine start · session=[0-9]{1,12} · threads=[0-9]{1,3}|Previous process exit · reason=[0-9]{1,4} · status=-?[0-9]{1,10} · importance=[0-9]{1,4}|HTTP status [0-9]{3}|Direct download HTTP [0-9]{3}|Curation inference headers · HTTP=[0-9]{3} · ms=[0-9]{1,12}|Curation first content · ms=[0-9]{1,12}|Curation watchdog · (?:total ceiling|no useful first progress|stalled token stream) · elapsedMs=[0-9]{1,12} · session=[0-9]{1,12}|Self-test [A-Z]{2,6}-[0-9]{3} (?:RUNNING|PASS|FAIL|BLOCKED)(?: · [0-9]{1,12}ms)?|Inference attempt=[0-9]{1,4} · max_tokens=[0-9]{1,8} · reasoning_budget=[0-9]{1,8}|Offline speech error=[0-9]{1,4} · session=[0-9]{1,12}|TinyASR error=[0-9]{1,4})$");
    private static final Pattern ENGINE=Pattern.compile("^Native engine started · session=([0-9]{1,12}) · port=[0-9]{1,5} · threads=([0-9]{1,3})$");
    private static final Pattern EXIT=Pattern.compile("^Previous process exit · reason=([0-9]{1,4}) · status=(-?[0-9]{1,10}) · time=[0-9]{1,16} · importance=([0-9]{1,4})$");
    private static final String[][] EVENTS={
        {"App start · ","Application started"},{"Activity paused · ","Activity paused"},{"Activity destroyed · ","Activity destroyed"},
        {"Boot model ","Model boot requested"},{"Engine health ready","Engine health ready"},{"Idle engine exited · recovering","Idle engine recovery requested"},{"Restarting local engine","Engine restart requested"},{"Engine log stream closed: ","Engine log stream closed"},{"Setup failed: ","Model setup failed"},
        {"Curation inference start · ","Local inference started"},{"Curation inference complete · ","Local inference completed"},{"Curation inference failed · ","Local inference failed"},{"Curation stopped stalled local engine;","Stalled engine stopped for recovery"},{"Self-test CPU protection unavailable · ","CPU wake protection unavailable"},
        {"Request started · ","Chat generation started"},{"Request completed · ","Chat generation completed"},{"Request failed · ","Chat generation failed"},{"Cancel ","Generation cancelled"},
        {"Document import failed: ","Document import failed"},{"Document library load failed: ","Document library load failed"},{"Document deletion failed: ","Document deletion failed"},{"Watched folder scan failed: ","Folder scan failed"},
        {"Meeting record start · ","Meeting recording started"},{"Meeting stop requested · ","Meeting recording stop requested"},{"Meeting checkpoint · ","Meeting checkpoint saved"},{"Meeting checkpoint failed · ","Meeting checkpoint failed"},{"Meeting ASR complete · ","Meeting speech recognition completed"},{"Meeting sources reconciled · ","Meeting source index reconciled"},{"Meeting source sync deferred · ","Meeting source index deferred"},{"Meeting curation deferred · ","Meeting curation deferred"},
        {"Entity discovery deferred · ","Entity discovery deferred"},{"Entity candidates unavailable · ","Entity candidates unavailable"},{"Graph traversal deferred · ","Graph traversal deferred"},{"Graph browse deferred · ","Graph browse deferred"},{"Semantic index deferred · ","Semantic index deferred"},{"Knowledge gaps unavailable · ","Knowledge gaps unavailable"},{"Optional model evidence deferred · ","Model evidence deferred"},
        {"Offline speech start · ","Offline speech started"},{"Offline speech result · ","Offline speech completed"},{"Offline speech setup failed: ","Offline speech setup failed"},{"TinyASR start","TinyASR started"},{"TinyASR timing · ","TinyASR completed"},
        {"Encrypted chat save failed: ","Encrypted chat save failed"},{"Encrypted chat restore failed: ","Encrypted chat restore failed"},{"Meeting vault unavailable · ","Meeting vault unavailable"},{"App uncaught exception","App uncaught exception"},
        {"Switching to direct model download","Download fallback requested"},{"Direct download interrupted;","Direct download retry"},{"Cached model checksum mismatch","Cached model checksum mismatch"},{"Direct model verified and ready","Direct model verified"},{"Background model verified and ready","Background model verified"},
        {"Automatic defect reporting deferred · ","Defect reporting deferred"},{"Defect capture failed · ","Defect capture failed"},{"Defect journal capture failed","Defect journal capture failed"},{"Built-in device checks finished · ","Device checks finished"},{"Self-test engine recovery requested","Self-test engine recovery requested"}
    };
    private static final Pattern FRAME=Pattern.compile("^ie\\.dory\\.pocket\\.[A-Za-z0-9_$]{1,90}\\.[A-Za-z0-9_$<>]{1,80}:[-]?[0-9]{1,7}$");
    private static final Pattern TYPE=Pattern.compile("^(?:(?:java|javax|android|androidx|okhttp3|okio|org\\.json|ie\\.dory\\.pocket)(?:\\.[A-Za-z0-9_$]{1,80}){1,8}|UnclassifiedException)$");
    private static final Set<String> APP_CLASSES=new HashSet<>(Arrays.asList("BrainView","ChatCheckpointWriter","ChatCuration","CurationTransport","DictationDraft","GuidedMicReceipt","GuidedUiReceipt","GuidedMigrationProbe","CheckpointAcceptanceService","SelfTestSchedule","MeetingCheckpoint","OfflineSpeech","UpdateEvidence","ChatVault","DefectDiagnostics","DefectJournal","DefectReporter","DemoMeeting","EntityCandidates","FolderLibrary","GenerationService","GuidedDemo","InferencePolicy","KnowledgeEvidence","LocalDocuments","MainActivity","MarkdownRenderer","MeetingExport","MeetingService","MeetingSourceIndex","MeetingTitle","MigrationArchive","ModelEvidence","ModelStoragePolicy","PhoneSelfTest","PortableBackup","ScheduledBackup","SemanticEncoder","SpeakerClusters","TinyAsr","TinyAsrPacks","TutorialWikipedia","VectorCrypto","WebRetrieval"));
    private static boolean safeFrame(String frame){
        if(!FRAME.matcher(frame).matches())return false;
        String type=frame.substring("ie.dory.pocket.".length(),frame.lastIndexOf('.'));int inner=type.indexOf('$');return APP_CLASSES.contains(inner<0?type:type.substring(0,inner));
    }
    private DefectDiagnostics(){}
    /** At emission time only: never forward arbitrary payloads, custom names, paths or messages. */
    static String event(String raw){
        if(raw==null||raw.length()>1600||raw.indexOf('\n')>=0||raw.indexOf('\r')>=0)return null;
        if(NUMERIC.matcher(raw).matches())return raw;
        Matcher engine=ENGINE.matcher(raw);if(engine.matches())return "Native engine start · session="+engine.group(1)+" · threads="+engine.group(2);
        Matcher exit=EXIT.matcher(raw);if(exit.matches())return "Previous process exit · reason="+exit.group(1)+" · status="+exit.group(2)+" · importance="+exit.group(3);
        for(String[] pair:EVENTS)if(raw.equals(pair[1])||raw.startsWith(pair[0]))return pair[1];
        return null;
    }
    static byte[] eventLine(String raw,long now){
        String safe=event(raw);return safe==null?null:(now+"\t"+safe+"\n").getBytes(StandardCharsets.UTF_8);
    }
    private static void collect(File file,long now,ArrayDeque<JSONObject> operations,ArrayDeque<JSONObject> checks){
        if(!file.isFile())return;
        try(RandomAccessFile in=new RandomAccessFile(file,"r")){
            int n=(int)Math.min(LOG_LIMIT,in.length());byte[] bytes=new byte[n];in.seek(in.length()-n);in.readFully(bytes);
            for(String line:new String(bytes,StandardCharsets.UTF_8).split("\\R")){
                int tab=line.indexOf('\t');if(tab<1)continue;
                try{long time=Long.parseLong(line.substring(0,tab)),age=now-time;if(age<0||age>MAX_AGE)continue;
                    String value=event(line.substring(tab+1));if(value==null)continue;
                    boolean check=value.matches("Self-test [A-Z]{2,6}-[0-9]{3} .*");
                    ArrayDeque<JSONObject> rows=check?checks:operations;
                    rows.addLast(new JSONObject().put("ageMs",age).put("event",value));while(rows.size()>(check?4:MAX_EVENTS-4))rows.removeFirst();
                }catch(Exception ignored){}
            }
        }catch(IOException ignored){}
    }
    static JSONArray recent(File dir,long now){
        ArrayDeque<JSONObject> operations=new ArrayDeque<>(),checks=new ArrayDeque<>();
        collect(new File(dir,PREVIOUS),now,operations,checks);collect(new File(dir,LOG),now,operations,checks);
        List<JSONObject> rows=new ArrayList<>(operations);rows.addAll(checks);rows.sort((a,b)->Long.compare(b.optLong("ageMs"),a.optLong("ageMs")));return new JSONArray(rows);
    }
    static JSONArray exceptionTypes(Throwable failure){
        JSONArray types=new JSONArray();
        for(int i=0;failure!=null&&i<3;i++){
            String name=failure.getClass().getName();types.put(TYPE.matcher(name).matches()?name:"UnclassifiedException");
            Throwable cause=failure.getCause();if(cause==failure)break;failure=cause;
        }return types;
    }
    static JSONArray frames(Throwable failure){
        JSONArray frames=new JSONArray();
        for(int depth=0;failure!=null&&depth<3&&frames.length()<MAX_FRAMES;depth++){
            for(StackTraceElement f:failure.getStackTrace()){
                String frame=f.getClassName()+"."+f.getMethodName()+":"+f.getLineNumber();
                if(safeFrame(frame))frames.put(frame);
                if(frames.length()>=MAX_FRAMES)break;
            }
            Throwable cause=failure.getCause();if(cause==failure)break;failure=cause;
        }return frames;
    }
    static JSONObject capture(Context context,int modelSlot,int threads,boolean ready,boolean alive,boolean busy,boolean generating,long session,long engineAge,Throwable failure){
        JSONObject data=new JSONObject();
        try{
            data.put("schema",1).put("modelSlot",modelSlot).put("threads",threads).put("ready",ready).put("alive",alive).put("busy",busy).put("generating",generating).put("engineSession",session).put("engineAgeMs",engineAge)
                .put("heapUsedMiB",(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())/1048576L).put("heapMaxMiB",Runtime.getRuntime().maxMemory()/1048576L).put("storageFreeMiB",context.getFilesDir().getUsableSpace()/1048576L);
            ActivityManager manager=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
            if(manager!=null){ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();manager.getMemoryInfo(mem);data.put("ramFreeMiB",mem.availMem/1048576L).put("ramTotalMiB",mem.totalMem/1048576L).put("lowMemory",mem.lowMemory);}
            PowerManager power=(PowerManager)context.getSystemService(Context.POWER_SERVICE);if(power!=null)data.put("thermalStatus",power.getCurrentThermalStatus());
        }catch(Exception ignored){}
        try{data.put("events",recent(context.getFilesDir(),System.currentTimeMillis())).put("types",exceptionTypes(failure)).put("frames",frames(failure));}catch(Exception ignored){}
        return data;
    }
    /** Second allowlist at upload, including for durable older journal rows. */
    static String format(JSONObject data){
        if(data==null||data.optInt("schema")!=1)return "";
        StringBuilder b=new StringBuilder("Source-free diagnostics (captured at failure/report time)\n");
        int slot=data.optInt("modelSlot",-1);String model=slot==0?"Original Dory 2.0":slot==1?"Abliterated Dory 2.0":slot==2?"Qwen2.5 1.5B":slot==3?"Nemotron 3.5 Bolt E2B":slot>=4?"Custom (name withheld)":"Unknown";
        b.append("Model ").append(model).append(" · catalog slot ").append(slot).append(" · CPU threads ").append(data.optInt("threads",-1)).append(" · engine session ").append(data.optLong("engineSession",-1)).append(" · age ").append(data.optLong("engineAgeMs",-1)).append("ms\n");
        b.append("Engine ready ").append(data.optBoolean("ready")).append(" · alive ").append(data.optBoolean("alive")).append(" · busy ").append(data.optBoolean("busy")).append(" · generating ").append(data.optBoolean("generating")).append("\n");
        b.append("RAM free/total MiB ").append(data.optLong("ramFreeMiB",-1)).append("/").append(data.optLong("ramTotalMiB",-1)).append(" · app heap used/max MiB ").append(data.optLong("heapUsedMiB",-1)).append("/").append(data.optLong("heapMaxMiB",-1)).append(" · storage free MiB ").append(data.optLong("storageFreeMiB",-1)).append(" · low memory ").append(data.optBoolean("lowMemory")).append(" · thermal status ").append(data.optInt("thermalStatus",-1)).append("\n");
        JSONArray types=data.optJSONArray("types");if(types!=null)for(int i=0;i<Math.min(3,types.length());i++){String type=types.optString(i);if(TYPE.matcher(type).matches())b.append("Exception type: ").append(type).append("\n");}
        JSONArray frames=data.optJSONArray("frames");if(frames!=null)for(int i=0;i<Math.min(MAX_FRAMES,frames.length());i++){String frame=frames.optString(i);if(safeFrame(frame))b.append("  at ").append(frame).append("\n");}
        b.append("Recent allowlisted app log events (relative to capture):\n");
        JSONArray events=data.optJSONArray("events");if(events!=null)for(int i=Math.max(0,events.length()-MAX_EVENTS);i<events.length();i++){
            JSONObject row=events.optJSONObject(i);if(row==null)continue;long age=row.optLong("ageMs",-1);String value=event(row.optString("event"));if(age<0||age>MAX_AGE||value==null)continue;
            b.append("-").append(age).append("ms: ").append(value).append("\n");
        }
        return b.length()>MAX_REPORT?b.substring(0,MAX_REPORT):b.toString();
    }
}
