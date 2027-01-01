package ie.dory.pocket;

import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;

/** Production recording checkpoint; both queues precede the atomic encrypted write. */
final class MeetingCheckpoint {
    static void save(ChatVault vault,SharedPreferences source,SharedPreferences curation,
                     String id,String title,long created,String transcript,boolean done,JSONArray segments)throws Exception{
        if(transcript==null||transcript.trim().isEmpty())throw new IOException("No speech to save");
        JSONObject note=new JSONObject().put("id",id).put("title",title).put("created",created)
            .put("updated",System.currentTimeMillis()).put("transcript",transcript).put("complete",done)
            .put("speakerSegments",segments==null?new JSONArray():segments);
        // Queue intents first: a crash before the vault write leaves a phantom task that
        // reconciliation removes; a successful vault write never leaves an unqueued source.
        MeetingSourceIndex.enqueue(source,id);
        if(!curation.edit().putLong(id,0).commit())throw new IOException("Meeting curation queue persistence failed");
        vault.save(note,false);
    }
}
