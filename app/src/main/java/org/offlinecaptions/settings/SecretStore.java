package org.offlinecaptions.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.ProviderException;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Encrypts sensitive credentials (such as online LLM API keys and custom headers) with an
 * Android Keystore AES-256-GCM key before storing them in private SharedPreferences.
 */
public final class SecretStore {
    private static final String TAG = "LocalCapSecrets";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "ts_captions_ai_secret_v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;
    private static final String PREFS_NAME = "captions_secrets";
    private static final String ENC_API_KEY = "ai_api_key_enc";
    private static final String ENC_CUSTOM_HEADERS = "ai_custom_headers_enc";
    private static final String PROFILE_KEY_PREFIX = "ai_profile_key_";
    private static final String PROFILE_HEADERS_PREFIX = "ai_profile_headers_";
    private static final Object KEYSTORE_LOCK = new Object();

    private SecretStore() {}

    public static boolean writeApiKey(Context context, String rawKey) {
        return writeSecret(context, CaptionSettings.AI_API_KEY, ENC_API_KEY, rawKey);
    }

    public static String readApiKey(Context context) {
        return readSecret(context, CaptionSettings.AI_API_KEY, ENC_API_KEY);
    }

    public static boolean writeCustomHeaders(Context context, String rawHeaders) {
        return writeSecret(context, CaptionSettings.AI_API_CUSTOM_HEADERS, ENC_CUSTOM_HEADERS, rawHeaders);
    }

    public static String readCustomHeaders(Context context) {
        return readSecret(context, CaptionSettings.AI_API_CUSTOM_HEADERS, ENC_CUSTOM_HEADERS);
    }

    public static boolean writeProfileApiKey(Context context, String profileId, String rawKey) {
        if (profileId == null || profileId.isBlank()) {
            return false;
        }
        return writeEncOnly(context, PROFILE_KEY_PREFIX + profileId, rawKey);
    }

    public static String readProfileApiKey(Context context, String profileId) {
        if (profileId == null || profileId.isBlank()) {
            return "";
        }
        return readEncOnly(context, PROFILE_KEY_PREFIX + profileId);
    }

    public static boolean writeProfileCustomHeaders(Context context, String profileId, String rawHeaders) {
        if (profileId == null || profileId.isBlank()) {
            return false;
        }
        return writeEncOnly(context, PROFILE_HEADERS_PREFIX + profileId, rawHeaders);
    }

    public static String readProfileCustomHeaders(Context context, String profileId) {
        if (profileId == null || profileId.isBlank()) {
            return "";
        }
        return readEncOnly(context, PROFILE_HEADERS_PREFIX + profileId);
    }

    public static void deleteProfileSecrets(Context context, String profileId) {
        if (profileId == null || profileId.isBlank()) {
            return;
        }
        SharedPreferences secrets = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        secrets.edit()
                .remove(PROFILE_KEY_PREFIX + profileId)
                .remove(PROFILE_HEADERS_PREFIX + profileId)
                .commit();
    }

    private static boolean writeEncOnly(Context context, String encKey, String rawValue) {
        SharedPreferences secrets = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (rawValue == null || rawValue.trim().isEmpty()) {
            return secrets.edit().remove(encKey).commit();
        }
        String encrypted = encrypt(rawValue.trim());
        if (encrypted == null) {
            return false;
        }
        return secrets.edit().putString(encKey, encrypted).commit();
    }

    private static String readEncOnly(Context context, String encKey) {
        SharedPreferences secrets = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String encoded = secrets.getString(encKey, "");
        if (encoded == null || encoded.isEmpty()) {
            return "";
        }
        return decrypt(encoded);
    }

    private static boolean writeSecret(Context context, String legacyKey, String encKey, String rawValue) {
        SharedPreferences legacy = CaptionSettings.preferences(context);
        SharedPreferences secrets = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (rawValue == null || rawValue.trim().isEmpty()) {
            boolean cleared = secrets.edit().remove(encKey).commit();
            if (legacy.contains(legacyKey)) {
                legacy.edit().remove(legacyKey).commit();
            }
            return cleared;
        }
        String encrypted = encrypt(rawValue.trim());
        if (encrypted == null) {
            return false;
        }
        if (!secrets.edit().putString(encKey, encrypted).commit()) {
            return false;
        }
        if (legacy.contains(legacyKey)) {
            legacy.edit().remove(legacyKey).commit();
        }
        return true;
    }

    private static String readSecret(Context context, String legacyKey, String encKey) {
        SharedPreferences legacy = CaptionSettings.preferences(context);
        String legacyPlain = legacy.getString(legacyKey, "");
        if (legacyPlain != null && !legacyPlain.trim().isEmpty()) {
            // Migrate legacy plaintext value into Keystore-backed storage without losing it if Keystore fails.
            writeSecret(context, legacyKey, encKey, legacyPlain);
            return legacyPlain.trim();
        }
        SharedPreferences secrets = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String encoded = secrets.getString(encKey, "");
        if (encoded == null || encoded.isEmpty()) {
            return "";
        }
        return decrypt(encoded);
    }

    private static SecretKey getExistingKey() throws GeneralSecurityException {
        synchronized (KEYSTORE_LOCK) {
            try {
                KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
                keyStore.load(null);
                KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
                if (entry instanceof KeyStore.SecretKeyEntry secretEntry) {
                    return secretEntry.getSecretKey();
                }
                return null;
            } catch (java.io.IOException error) {
                throw new GeneralSecurityException("Failed to load AndroidKeyStore", error);
            }
        }
    }

    private static SecretKey getOrCreateKey() throws GeneralSecurityException {
        synchronized (KEYSTORE_LOCK) {
            SecretKey existing = getExistingKey();
            if (existing != null) {
                return existing;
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
        } catch (GeneralSecurityException | ProviderException | IllegalArgumentException error) {
            Log.w(TAG, "Unable to encrypt secret with AndroidKeyStore", error);
            return null;
        }
    }

    private static String decrypt(String encoded) {
        int sep = encoded.indexOf(':');
        if (sep <= 0 || sep >= encoded.length() - 1) {
            return "";
        }
        try {
            SecretKey key = getExistingKey();
            if (key == null) {
                return "";
            }
            byte[] iv = Base64.decode(encoded.substring(0, sep), Base64.NO_WRAP);
            byte[] ciphertext = Base64.decode(encoded.substring(sep + 1), Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plain = cipher.doFinal(ciphertext);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | ProviderException | IllegalArgumentException error) {
            Log.w(TAG, "Unable to decrypt secret with AndroidKeyStore", error);
            return "";
        }
    }
}
