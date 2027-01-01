package ie.dory.pocket;

import android.content.SharedPreferences;

/** A full run includes smoke. A foreground yield must not consume an automatic run. */
final class SelfTestSchedule {
    private SelfTestSchedule(){}
    static boolean smokeDue(SharedPreferences p,String version,boolean ready){
        return ready&&p.getBoolean("auto_selftest",true)&&!version.equals(p.getString("selftest_attempted_version",p.getString("selftest_version","")));
    }
    static boolean fullDue(SharedPreferences p,String version,boolean ready,boolean charging,boolean emptyDraft){
        return ready&&charging&&emptyDraft&&p.getBoolean("auto_selftest",true)&&p.getBoolean("auto_full_selftest",true)&&!version.equals(p.getString("selftest_attempted_full_version",""));
    }
    static boolean begin(SharedPreferences p,String version,boolean full){
        SharedPreferences.Editor e=p.edit().putString("selftest_attempted_version",version).putBoolean("selftest_interrupted",true).putString("selftest_mode",full?"Full regression":"Smoke").putString("selftest_partial","");
        if(full)e.putString("selftest_attempted_full_version",version);
        return e.commit();
    }
    static void allowRetryAfterYield(SharedPreferences.Editor e,boolean full){
        // Full cancellation also leaves smoke incomplete if full was the initial run.
        e.putString("selftest_attempted_version","");
        if(full)e.putString("selftest_attempted_full_version","");
    }
}
