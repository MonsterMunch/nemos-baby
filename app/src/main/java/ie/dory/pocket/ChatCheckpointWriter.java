package ie.dory.pocket;

import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.json.JSONObject;
import android.content.SharedPreferences;

/** Coalesced periodic snapshots, ordered required conversation commits. Explicit transitions wait before modifying/deleting storage. */
final class ChatCheckpointWriter {
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private Future<?> pending;
    static boolean deletionPending(SharedPreferences prefs,String id){return prefs.contains("all")||prefs.contains(id);}
    synchronized boolean available(){return pending==null||pending.isDone();}
    /** Nonblocking, positive acknowledgement of the latest queued save. */
    synchronized boolean successful(){
        if(pending==null)return true;
        if(!pending.isDone())return false;
        try{return pending.get()==null;}catch(Exception e){return false;}
    }
    synchronized boolean submit(ChatVault vault,String snapshot,BooleanSupplier allowed,Consumer<Exception> done){
        if(!available())return false;
        submitRequired(vault,snapshot,allowed,done);return true;
    }
    synchronized Future<Exception> submitRequired(ChatVault vault,String snapshot,BooleanSupplier allowed,Consumer<Exception> done){
        Future<Exception> task=executor.submit(()->{
            Exception error=null;
            try{if(allowed.getAsBoolean())vault.save(new JSONObject(snapshot),true);else error=new java.io.InterruptedIOException("Chat deletion pending");}
            catch(Exception failure){error=failure;}
            done.accept(error);return error;
        });pending=task;return task;
    }
    void await()throws Exception{
        Future<?> task;
        synchronized(this){task=pending;}
        if(task!=null)task.get();
    }
    void close(){executor.shutdown();}
}
