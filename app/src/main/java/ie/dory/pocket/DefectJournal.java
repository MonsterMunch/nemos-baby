package ie.dory.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import org.json.*;
import java.util.*;
import java.util.regex.*;

/** Persistent source-free self-test defect journal. Never records prompts, transcripts or raw logs. */
final class DefectJournal {
    private static final Pattern LINE=Pattern.compile("^([A-Z]{2,6}-[0-9]{3}) ([^:\\r\\n]{1,100}): (FAIL|PASS|BLOCKED)(?: \\(([^\\r\\n]{0,180})\\))? · (\\d+)ms$");
    private final SharedPreferences prefs;
    DefectJournal(Context context){this(context.getSharedPreferences("orak-selftest-defects-v1",0));}
    DefectJournal(SharedPreferences prefs){this.prefs=prefs;}
    private JSONArray read(){try{return new JSONArray(prefs.getString("items","[]"));}catch(Exception e){return new JSONArray();}}
    JSONArray entries(){synchronized(prefs){return read();}}
    /** Immutable counts only: no raw journal rows passed to dashboard or polling decisions. */
    static final class Summary {
        final int total,reported,pending,active;
        Summary(JSONArray rows){
            int sent=0,waiting=0,failed=0;
            for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;
                if(row.optInt("issue")>0)sent++;if(DefectJournal.pending(row))waiting++;if("FAIL".equals(row.optString("status")))failed++;}
            total=rows.length();reported=sent;pending=waiting;active=failed;
        }
    }
    Summary summary(){return new Summary(entries());}

    private static String safe(String text,int max){String value=text==null?"":text.replaceAll("[^\\p{L}\\p{N} .,_/%+()·-]"," ").trim();return value.substring(0,Math.min(value.length(),max));}
    private static String reason(String value){return safe(value,160);}
    private static JSONObject find(JSONArray rows,String id){for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null&&row.optString("id").equals(id))return row;}return null;}
    private void save(JSONArray rows)throws Exception{if(!prefs.edit().putString("items",rows.toString()).commit())throw new java.io.IOException("Defect journal not saved");}
    void capture(String run,String version,String profile,String report,long now)throws Exception{capture(run,version,profile,report,now,Collections.emptyMap());}
    void capture(String run,String version,String profile,String report,long now,Map<String,JSONObject> evidence)throws Exception{synchronized(prefs){
        JSONArray rows=read();boolean changed=false;
        for(String line:report.split("\\R")){Matcher match=LINE.matcher(line);if(!match.matches())continue;String id=match.group(1),status=match.group(3);JSONObject row=find(rows,id);
            if(status.equals("FAIL")){
                if(row==null){row=new JSONObject().put("id",id).put("first",now).put("count",0);rows.put(row);}
                if(run.equals(row.optString("lastRun")))continue;
                JSONObject context=evidence.get(id);if(context!=null)row.put("diagnostics",context);else row.remove("diagnostics");
                // Failure reason is from fixed isolated assertions or exception class, never raw source data.
                row.put("name",safe(match.group(2),100)).put("reason",reason(match.group(4))).put("durationMs",Long.parseLong(match.group(5))).put("last",now).put("version",safe(version,30)).put("profile",safe(profile,30)).put("device",safe(Build.MODEL,60)).put("android",Build.VERSION.SDK_INT).put("count",row.optInt("count")+1).put("lastRun",run).put("status","FAIL");changed=true;
            }else if(status.equals("PASS")&&row!=null&&!run.equals(row.optString("lastPassRun"))){
                row.put("lastPassRun",run).put("lastPass",now).put("passVersion",safe(version,30)).put("passProfile",safe(profile,30)).put("passDurationMs",Long.parseLong(match.group(5))).put("passCount",row.optInt("count")).put("status","PASS AFTER FAILURE · review");changed=true;
            }
        }if(changed)save(rows);
    }}
    void reported(String id,int issue,String url,int occurrence)throws Exception{synchronized(prefs){
        JSONArray rows=read();JSONObject row=find(rows,id);if(row==null)return;
        row.put("issue",issue).put("url",url).put("reportedCount",Math.max(row.optInt("reportedCount"),occurrence)).put("reportedAt",System.currentTimeMillis());save(rows);
    }}
    JSONObject entry(String id){synchronized(prefs){return find(read(),id);}}
    String dispatchCursor(){synchronized(prefs){return prefs.getString("dispatchCursor","");}}
    void advanceDispatch(String id)throws Exception{synchronized(prefs){if(!prefs.edit().putString("dispatchCursor",id).commit())throw new java.io.IOException("Dispatch checkpoint unavailable");}}
    static boolean pendingPass(JSONObject row){return row.optString("status").startsWith("PASS AFTER FAILURE")&&!row.optString("passVersion").isEmpty()&&row.optInt("passCount")==row.optInt("count")&&(!row.optString("passVersion").equals(row.optString("reportedPassVersion"))||row.optInt("passCount")!=row.optInt("reportedPassCount"));}
    static boolean pending(JSONObject row){return row.optInt("count")>row.optInt("reportedCount")||pendingPass(row);}
    void reportedPass(String id,String version,int count)throws Exception{synchronized(prefs){
        JSONArray rows=read();JSONObject row=find(rows,id);if(row==null)return;
        row.put("reportedPassVersion",version).put("reportedPassCount",count);save(rows);
    }}
    static String passBody(JSONObject row){return "Isolated device self-test passed after a recorded failure. This is verification evidence, not automatic issue closure. No personal source data.\n\nCheck: "+row.optString("id")+" — "+row.optString("name")+"\nPassing version: "+row.optString("passVersion")+"\nProfile: "+row.optString("passProfile")+"\nDuration: "+row.optLong("passDurationMs")+" ms\nPrior failure version: "+row.optString("version")+"\nRecorded failure occurrences: "+row.optInt("passCount")+"\nObserved: PASS.";}
    static String title(JSONObject row){return "ORAK device regression "+row.optString("id")+" — "+row.optString("name");}
    static String body(JSONObject row){return "ORAK-SELFTEST-"+row.optString("id")+"\n\nIsolated device self-test failed. No personal sources, prompts, raw logs or transcripts included.\n\nCheck: "+row.optString("name")+" ("+row.optString("id")+")\nVersion: "+row.optString("version")+"\nProfile: "+row.optString("profile")+"\nDevice: "+row.optString("device")+" · Android API "+row.optInt("android")+"\nFailure: "+row.optString("reason")+"\nDuration: "+row.optLong("durationMs")+" ms\nOccurrences: "+row.optInt("count")+"\nCurrent status: "+row.optString("status")+"\nLast observed: "+new Date(row.optLong("last"))+"\nReproduction: run the same isolated check via Device self-tests.\nExpected: PASS. Observed: FAIL."+(row.optJSONObject("diagnostics")==null?"":"\n\n"+DefectDiagnostics.format(row.optJSONObject("diagnostics")));}
}
