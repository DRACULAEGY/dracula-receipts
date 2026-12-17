package tech.bogomolov.incomingsmsgateway;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The password-protected backup file.
 *
 * The password is typed on the phone and used right here: it is stretched with
 * PBKDF2 and the file is sealed with AES-GCM. It is never written to a file, never
 * logged, never kept in memory beyond the call, and never sent anywhere. If he
 * forgets it, the only recovery is him typing it again, so the file is his alone.
 */
public final class BackupCrypto {

    private static final byte[] MAGIC = new byte[]{'D', 'R', 'B', '1'};
    private static final int SALT_BYTES = 16;
    private static final int IV_BYTES = 12;
    private static final int ITERATIONS = 120000;
    private static final int KEY_BITS = 256;

    private BackupCrypto() {
    }

    public static boolean looksEncrypted(byte[] data) {
        if (data == null || data.length < MAGIC.length) {
            return false;
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (data[i] != MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    /** Seals the payload. Throws when the password is empty or the crypto fails. */
    public static byte[] seal(byte[] payload, String password) throws Exception {
        if (password == null || password.length() < 4) {
            throw new IllegalArgumentException("short password");
        }
        byte[] salt = new byte[SALT_BYTES];
        byte[] iv = new byte[IV_BYTES];
        SecureRandom random = new SecureRandom();
        random.nextBytes(salt);
        random.nextBytes(iv);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), new GCMParameterSpec(128, iv));
        byte[] sealed = cipher.doFinal(payload);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(MAGIC);
        out.write(salt);
        out.write(iv);
        out.write(sealed);
        return out.toByteArray();
    }

    /** Opens a sealed payload. Throws when the password is wrong or the file is damaged. */
    public static byte[] open(byte[] sealed, String password) throws Exception {
        if (!looksEncrypted(sealed) || password == null || password.isEmpty()) {
            throw new IllegalArgumentException("not a sealed backup");
        }
        int offset = MAGIC.length;
        byte[] salt = new byte[SALT_BYTES];
        byte[] iv = new byte[IV_BYTES];
        System.arraycopy(sealed, offset, salt, 0, SALT_BYTES);
        offset += SALT_BYTES;
        System.arraycopy(sealed, offset, iv, 0, IV_BYTES);
        offset += IV_BYTES;
        byte[] body = new byte[sealed.length - offset];
        System.arraycopy(sealed, offset, body, 0, body.length);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(password, salt), new GCMParameterSpec(128, iv));
        return cipher.doFinal(body);
    }

    private static SecretKeySpec key(String password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS);
        SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
        byte[] raw = factory.generateSecret(spec).getEncoded();
        return new SecretKeySpec(raw, "AES");
    }

    public static byte[] utf8(String value) {
        return value.getBytes(Charset.forName("UTF-8"));
    }

    public static String text(byte[] value) {
        return new String(value, Charset.forName("UTF-8"));
    }
}
