package com.chronolock.engine.util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

@Component
public class EncryptionUtil {

    private static final String ALGORITHM = "AES";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int KEY_LENGTH_BYTES = 32; // 256-bit key
    private static final int IV_LENGTH_BYTES = 12;  // Standard GCM nonce
    private static final int TAG_LENGTH_BITS = 128; // 16-byte tamper seal

    private final SecretKey secretKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public EncryptionUtil(@Value("${chronolock.crypto.secret-key}") String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalStateException("Missing property: chronolock.crypto.secret-key");
        }

        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("chronolock.crypto.secret-key must be valid Base64", e);
        }

        if (keyBytes.length != KEY_LENGTH_BYTES) {
            throw new IllegalStateException(
                    "AES-256 requires a 32-byte key (got " + keyBytes.length + " bytes)"
            );
        }

        this.secretKey = new SecretKeySpec(keyBytes, ALGORITHM);
    }

    // Locks bytes in RAM -> returns [12-byte IV][ciphertext + 16-byte tag]
    public byte[] encrypt(byte[] plainBytes) {
        if (plainBytes == null || plainBytes.length == 0) {
            throw new IllegalArgumentException("Input data to encrypt cannot be empty");
        }

        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));

            byte[] cipherTextWithTag = cipher.doFinal(plainBytes);

            return ByteBuffer.allocate(iv.length + cipherTextWithTag.length)
                    .put(iv)
                    .put(cipherTextWithTag)
                    .array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to encrypt exam payload", e);
        }
    }

    // Unlocks bytes strictly in RAM -> throws SecurityException if file was altered
    public byte[] decrypt(byte[] encryptedPayload) {
        int minLength = IV_LENGTH_BYTES + (TAG_LENGTH_BITS / 8);
        if (encryptedPayload == null || encryptedPayload.length < minLength) {
            throw new IllegalArgumentException("Encrypted payload is invalid or corrupted");
        }

        try {
            ByteBuffer buffer = ByteBuffer.wrap(encryptedPayload);

            byte[] iv = new byte[IV_LENGTH_BYTES];
            buffer.get(iv);

            byte[] cipherTextWithTag = new byte[buffer.remaining()];
            buffer.get(cipherTextWithTag);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));

            return cipher.doFinal(cipherTextWithTag);
        } catch (AEADBadTagException e) {
            throw new SecurityException("Integrity check failed: file was tampered with or wrong key used", e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to decrypt exam payload", e);
        }
    }
}