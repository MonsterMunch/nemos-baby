package ie.dory.pocket;

import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.json.JSONObject;
import android.content.SharedPreferences;

/** Coalesced periodic snapshots, ordered required conversation commits. Explicit transitions wait before modifying/deleting storage. */
final class ChatCheckpointWriter {
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private Future<?> pending,activePending;
    static boolean deletionPending(SharedPreferences prefs,String id){return prefs.contains("all")||prefs.contains(id);}
    synchronized boolean available(){return pending==null||pending.isDone();}
    /** Nonblocking positive acknowledgement of the active chat; an inactive edit cannot mask a failed checkpoint. */
    synchronized boolean successful(){
        if(!available())return false;
        if(activePending==null)return true;
        try{return activePending.isDone()&&activePending.get()==null;}catch(Exception e){return false;}
    }
    synchronized void acknowledgeSynchronousSave(){if(available())activePending=null;}
    synchronized boolean submit(ChatVault vault,String snapshot,BooleanSupplier allowed,Consumer<Exception> done){
        if(!available())return false;
        submitRequired(vault,snapshot,allowed,done);return true;
    }
    synchronized Future<Exception> submitRequired(ChatVault vault,String snapshot,BooleanSupplier allowed,Consumer<Exception> done){
        return submitRequired(vault,snapshot,true,allowed,done);
    }
    synchronized Future<Exception> submitRequired(ChatVault vault,String snapshot,boolean select,BooleanSupplier allowed,Consumer<Exception> done){
        Future<Exception> task=executor.submit(()->{
            Exception error=null;
            try{if(allowed.getAsBoolean())vault.save(new JSONObject(snapshot),select);else error=new java.io.InterruptedIOException("Chat deletion pending");}
            catch(Exception failure){error=failure;}
            done.accept(error);return error;
        });pending=task;if(select)activePending=task;return task;
    }
    void await()throws Exception{
        Future<?> task;
        synchronized(this){task=pending;}
        if(task!=null)task.get();
    }
    void close(){executor.shutdown();}
}
