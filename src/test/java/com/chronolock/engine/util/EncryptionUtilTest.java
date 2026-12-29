package com.chronolock.engine.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EncryptionUtilTest {

    private static final SecureRandom RANDOM = new SecureRandom();

    private static String randomBase64Key(int lengthBytes) {
        byte[] key = new byte[lengthBytes];
        RANDOM.nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }

    @Test
    void encryptDecryptRoundTripRestoresOriginalBytes() {
        EncryptionUtil util = new EncryptionUtil(randomBase64Key(32));
        byte[] original = "%PDF-1.7 test exam content".getBytes(StandardCharsets.UTF_8);

        byte[] encrypted = util.encrypt(original);
        byte[] decrypted = util.decrypt(encrypted);

        assertArrayEquals(original, decrypted);
    }

    @Test
    void encryptingSameInputTwiceProducesDifferentCiphertext() {
        EncryptionUtil util = new EncryptionUtil(randomBase64Key(32));
        byte[] original = "%PDF-1.7 identical payload".getBytes(StandardCharsets.UTF_8);

        byte[] first = util.encrypt(original);
        byte[] second = util.encrypt(original);

        assertFalse(Arrays.equals(first, second));
        assertArrayEquals(original, util.decrypt(first));
        assertArrayEquals(original, util.decrypt(second));
    }

    @Test
    void tamperedCiphertextIsRejected() {
        EncryptionUtil util = new EncryptionUtil(randomBase64Key(32));
        byte[] original = "%PDF-1.7 tamper check".getBytes(StandardCharsets.UTF_8);

        byte[] encrypted = util.encrypt(original);
        encrypted[encrypted.length - 1] ^= 0x01;

        assertThrows(SecurityException.class, () -> util.decrypt(encrypted));
    }

    @Test
    void decryptingWithWrongKeyIsRejected() {
        EncryptionUtil encryptingUtil = new EncryptionUtil(randomBase64Key(32));
        EncryptionUtil wrongKeyUtil = new EncryptionUtil(randomBase64Key(32));
        byte[] original = "%PDF-1.7 wrong key check".getBytes(StandardCharsets.UTF_8);

        byte[] encrypted = encryptingUtil.encrypt(original);

        assertThrows(SecurityException.class, () -> wrongKeyUtil.decrypt(encrypted));
    }

    @Test
    void non32ByteKeyIsRejected() {
        IllegalStateException shortKey = assertThrows(
                IllegalStateException.class,
                () -> new EncryptionUtil(randomBase64Key(16))
        );
        assertTrue(shortKey.getMessage().contains("32-byte"));

        IllegalStateException longKey = assertThrows(
                IllegalStateException.class,
                () -> new EncryptionUtil(randomBase64Key(33))
        );
        assertTrue(longKey.getMessage().contains("32-byte"));
    }
}
