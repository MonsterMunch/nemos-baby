package ie.dory.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;

/** Only a user-confirmed synthetic microphone attempt records a source-free receipt. */
final class GuidedMicReceipt {
    static final String PHRASE="blue river seven";
    private GuidedMicReceipt(){}
    static boolean matches(String recognized){
        if(recognized==null)return false;
        String normalized=recognized.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]"," ").replaceAll("\\s+"," ").trim();
        return normalized.equals(PHRASE)||normalized.equals("blue river 7");
    }
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("orak-guided-mic-acceptance",Context.MODE_PRIVATE);}
    static boolean save(Context c,String version,boolean passed){return prefs(c).edit().putString("version",version).putBoolean("passed",passed).putLong("time",System.currentTimeMillis()).commit();}
    static Boolean result(Context c,String version){SharedPreferences p=prefs(c);return version.equals(p.getString("version",""))&&p.contains("passed")?p.getBoolean("passed",false):null;}
}
