package ie.dory.pocket;

import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.function.BooleanSupplier;

/** One resumable production chat turn. The caller owns the queue and deletion lock. */
final class ChatCuration {
    interface Summarizer { String summarize(String source) throws Exception; }
    static int nextCompleted(JSONArray rows,int offset){
        if(rows==null)return -1;
        for(int i=Math.max(0,offset);i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row!=null&&"assistant".equals(row.optString("role"))&&row.optBoolean("complete"))return i;
        }
        return -1;
    }
    private static void allowed(BooleanSupplier canContinue)throws InterruptedIOException{
        if(!canContinue.getAsBoolean())throw new InterruptedIOException("Chat curation interrupted");
    }
    static boolean process(JSONObject chat,LocalDocuments library,SharedPreferences cursor,Object lock,
                           BooleanSupplier canContinue,Summarizer summarizer)throws Exception{
        if(chat==null||chat.optBoolean("demoKnowledge"))return true;
        String id=chat.getString("id"),origin="chat:"+id;
        JSONArray rows=chat.optJSONArray("messages");
        int at=nextCompleted(rows,cursor.getInt(id,0));
        if(at<0)return true;
        JSONObject reply=rows.getJSONObject(at);String question="";
        for(int i=at-1;i>=0;i--){
            JSONObject previous=rows.optJSONObject(i);
            if(previous!=null&&"user".equals(previous.optString("role"))){question=previous.optString("content");break;}
        }
        String title=chat.optString("title","Conversation");
        String raw="Conversation: "+title+" · turn "+(at+1)+"\nUser statement/question (unverified): "+question+"\nAI response (unverified): "+reply.optString("content");
        if(raw.length()>400000){int end=400000;if(Character.isHighSurrogate(raw.charAt(end-1)))end--;raw=raw.substring(0,end);}
        synchronized(lock){allowed(canContinue);library.importKnowledgeEntry(origin,"turn "+at,title+" · turn "+(at+1),raw,"");}
        allowed(canContinue);
        if(!library.hasKnowledgeEntry(origin,"AI notes "+at)){
            String section=raw;
            while(InferencePolicy.estimatedTokens(section)>2200&&section.length()>100){
                int end=section.length()-100;if(Character.isHighSurrogate(section.charAt(end-1)))end--;section=section.substring(0,end);
            }
            String summary=summarizer.summarize(section);
            if(summary==null||summary.trim().isEmpty())throw new IOException("No completed chat notes");
            synchronized(lock){allowed(canContinue);library.importKnowledgeEntry(origin,"AI notes "+at,title+" · AI notes "+(at+1),"AI-curated note; verify against the original conversation. "+summary,"");}
        }
        synchronized(lock){allowed(canContinue);if(!cursor.edit().putInt(id,at+1).commit())throw new IOException("Chat curation checkpoint failed");}
        return nextCompleted(rows,at+1)<0;
    }
}
