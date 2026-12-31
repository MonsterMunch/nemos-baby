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
        if(!context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putBoolean(id,true).commit())
            throw new IOException("Meeting source queue persistence failed");
    }
    static boolean pending(Context context){
        SharedPreferences p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        return !p.getBoolean(MIGRATED,false)||p.getAll().size()>1;
    }
    static int index(LocalDocuments lib,JSONObject note)throws Exception{
        String id=note.getString("id"),title=note.optString("title","Meeting");
        boolean demo=note.optBoolean("demo")||note.optString("transcript").startsWith("FICTIONAL DEMO");
        int added=lib.importMeetingEntry(id,"transcript",title+" · transcript",note.optString("transcript"),demo);
        if(note.optBoolean("curated")&&!note.optString("summary").trim().isEmpty())
            added+=lib.importMeetingEntry(id,"notes",title+" · AI notes",(demo?"FICTIONAL DEMO — not real-world facts.\n":"")+note.optString("summary"),demo);
        return added;
    }
    static int reconcile(Context context,boolean manual)throws Exception{
        SharedPreferences p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        ChatVault vault=new ChatVault(context,true);
        LocalDocuments lib=new LocalDocuments(context);
        int added=0;
        if(manual||!p.getBoolean(MIGRATED,false)){
            JSONArray notes=vault.load();
            for(int i=0;i<notes.length();i++)added+=index(lib,notes.getJSONObject(i));
            if(!p.edit().putBoolean(MIGRATED,true).commit())throw new IOException("Meeting source reconciliation receipt failed");
        }
        for(Map.Entry<String,?> task:p.getAll().entrySet()){
            String id=task.getKey();if(MIGRATED.equals(id))continue;
            JSONObject note;
            try{note=vault.read(id);}catch(java.io.FileNotFoundException gone){note=null;}
            if(note!=null)added+=index(lib,note);
            if(!p.edit().remove(id).commit())throw new IOException("Meeting source receipt failed");
        }
        return added;
    }
}
