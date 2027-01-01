package ie.dory.pocket;

import android.content.SharedPreferences;
import java.util.UUID;

/** A full run includes smoke. Recover interrupted runs, never loop indefinitely on a crash. */
final class SelfTestSchedule {
    static final int MAX_INTERRUPTION_RETRIES=2;
    private static final String PROCESS=UUID.randomUUID().toString();
    private SelfTestSchedule(){}
    private static boolean interruptedHere(SharedPreferences p,String version){
        return p.getBoolean("selftest_interrupted",false)&&version.equals(p.getString("selftest_attempted_version",""));
    }
    private static boolean abandoned(SharedPreferences p,String version){return interruptedHere(p,version)&&!PROCESS.equals(p.getString("selftest_owner_process",""));}
    private static boolean fullProfile(SharedPreferences p){return "Full regression".equals(p.getString("selftest_mode",""));}
    static int interruptionRetries(SharedPreferences p){return p.getInt("selftest_interruption_retries",0);}
    static boolean retryDue(SharedPreferences p,String version,boolean full){return abandoned(p,version)&&fullProfile(p)==full&&!p.getBoolean("selftest_stop_requested",false)&&interruptionRetries(p)<MAX_INTERRUPTION_RETRIES;}
    private static String engineKey(boolean full,String suffix){return "selftest_engine_retry_"+(full?"full":"smoke")+"_"+suffix;}
    static boolean engineRetryDue(SharedPreferences p,String version,boolean full){
        return version.equals(p.getString(engineKey(full,"pending"),""))&&!p.getBoolean("selftest_stop_requested",false);
    }
    /** Preserve the failed report, but permit one automatic same-profile run after engine recovery. */
    static boolean armEngineRetry(SharedPreferences p,SharedPreferences.Editor receipt,String version,boolean full){
        if(p.getBoolean("selftest_stop_requested",false)||version.equals(p.getString(engineKey(full,"used"),"")))return false;
        receipt.putString(engineKey(full,"used"),version).putString(engineKey(full,"pending"),version);return true;
    }
    static boolean smokeDue(SharedPreferences p,String version,boolean ready){
        if(!ready||!p.getBoolean("auto_selftest",true)||stoppedHere(p,version))return false;
        return !version.equals(p.getString("selftest_attempted_version",p.getString("selftest_version","")))||retryDue(p,version,false)||engineRetryDue(p,version,false);
    }
    static boolean fullDue(SharedPreferences p,String version,boolean ready,boolean charging,boolean emptyDraft){
        if(!ready||!charging||!emptyDraft||!p.getBoolean("auto_selftest",true)||!p.getBoolean("auto_full_selftest",true)||stoppedHere(p,version))return false;
        // Resume an abandoned smoke first; running full would repeat the same potentially crashing path.
        if(engineRetryDue(p,version,false)||(abandoned(p,version)||version.equals(p.getString("selftest_attempted_version",""))&&p.getBoolean("selftest_cancelled",false))&&!fullProfile(p))return false;
        return !version.equals(p.getString("selftest_attempted_full_version",""))||retryDue(p,version,true)||engineRetryDue(p,version,true);
    }
    static boolean begin(SharedPreferences p,String version,boolean full){
        int retries=interruptedHere(p,version)&&fullProfile(p)==full?Math.min(MAX_INTERRUPTION_RETRIES,interruptionRetries(p)+1):0;
        SharedPreferences.Editor e=p.edit().putString("selftest_attempted_version",version).putBoolean("selftest_interrupted",true).putBoolean("selftest_cancelled",false).putBoolean("selftest_stop_requested",false).putString("selftest_mode",full?"Full regression":"Smoke").putString("selftest_partial","").putString("selftest_owner_process",PROCESS).putInt("selftest_interruption_retries",retries);
        e.remove(engineKey(full,"pending"));if(full)e.putString("selftest_attempted_full_version",version).remove(engineKey(false,"pending"));
        return e.commit();
    }
    private static boolean stoppedHere(SharedPreferences p,String version){return version.equals(p.getString("selftest_attempted_version",""))&&p.getBoolean("selftest_stop_requested",false);}
    static boolean requestStop(SharedPreferences p){return p.edit().putBoolean("selftest_stop_requested",true).commit();}
    static void markAbandoned(SharedPreferences.Editor receipt){receipt.putBoolean("selftest_interrupted",true).putString("selftest_owner_process","");}
    static void allowRetryAfterYield(SharedPreferences p,SharedPreferences.Editor e,String version,boolean full){
        // Do not invalidate a previously completed smoke when the full run yields.
        if(!full||!version.equals(p.getString("selftest_last_version_smoke","")))e.putString("selftest_attempted_version","");
        if(full)e.putString("selftest_attempted_full_version","");
    }
}
