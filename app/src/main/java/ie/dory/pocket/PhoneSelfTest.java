package ie.dory.pocket;

import android.content.Context;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;

/** Physical-device checks against a separate encrypted, disposable fixture vault. */
final class PhoneSelfTest {
    interface Inference { String run() throws Exception; }
    private interface Check { boolean run() throws Exception; }
    private final StringBuilder report=new StringBuilder();
    private final java.util.function.Consumer<String> progress;
    private PhoneSelfTest(java.util.function.Consumer<String> progress){this.progress=progress;}
    private void publish(){progress.accept(report.toString());}
    private void check(String name,Check check){
        long start=SystemClock.elapsedRealtime();
        progress.accept(report.toString()+name+": RUNNING\n");
        try{record(name,check.run()?"PASS":"FAIL",start);}
        catch(Exception e){record(name,"FAIL ("+e.getClass().getSimpleName()+")",start);}
    }
    private void record(String name,String result,long start){report.append(name).append(": ").append(result).append(" · ").append(SystemClock.elapsedRealtime()-start).append("ms\n");publish();}
    static String run(Context context,Inference inference){
        return run(context,inference,value->{});
    }
    static String run(Context context,Inference inference,java.util.function.Consumer<String> progress){
        PhoneSelfTest test=new PhoneSelfTest(progress);test.exercise(context,inference);test.publish();return test.report.toString();
    }
    private static void fixtures(LocalDocuments lib)throws Exception{
        MeetingSourceIndex.index(lib,new JSONObject().put("id","qa-launch").put("title","DEMO · Project Lantern launch").put("demo",true).put("transcript",DemoMeeting.TRANSCRIPT));
        lib.importMeetingEntry("qa-supplier","transcript","DEMO · Project Lantern supplier review",DemoMeeting.SUPPLIER_REVIEW,true);
        lib.importMeetingEntry("qa-pilot","transcript","DEMO · Project Lantern pilot review",DemoMeeting.PILOT_REVIEW,true);
    }
    private static String canonical(LocalDocuments lib,long row)throws Exception{
        JSONObject first=lib.graphNeighborhood(row).optJSONObject(0);return first==null?"":first.optString("canonicalId");
    }
    private void exercise(Context context,Inference inference){
        LocalDocuments lib=null;
        try{
            lib=LocalDocuments.isolatedAcceptance(context);lib.clear();final LocalDocuments vault=lib;
            check("encrypted fixture import",()->{fixtures(vault);return vault.count()==3;});
            check("duplicate import idempotency",()->{fixtures(vault);return vault.count()==3;});
            check("BM25 evidence retrieval",()->vault.search("Project Lantern Ember Beans",10).length()>0);
            check("entity indexing",()->{vault.indexEntityBatch(10);int[] counts=vault.entityCounts();return counts[0]==3&&counts[2]>0;});
            check("graph indexing",()->{vault.indexGraphBatch(10);return vault.graphNodes("Project Lantern",-1,0,true).length()>0;});
            check("second indexing pass is empty",()->vault.indexEntityBatch(10)==0&&vault.indexGraphBatch(10)==0);
            check("persisted indexing after reopening",()->{LocalDocuments reopened=LocalDocuments.isolatedAcceptance(context);return reopened.count()==3&&reopened.indexEntityBatch(10)==0&&reopened.indexGraphBatch(10)==0;});
            check("fictional scope isolation",()->vault.searchHybrid("Project Lantern",10).length()==0&&vault.searchHybrid("demo Project Lantern",10).length()>0);
            check("graph expansion evidence",()->{JSONArray hits=vault.searchHybrid("demo Maeve",10);for(int i=0;i<hits.length();i++)if(hits.getJSONObject(i).optInt("graphDepth",0)>0)return true;return false;});
            check("temporal claim evidence",()->vault.claimTimeline("demo Project Lantern").length()>0);
            check("reversible identity resolution",()->{
                JSONArray nodes=vault.graphNodes("",-1,0,true);JSONObject first=null,second=null;
                for(int i=0;i<nodes.length();i++){JSONObject n=nodes.getJSONObject(i);if(!"Maeve".equalsIgnoreCase(n.optString("label")))continue;if(first==null)first=n;else if(!first.optString("id").equals(n.optString("id"))){second=n;break;}}
                if(first==null||second==null)return false;long a=Math.min(first.getLong("row"),second.getLong("row")),b=Math.max(first.getLong("row"),second.getLong("row"));
                vault.compareEntityMentions(a,b);String beforeA=canonical(vault,a),beforeB=canonical(vault,b);if(beforeA.isEmpty()||beforeB.isEmpty()||beforeA.equals(beforeB))return false;
                vault.answerEntityQuestion(a,b,1);
                try{if(!canonical(vault,a).equals(canonical(vault,b)))return false;}finally{vault.answerEntityQuestion(a,b,0);}
                return beforeA.equals(canonical(vault,a))&&beforeB.equals(canonical(vault,b));
            });
            check("source deletion and index cleanup",()->{vault.deleteOrigin("meeting:qa-launch");return vault.count()==2;});
        }catch(Exception e){report.append("isolated vault setup: FAIL (").append(e.getClass().getSimpleName()).append(")\n");}
        finally{if(lib!=null){final LocalDocuments vault=lib;check("fixture cleanup",()->{vault.clear();return true;});}}
        if(inference==null)report.append("local inference: BLOCKED (model not ready)\n");
        else check("local inference arithmetic",()->inference.run().trim().matches("56[.\\s]*"));
    }
}
