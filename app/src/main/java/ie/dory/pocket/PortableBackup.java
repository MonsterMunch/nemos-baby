package ie.dory.pocket;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.json.*;

/** Portable password-encrypted, authenticated backup. Never writes plaintext files. */
final class PortableBackup {
    private static final byte[] MAGIC="NEMOBK01".getBytes(StandardCharsets.US_ASCII);
    private static final int LIMIT=32*1024*1024, ITERATIONS=600000;
    private static SecretKeySpec key(char[] password,byte[] salt)throws Exception{
        PBEKeySpec spec=new PBEKeySpec(password,salt,ITERATIONS,256);
        byte[] bytes=null;try{bytes=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();return new SecretKeySpec(bytes,"AES");}
        finally{spec.clearPassword();if(bytes!=null)Arrays.fill(bytes,(byte)0);}
    }
    static void write(OutputStream out,JSONObject data,char[] password)throws Exception{
        byte[] plain=data.toString().getBytes(StandardCharsets.UTF_8);
        try{
            if(plain.length>LIMIT)throw new IOException("Backup exceeds 32 MB; remove large chats or screenshots first");
            SecureRandom rng=new SecureRandom();byte[] salt=new byte[16],iv=new byte[12];rng.nextBytes(salt);rng.nextBytes(iv);
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(password,salt),new GCMParameterSpec(128,iv));c.updateAAD(MAGIC);c.updateAAD(salt);
            byte[] encrypted=c.doFinal(plain);out.write(MAGIC);out.write(salt);out.write(iv);out.write(encrypted);out.flush();
        }finally{Arrays.fill(plain,(byte)0);}
    }
    static JSONObject read(InputStream in,char[] password)throws Exception{
        ByteArrayOutputStream all=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(all.size()+n>LIMIT+64)throw new IOException("Backup too large");all.write(buf,0,n);}
        byte[] bytes=all.toByteArray();if(bytes.length<52||!Arrays.equals(MAGIC,Arrays.copyOfRange(bytes,0,8)))throw new IOException("Not an ORAK backup");
        byte[] salt=Arrays.copyOfRange(bytes,8,24),iv=Arrays.copyOfRange(bytes,24,36);
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(password,salt),new GCMParameterSpec(128,iv));c.updateAAD(MAGIC);c.updateAAD(salt);
        byte[] plain=c.doFinal(bytes,36,bytes.length-36);
        try{JSONObject data=new JSONObject(new String(plain,StandardCharsets.UTF_8));if(data.getInt("version")!=1&&data.getInt("version")!=2)throw new IOException("Unsupported backup version");return data;}
        finally{Arrays.fill(plain,(byte)0);}
    }
}
