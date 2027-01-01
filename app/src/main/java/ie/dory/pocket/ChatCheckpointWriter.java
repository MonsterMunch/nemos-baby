package ie.dory.pocket;

import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.json.JSONObject;
import android.content.SharedPreferences;

/** At most one background encrypted snapshot. Explicit transitions wait before modifying/deleting storage. */
final class ChatCheckpointWriter {
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private Future<?> pending;
    static boolean deletionPending(SharedPreferences prefs,String id){return prefs.contains("all")||prefs.contains(id);}
    synchronized boolean available(){return pending==null||pending.isDone();}
    synchronized boolean submit(ChatVault vault,String snapshot,BooleanSupplier allowed,Consumer<Exception> done){
        if(!available())return false;
        pending=executor.submit(()->{
            Exception error=null;
            try{if(allowed.getAsBoolean())vault.save(new JSONObject(snapshot),true);}
            catch(Exception failure){error=failure;}
            done.accept(error);
        });
        return true;
    }
    void await()throws Exception{
        Future<?> task;
        synchronized(this){task=pending;}
        if(task!=null)task.get();
    }
    void close(){executor.shutdown();}
}
