package ie.dory.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import org.json.JSONObject;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.UUID;

/** Real signed-update gate and isolated encrypted continuity receipt. No user records copied. */
final class UpdateEvidence {
    private static final String PREFS="orak-update-acceptance-v1";
    static boolean matches(String installedPackage,long installedCode,Signature[] installedSigners,
                           String candidatePackage,long candidateCode,Signature[] candidateSigners,long expectedCode){
        return installedPackage!=null&&installedPackage.equals(candidatePackage)&&candidateCode==expectedCode
            &&candidateCode>installedCode&&installedSigners!=null&&installedSigners.length>0
            &&candidateSigners!=null&&Arrays.equals(installedSigners,candidateSigners);
    }
    /** An older cached GitHub response must not replace a known newer release. */
    static boolean nonRegressing(long candidate,long known,long queued){return candidate>0&&candidate>=Math.max(known,queued);}
    static boolean fresh(long verifiedAt,long now,long expected,long latest,boolean checking){
        return !checking&&verifiedAt>=0&&now>=verifiedAt&&now-verifiedAt<=60000&&expected>0&&expected==latest;
    }
    /** Revalidate after background archive inspection, before granting Android installer access. */
    static boolean stillCurrent(long verifiedJob,long verifiedCode,long currentJob,long currentCode,long latestCode){
        return verifiedJob>=0&&verifiedCode>0&&verifiedJob==currentJob&&verifiedCode==currentCode&&latestCode<=verifiedCode;
    }
    static boolean valid(PackageInfo installed,PackageInfo candidate,long expected){
        return installed!=null&&candidate!=null&&installed.signingInfo!=null&&candidate.signingInfo!=null
            &&matches(installed.packageName,installed.getLongVersionCode(),installed.signingInfo.getApkContentsSigners(),
                candidate.packageName,candidate.getLongVersionCode(),candidate.signingInfo.getApkContentsSigners(),expected);
    }
    /** Read actual Android archive metadata before granting any installer access. */
    static PackageInfo inspectCandidate(Context context,java.io.File archive,PackageInfo installed,long expected){
        PackageInfo candidate;
        try{candidate=context.getPackageManager().getPackageArchiveInfo(archive.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);}
        catch(RuntimeException invalid){throw new SecurityException("Update archive could not be verified");}
        if(!valid(installed,candidate,expected))throw new SecurityException("Update signature or version does not match");
        return candidate;
    }
    static String signerDigest(PackageInfo info)throws Exception{
        if(info==null||info.signingInfo==null)throw new IOException("No APK signer");
        Signature[] signers=info.signingInfo.getApkContentsSigners();if(signers==null||signers.length==0)throw new IOException("No APK signer");
        MessageDigest hash=MessageDigest.getInstance("SHA-256");for(Signature signer:signers)hash.update(signer.toByteArray());
        return android.util.Base64.encodeToString(hash.digest(),android.util.Base64.NO_WRAP);
    }
    static SharedPreferences receipt(Context context){return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
    static void prepare(Context context,PackageInfo installed,PackageInfo candidate)throws Exception{
        if(!valid(installed,candidate,candidate.getLongVersionCode()))throw new IOException("Invalid update acceptance candidate");
        SharedPreferences prefs=receipt(context);ChatVault vault=ChatVault.updateAcceptance(context);vault.initialize();
        String id=UUID.randomUUID().toString(),previous=prefs.getString("probe","");
        JSONObject marker=new JSONObject().put("id",id).put("title","ORAK synthetic update probe").put("marker","offline-qa").put("version",installed.getLongVersionCode());
        vault.save(marker,true);
        DefectReporter reporter=new DefectReporter(context);
        if(!prefs.edit().putString("probe",id).putLong("before",installed.getLongVersionCode()).putLong("expected",candidate.getLongVersionCode())
            .putString("package",installed.packageName).putString("signer",signerDigest(installed)).putBoolean("credential",reporter.configured())
            .putBoolean("credentialReadable",reporter.credentialReadable()).putBoolean("enabled",reporter.enabled()).commit())
            throw new IOException("Update acceptance receipt not saved");
        if(!previous.isEmpty()&&!previous.equals(id))try{vault.delete(previous);}catch(Exception ignored){}
    }
    static PackageInfo installed(Context context)throws Exception{
        return context.getPackageManager().getPackageInfo(context.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
    }
    static boolean exactUpgrade(Context context,PackageInfo installed){
        SharedPreferences prefs=receipt(context);return !prefs.getString("probe","").isEmpty()
            &&installed.getLongVersionCode()>prefs.getLong("before",Long.MAX_VALUE)
            &&installed.getLongVersionCode()==prefs.getLong("expected",-1);
    }
    static boolean identityPreserved(Context context,PackageInfo installed)throws Exception{
        SharedPreferences prefs=receipt(context);return installed.packageName.equals(prefs.getString("package",""))
            &&signerDigest(installed).equals(prefs.getString("signer",""));
    }
    static boolean vaultPreserved(Context context)throws Exception{
        SharedPreferences prefs=receipt(context);String id=prefs.getString("probe","");
        ChatVault vault=ChatVault.updateAcceptance(context);JSONObject row=vault.read(id);
        return row!=null&&vault.active().equals(id)&&"offline-qa".equals(row.optString("marker"))
            &&row.optLong("version",-1)==prefs.getLong("before",-2);
    }
}
