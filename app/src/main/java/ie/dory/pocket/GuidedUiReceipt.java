package ie.dory.pocket;

import android.content.Context;
import android.content.SharedPreferences;

/** Opt-in real screen navigation result; stores only screen flags and timings, never view text. */
final class GuidedUiReceipt {
    static final int LIBRARY=1,MEETINGS=2,GRAPH=4,ALL=7;
    private GuidedUiReceipt(){}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("orak-guided-ui-acceptance",Context.MODE_PRIVATE);}
    static boolean arm(Context c,String version){return prefs(c).edit().clear().putString("version",version).putLong("until",System.currentTimeMillis()+15*60*1000L).commit();}
    static boolean observe(Context c,String version,int screen,boolean success){
        SharedPreferences p=prefs(c);if(!version.equals(p.getString("version",""))||p.getLong("until",0)<System.currentTimeMillis())return false;
        int seen=p.getInt("seen",0)|screen,failed=p.getInt("failed",0);
        failed=success?failed&~screen:failed|screen;
        boolean complete=seen==ALL||failed!=0;
        if(!p.edit().putInt("seen",seen).putInt("failed",failed).putLong("time",System.currentTimeMillis()).commit())return false;
        return complete;
    }
    static Boolean result(Context c,String version){
        SharedPreferences p=prefs(c);if(!version.equals(p.getString("version","")))return null;
        if(p.getInt("failed",0)!=0)return false;
        return p.getInt("seen",0)==ALL?Boolean.TRUE:null;
    }
}
