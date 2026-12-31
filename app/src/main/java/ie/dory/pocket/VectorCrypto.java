package ie.dory.pocket;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/** Vector blobs are authenticated/encrypted; a random data key is wrapped by Android Keystore. */
final class VectorCrypto {
    private static final String ALIAS="nemo.semantic.wrap.v1";
    private final SecretKeySpec data;
    VectorCrypto(Context context)throws Exception{this(context,false);}
    VectorCrypto(Context context,boolean qa)throws Exception{
        synchronized(VectorCrypto.class){
            String alias=qa?"orak.qa.semantic.wrap.v1":ALIAS;
            android.content.SharedPreferences prefs=context.getSharedPreferences(qa?"orak-qa-semantic":"semantic-model",0);
            KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);SecretKey wrap=(SecretKey)store.getKey(alias,null);
            String saved=prefs.getString("wrappedVectorKey","");
            if(wrap==null){if(!saved.isEmpty())throw new GeneralSecurityException("Semantic key lost; rebuild index");KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");g.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());wrap=g.generateKey();}
            byte[] raw;Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            if(saved.isEmpty()){raw=new byte[32];new SecureRandom().nextBytes(raw);cipher.init(Cipher.ENCRYPT_MODE,wrap);byte[] v=cipher.doFinal(raw);byte[] packet=new byte[12+v.length];System.arraycopy(cipher.getIV(),0,packet,0,12);System.arraycopy(v,0,packet,12,v.length);if(!prefs.edit().putString("wrappedVectorKey",Base64.encodeToString(packet,Base64.NO_WRAP)).commit()){Arrays.fill(raw,(byte)0);throw new GeneralSecurityException("Cannot save vector key");}}
            else{byte[] packet=Base64.decode(saved,Base64.NO_WRAP);cipher.init(Cipher.DECRYPT_MODE,wrap,new GCMParameterSpec(128,Arrays.copyOf(packet,12)));raw=cipher.doFinal(packet,12,packet.length-12);}
            try{data=new SecretKeySpec(raw,"AES");}finally{Arrays.fill(raw,(byte)0);}
        }
    }
    private byte[] aad(String id,int part){return ("minilm-v1:"+id+":"+part).getBytes(StandardCharsets.UTF_8);}
    byte[] encrypt(String id,int part,float[] vector)throws Exception{ByteBuffer bytes=ByteBuffer.allocate(vector.length*4).order(ByteOrder.LITTLE_ENDIAN);for(float v:vector)bytes.putFloat(v);byte[] iv=new byte[12];new SecureRandom().nextBytes(iv);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,data,new GCMParameterSpec(128,iv));c.updateAAD(aad(id,part));byte[] encrypted=c.doFinal(bytes.array());Arrays.fill(bytes.array(),(byte)0);ByteBuffer packet=ByteBuffer.allocate(iv.length+encrypted.length);return packet.put(iv).put(encrypted).array();}
    float[] decrypt(String id,int part,byte[] packet)throws Exception{if(packet.length!=SemanticEncoder.DIM*4+28)throw new GeneralSecurityException("Invalid vector length");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,data,new GCMParameterSpec(128,Arrays.copyOf(packet,12)));c.updateAAD(aad(id,part));byte[] plain=c.doFinal(packet,12,packet.length-12);try{ByteBuffer b=ByteBuffer.wrap(plain).order(ByteOrder.LITTLE_ENDIAN);float[] result=new float[SemanticEncoder.DIM];for(int i=0;i<result.length;i++)result[i]=b.getFloat();return result;}finally{Arrays.fill(plain,(byte)0);}}
    static synchronized void reset(Context c)throws Exception{reset(c,false);}
    static synchronized void reset(Context c,boolean qa)throws Exception{KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);store.deleteEntry(qa?"orak.qa.semantic.wrap.v1":ALIAS);if(!c.getSharedPreferences(qa?"orak-qa-semantic":"semantic-model",0).edit().remove("wrappedVectorKey").commit())throw new GeneralSecurityException("Vector key receipt failed");}
}
