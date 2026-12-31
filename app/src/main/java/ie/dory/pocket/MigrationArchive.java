package ie.dory.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.util.Map;

/** Password-protected transfer payload. Source IDs stay stable; index hashes are re-keyed. */
final class MigrationArchive {
    private static final String[] CHECKPOINTS={"chat-curated","chat-held-backlog","chat-curation","chat-curation-attempts","meeting-curation","meeting-curation-attempts","meeting-curation-errors","web-curation","web-curation-attempts","curation-stats","meeting-source-index-v1"};
    static JSONObject capture(Context context,JSONObject settings)throws Exception {
        ChatVault chats=new ChatVault(context);LocalDocuments docs=new LocalDocuments(context);
        JSONObject checkpoints=new JSONObject();
        for(String name:CHECKPOINTS){JSONObject values=new JSONObject();for(Map.Entry<String,?> e:context.getSharedPreferences(name,Context.MODE_PRIVATE).getAll().entrySet()){Object v=e.getValue();if(v instanceof String||v instanceof Boolean||v instanceof Number)values.put(e.getKey(),v);}checkpoints.put(name,values);}
        return new JSONObject().put("version",2).put("transferId",java.util.UUID.randomUUID().toString()).put("activeChat",chats.active()).put("chats",chats.load()).put("meetings",new ChatVault(context,true).load()).put("documents",docs.exportIndex()).put("graph",docs.exportMigrationGraph()).put("checkpoints",checkpoints).put("settings",settings);
    }
    static String restore(Context context,JSONObject data)throws Exception {
        if(!"ie.orak.mobile".equals(context.getPackageName()))throw new IOException("Transfer archives are for the new ORAK package. The original app must remain installed.");
        String transfer=data.getString("transferId");if(!java.util.UUID.fromString(transfer).toString().equals(transfer))throw new IOException("Invalid transfer ID");
        SharedPreferences state=context.getSharedPreferences("orak-transfer",Context.MODE_PRIVATE);
        String prior=state.getString("transferId","");if(state.getBoolean("complete",false))throw new IOException("A transfer has already completed; existing data retained");if(!prior.isEmpty()&&!prior.equals(transfer))throw new IOException("A different transfer is already recorded");
        JSONArray chats=data.getJSONArray("chats"),meetings=data.getJSONArray("meetings"),docs=data.getJSONArray("documents");
        ChatVault chatVault=new ChatVault(context),meetingVault=new ChatVault(context,true);LocalDocuments library=new LocalDocuments(context);
        if(prior.isEmpty()){
            JSONArray existing=chatVault.load();for(int i=0;i<existing.length();i++){JSONArray rows=existing.getJSONObject(i).optJSONArray("messages");if(rows!=null&&rows.length()>0)throw new IOException("Import into a fresh ORAK installation");}
            if(meetingVault.load().length()>0||library.count()>0)throw new IOException("Import into a fresh ORAK installation");
            if(!state.edit().putString("transferId",transfer).commit())throw new IOException("Cannot persist transfer marker");
        }
        String active=data.optString("activeChat");
        for(int i=0;i<chats.length();i++){JSONObject item=chats.getJSONObject(i);String id=item.getString("id");JSONObject old=chatVault.read(id);if(old!=null&&!old.toString().equals(item.toString()))throw new IOException("Chat already changed after transfer");if(old==null)chatVault.save(item,id.equals(active));}
        for(int i=0;i<meetings.length();i++){JSONObject item=meetings.getJSONObject(i);String id=item.getString("id");JSONObject old=meetingVault.read(id);if(old!=null&&!old.toString().equals(item.toString()))throw new IOException("Meeting already changed after transfer");if(old==null)meetingVault.save(item,false);}
        library.restoreMigrationDocuments(docs);library.restoreMigrationGraph(data.getJSONObject("graph"));
        JSONObject checkpoints=data.getJSONObject("checkpoints");
        for(String name:CHECKPOINTS){JSONObject values=checkpoints.optJSONObject(name);if(values==null)continue;SharedPreferences.Editor edit=context.getSharedPreferences(name,Context.MODE_PRIVATE).edit();java.util.Iterator<String> keys=values.keys();while(keys.hasNext()){String key=keys.next();Object value=values.get(key);if(value instanceof Boolean)edit.putBoolean(key,(Boolean)value);else if(value instanceof String)edit.putString(key,(String)value);else if(value instanceof Number){if(name.equals("chat-curated")||name.equals("chat-held-backlog")||name.endsWith("-attempts"))edit.putInt(key,((Number)value).intValue());else edit.putLong(key,((Number)value).longValue());}}if(!edit.commit())throw new IOException("Checkpoint restore failed");}
        if(!state.edit().putBoolean("complete",true).commit())throw new IOException("Transfer receipt failed");
        return "Transfer complete: "+chats.length()+" chats, "+meetings.length()+" meetings, "+docs.length()+" indexed sources; identity decisions and aliases restored. Derived graph and semantic indexes rebuild locally without LLM curation. Download models again when needed. Keep the original app until you verify the transfer.";
    }
}
