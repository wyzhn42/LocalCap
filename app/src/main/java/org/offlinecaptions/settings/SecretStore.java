package org.offlinecaptions.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Encrypts sensitive credentials (such as online LLM API keys) with an Android Keystore
 * AES-256-GCM key before storing them in private SharedPreferences.
 */
public final class SecretStore {
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "ts_captions_ai_secret_v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;
    private static final String PREFS_NAME = "captions_secrets";
    private static final String ENC_API_KEY = "ai_api_key_enc";

    private SecretStore() {}

    public static void writeApiKey(Context context, String rawKey) {
        SharedPreferences legacy = CaptionSettings.preferences(context);
        if (legacy.contains(CaptionSettings.AI_API_KEY)) {
            legacy.edit().remove(CaptionSettings.AI_API_KEY).apply();
        }
        SharedPreferences secrets = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (rawKey == null || rawKey.trim().isEmpty()) {
            secrets.edit().remove(ENC_API_KEY).apply();
            return;
        }
        String encrypted = encrypt(rawKey.trim());
        secrets.edit().putString(ENC_API_KEY, encrypted).apply();
    }

    public static String readApiKey(Context context) {
        SharedPreferences legacy = CaptionSettings.preferences(context);
        String legacyPlain = legacy.getString(CaptionSettings.AI_API_KEY, "");
        if (legacyPlain != null && !legacyPlain.trim().isEmpty()) {
            // Migrate legacy plaintext key into Keystore-backed encrypted storage immediately.
            writeApiKey(context, legacyPlain);
            return legacyPlain.trim();
        }
        SharedPreferences secrets = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String encoded = secrets.getString(ENC_API_KEY, "");
        if (encoded == null || encoded.isEmpty()) {
            return "";
        }
        return decrypt(encoded);
    }

    private static SecretKey getOrCreateKey() throws GeneralSecurityException {
        try {
            KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
            keyStore.load(null);
            KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry secretEntry) {
                return secretEntry.getSecretKey();
            }
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
            KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build();
            generator.init(spec);
            return generator.generateKey();
        } catch (java.io.IOException error) {
            throw new GeneralSecurityException("Failed to load AndroidKeyStore", error);
        }
    }

    private static String encrypt(String plaintext) {
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            byte[] iv = cipher.getIV();
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(iv, Base64.NO_WRAP) + ":"
                    + Base64.encodeToString(ciphertext, Base64.NO_WRAP);
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Unable to encrypt secret with AndroidKeyStore", error);
        }
    }

    private static String decrypt(String encoded) {
        int sep = encoded.indexOf(':');
        if (sep <= 0 || sep >= encoded.length() - 1) {
            return "";
        }
        try {
            byte[] iv = Base64.decode(encoded.substring(0, sep), Base64.NO_WRAP);
            byte[] ciphertext = Base64.decode(encoded.substring(sep + 1), Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plain = cipher.doFinal(ciphertext);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ignored) {
            return "";
        }
    }
}
