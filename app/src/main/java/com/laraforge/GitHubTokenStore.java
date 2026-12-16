package com.laraforge;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Stores the GitHub fine-grained token encrypted with a key held by Android Keystore. */
final class GitHubTokenStore {
    private static final String PREFS = "laraforge_secure";
    private static final String TOKEN = "github_token_ciphertext";
    private static final String ALIAS = "laraforge_github_token_v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    private GitHubTokenStore() {}

    static void save(Context context,String token) throws Exception {
        if(token==null||token.trim().isEmpty())throw new IllegalArgumentException("Enter a GitHub token.");
        SecretKey key=getOrCreateKey();
        Cipher cipher=Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE,key);
        byte[] encrypted=cipher.doFinal(token.trim().getBytes("UTF-8"));
        byte[] iv=cipher.getIV();
        byte[] payload=new byte[iv.length+encrypted.length];
        System.arraycopy(iv,0,payload,0,iv.length);
        System.arraycopy(encrypted,0,payload,iv.length,encrypted.length);
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit()
            .putString(TOKEN,Base64.encodeToString(payload,Base64.NO_WRAP)).apply();
    }

    static String read(Context context) throws Exception {
        String value=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getString(TOKEN,null);
        if(value==null||value.isEmpty())return null;
        byte[] payload=Base64.decode(value,Base64.NO_WRAP);
        if(payload.length<=12)throw new IllegalStateException("Stored GitHub token is invalid.");
        byte[] iv=new byte[12];
        byte[] encrypted=new byte[payload.length-12];
        System.arraycopy(payload,0,iv,0,12);
        System.arraycopy(payload,12,encrypted,0,encrypted.length);
        Cipher cipher=Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE,getOrCreateKey(),new GCMParameterSpec(128,iv));
        return new String(cipher.doFinal(encrypted),"UTF-8");
    }

    static void clear(Context context) {
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().remove(TOKEN).apply();
        try {
            KeyStore store=KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if(store.containsAlias(ALIAS))store.deleteEntry(ALIAS);
        } catch(Exception ignored) {}
    }

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if(store.containsAlias(ALIAS)) {
            return (SecretKey)store.getKey(ALIAS,null);
        }
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build());
        return generator.generateKey();
    }
}
