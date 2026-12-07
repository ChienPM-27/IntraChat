package vn.intrachat.auth;
import java.security.*;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
final class PasswordHasher {
    private static final SecureRandom RANDOM=new SecureRandom();
    static String hash(String password){
        byte[] salt=new byte[16];RANDOM.nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt)+":"+Base64.getEncoder().encodeToString(derive(password,salt));
    }
    static boolean verify(String password,String hash){
        String[] parts=hash.split(":");
        return MessageDigest.isEqual(Base64.getDecoder().decode(parts[1]),derive(password,Base64.getDecoder().decode(parts[0])));
    }
    private static byte[] derive(String password,byte[] salt){
        PBEKeySpec spec=new PBEKeySpec(password.toCharArray(),salt,120000,256);
        try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}
        catch(GeneralSecurityException e){throw new IllegalStateException(e);}
        finally{spec.clearPassword();}
    }
}
