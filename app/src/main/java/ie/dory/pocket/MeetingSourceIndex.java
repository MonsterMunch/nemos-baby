package ie.dory.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.util.Map;

/** Source-only indexing: never queues or invokes the language model. */
final class MeetingSourceIndex {
    private static final String PREFS="meeting-source-index-v1";
    private static final String MIGRATED="_reconciled";
    static void enqueue(Context context,String id)throws IOException {
        enqueue(context.getSharedPreferences(PREFS,Context.MODE_PRIVATE),id);
    }
    static void enqueue(SharedPreferences prefs,String id)throws IOException{
        if(!prefs.edit().putBoolean(id,true).commit())
            throw new IOException("Meeting source queue persistence failed");
    }
    static boolean pending(Context context){
        SharedPreferences p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        return pending(p);
    }
    static boolean pending(SharedPreferences p){return !p.getBoolean(MIGRATED,false)||p.getAll().size()>1;
    }
    static int index(LocalDocuments lib,JSONObject note)throws Exception{
        String id=note.getString("id"),title=note.optString("title","Meeting");
        boolean demo=note.optBoolean("demo")||note.optString("transcript").startsWith("FICTIONAL DEMO");
        int added=lib.importMeetingEntry(id,"transcript",title+" · transcript",note.optString("transcript"),demo);
        if(note.optBoolean("curated")&&!note.optString("summary").trim().isEmpty())
            added+=lib.importMeetingEntry(id,"notes",title+" · AI notes",(demo?"FICTIONAL DEMO — not real-world facts.\n":"")+note.optString("summary"),demo);
        return added;
    }
    static String coverage(Context context,LocalDocuments lib)throws Exception{
        JSONArray notes=new ChatVault(context,true).load();int real=0,demo=0,raw=0,graph=0,demoRaw=0,demoGraph=0;
        for(int i=0;i<notes.length();i++){JSONObject note=notes.getJSONObject(i);String rawText=note.optString("transcript");if(rawText.trim().isEmpty())continue;boolean fictional=note.optBoolean("demo")||rawText.startsWith("FICTIONAL DEMO");int status=lib.meetingSourceStatus(note.getString("id"),rawText);if(fictional){demo++;if(status>0)demoRaw++;if(status==2)demoGraph++;}else{real++;if(status>0)raw++;if(status==2)graph++;}}
        return "Meetings: "+raw+"/"+real+" searchable · "+graph+" graph-indexed\nFictional demos: "+demoRaw+"/"+demo+" searchable · "+demoGraph+" graph-indexed";
    }
    static int reconcile(Context context,boolean manual)throws Exception{
        SharedPreferences p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        ChatVault vault=new ChatVault(context,true);
        LocalDocuments lib=new LocalDocuments(context);
        return reconcile(p,vault,lib,manual,context.getSharedPreferences("meeting-deletions",Context.MODE_PRIVATE).getString("id",""));
    }
    static int reconcile(SharedPreferences p,ChatVault vault,LocalDocuments lib,boolean manual)throws Exception{
        return reconcile(p,vault,lib,manual,"");
    }
    static int reconcile(SharedPreferences p,ChatVault vault,LocalDocuments lib,boolean manual,String deleting)throws Exception{
        int added=0;boolean incomplete=false;
        if(manual||!p.getBoolean(MIGRATED,false)){
            ChatVault.ReadableRecords readable=vault.loadReadable();JSONArray notes=readable.records;incomplete=readable.unreadable>0;
            for(int i=0;i<notes.length();i++){JSONObject note=notes.getJSONObject(i);if(!deleting.equals(note.getString("id")))added+=index(lib,note); }
            if(!p.edit().putBoolean(MIGRATED,!incomplete).commit())throw new IOException("Meeting source reconciliation receipt failed");
        }
        for(Map.Entry<String,?> task:p.getAll().entrySet()){
            String id=task.getKey();if(MIGRATED.equals(id)||deleting.equals(id))continue;
            JSONObject note;
            try{note=vault.read(id);}catch(java.io.FileNotFoundException gone){note=null;}catch(Exception unreadable){incomplete=true;continue;}
            if(note!=null)added+=index(lib,note);
            if(!p.edit().remove(id).commit())throw new IOException("Meeting source receipt failed");
        }
        if(incomplete)throw new IOException("Unreadable meeting sources preserved; healthy sources reconciled");
        return added;
    }
}
