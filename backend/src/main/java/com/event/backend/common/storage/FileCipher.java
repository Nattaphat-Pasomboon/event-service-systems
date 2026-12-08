package com.event.backend.common.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/** AES-256-GCM ผลลัพธ์คือ IV 12 byte ตามด้วย ciphertext และ tag */
@Component
public class FileCipher {

    private static final int KEY_BYTE = 32;
    private static final int IV_BYTE = 12;
    private static final int TAG_BIT = 128;

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public FileCipher(@Value("${app.file-encryption.key}") String base64Key) {
        byte[] decoded = Base64.getDecoder().decode(base64Key.trim());
        if (decoded.length != KEY_BYTE) {
            throw new IllegalStateException("FILE_ENCRYPTION_KEY ต้องเป็น base64 ของคีย์ 32 byte");
        }
        this.key = new SecretKeySpec(decoded, "AES");
    }

    /** objectKey ถูกผูกเข้ากับ tag ไฟล์ที่ถูกย้ายไปวางทับ object อื่นจะถอดรหัสไม่ผ่าน */
    public byte[] encrypt(byte[] plain, String objectKey) {
        byte[] iv = new byte[IV_BYTE];
        random.nextBytes(iv);
        try {
            byte[] sealed = cipher(Cipher.ENCRYPT_MODE, iv, objectKey).doFinal(plain);
            byte[] result = Arrays.copyOf(iv, IV_BYTE + sealed.length);
            System.arraycopy(sealed, 0, result, IV_BYTE, sealed.length);
            return result;
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Could not encrypt " + objectKey, failure);
        }
    }

    public byte[] decrypt(byte[] stored, String objectKey) throws GeneralSecurityException {
        if (stored.length < IV_BYTE + TAG_BIT / 8) {
            throw new GeneralSecurityException("content is too short to be encrypted");
        }
        return cipher(Cipher.DECRYPT_MODE, Arrays.copyOf(stored, IV_BYTE), objectKey)
                .doFinal(stored, IV_BYTE, stored.length - IV_BYTE);
    }

    private Cipher cipher(int mode, byte[] iv, String objectKey) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BIT, iv));
        cipher.updateAAD(objectKey.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
}
