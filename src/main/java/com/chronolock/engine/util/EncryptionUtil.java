package com.chronolock.engine.util;

import org.springframework.stereotype.Component;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.Key;

@Component
public class EncryptionUtil{
    private static final String SECRET_KEY = "ChronoLockEngineSuperSecretKey26";
    public void encrypt(File inputFile, File outpuFile) throws Exception{
         doCrypto(Cipher.ENCRYPT_MODE, inputFile, outpuFile);
    }
    public void decrypt(File inputFile,File outputFile) throws Exception{
         doCrypto(Cipher.DECRYPT_MODE, inputFile, outputFile);
    }
    private void doCrypto(int cipherMode, File inputFile, File outputFile) throws Exception{
        Key secretKey = new SecretKeySpec(SECRET_KEY.getBytes(), "AES");
        Cipher cipher = Cipher.getInstance("AES");
        cipher.init(cipherMode, secretKey);
        try(FileInputStream inputStream = new FileInputStream(inputFile);
            FileOutputStream outputStream = new FileOutputStream(outputFile)){
             byte[] inputBytes = new byte[(int) inputFile.length()];
             inputStream.read(inputBytes);
             byte[] outputBytes = cipher.doFinal(inputBytes);
             outputStream.write(outputBytes);
        }
    }
}