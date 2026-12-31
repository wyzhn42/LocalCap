package org.offlinecaptions.ai;

import static org.junit.Assert.assertEquals;

import android.content.SharedPreferences;

import org.junit.Test;
import org.offlinecaptions.settings.CaptionSettings;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class SubtitleCorrectorFactoryTest {
    @Test
    public void mergedExportIsPreservedEvenWhenLegacyDisplayModeIsTarget() {
        Map<String, Object> data = new HashMap<>();
        data.put(CaptionSettings.AI_FILE_TRANSLATE, true);
        data.put(CaptionSettings.TRANSLATE_DISPLAY_MODE, SubtitleLanguages.MODE_TARGET);
        data.put(CaptionSettings.FILE_EXPORT_LANGUAGE, SubtitleLanguages.EXPORT_MERGED);
        assertEquals(SubtitleLanguages.EXPORT_MERGED,
                SubtitleCorrectorFactory.resolveExportLanguage(new FakePrefs(data)));
    }

    @Test
    public void exportLanguageDefaultsToSourceWhenTranslationIsOff() {
        Map<String, Object> data = new HashMap<>();
        data.put(CaptionSettings.AI_FILE_TRANSLATE, false);
        data.put(CaptionSettings.FILE_EXPORT_LANGUAGE, SubtitleLanguages.EXPORT_MERGED);
        assertEquals(SubtitleLanguages.EXPORT_SOURCE,
                SubtitleCorrectorFactory.resolveExportLanguage(new FakePrefs(data)));
    }

    @Test
    public void exportLanguageFallsBackToLegacyDisplayModeWhenUnset() {
        Map<String, Object> data = new HashMap<>();
        data.put(CaptionSettings.AI_FILE_TRANSLATE, true);
        data.put(CaptionSettings.TRANSLATE_DISPLAY_MODE, SubtitleLanguages.MODE_TARGET);
        assertEquals(SubtitleLanguages.EXPORT_TARGET,
                SubtitleCorrectorFactory.resolveExportLanguage(new FakePrefs(data)));
    }

    @Test
    public void fileLlmConfiguredFollowsActiveProfileInList() {
        org.junit.Assert.assertFalse(SubtitleCorrectorFactory.isFileLlmConfigured(
                id -> true, new FakePrefs(new HashMap<>())));

        LlmProfile online = LlmProfile.online("online:1", "API", "https://api.example.com/v1", "gpt-4o", "", "none", "h");
        LlmProfile local = LlmProfile.localQwen3();
        String json = LlmProfileStore.encodeJson(java.util.List.of(online, local));

        Map<String, Object> onlineActive = new HashMap<>();
        onlineActive.put(CaptionSettings.AI_LLM_PROFILES, json);
        onlineActive.put(CaptionSettings.AI_ACTIVE_LLM_ID, "online:1");
        org.junit.Assert.assertTrue(SubtitleCorrectorFactory.isFileLlmConfigured(
                id -> false, new FakePrefs(onlineActive)));

        Map<String, Object> localActive = new HashMap<>();
        localActive.put(CaptionSettings.AI_LLM_PROFILES, json);
        localActive.put(CaptionSettings.AI_ACTIVE_LLM_ID, LlmProfile.LOCAL_QWEN3_ID);
        org.junit.Assert.assertFalse(SubtitleCorrectorFactory.isFileLlmConfigured(
                id -> false, new FakePrefs(localActive)));
        org.junit.Assert.assertTrue(SubtitleCorrectorFactory.isFileLlmConfigured(
                LlmProfile.LOCAL_QWEN3_ID.equals("local:" + org.offlinecaptions.recognition.models.LocalLlmCorrector.QWEN3_LLM_ID)
                        ? org.offlinecaptions.recognition.models.LocalLlmCorrector.QWEN3_LLM_ID::equals
                        : id -> false,
                new FakePrefs(localActive)));
    }

    @Test
    public void targetLanguagesFallbackToLegacyAndResolveIndependently() {
        FakePrefs empty = new FakePrefs(new HashMap<>());
        assertEquals("Simplified Chinese", SubtitleCorrectorFactory.resolveTargetLanguage(empty, false));
        assertEquals("Simplified Chinese", SubtitleCorrectorFactory.resolveTargetLanguage(empty, true));

        Map<String, Object> legacyOnly = new HashMap<>();
        legacyOnly.put(CaptionSettings.TRANSLATE_TARGET_LANG, "Japanese");
        FakePrefs legacyPrefs = new FakePrefs(legacyOnly);
        assertEquals("Japanese", SubtitleCorrectorFactory.resolveTargetLanguage(legacyPrefs, false));
        assertEquals("Japanese", SubtitleCorrectorFactory.resolveTargetLanguage(legacyPrefs, true));

        Map<String, Object> scoped = new HashMap<>();
        scoped.put(CaptionSettings.TRANSLATE_TARGET_LANG, "Japanese");
        scoped.put(CaptionSettings.AI_LIVE_TARGET_LANG, "Korean");
        scoped.put(CaptionSettings.AI_FILE_TARGET_LANG, "French");
        FakePrefs scopedPrefs = new FakePrefs(scoped);
        assertEquals("Korean", SubtitleCorrectorFactory.resolveTargetLanguage(scopedPrefs, false));
        assertEquals("French", SubtitleCorrectorFactory.resolveTargetLanguage(scopedPrefs, true));

        Map<String, Object> liveOnlyScoped = new HashMap<>();
        liveOnlyScoped.put(CaptionSettings.TRANSLATE_TARGET_LANG, "Japanese");
        liveOnlyScoped.put(CaptionSettings.AI_LIVE_TARGET_LANG, "German");
        FakePrefs partialPrefs = new FakePrefs(liveOnlyScoped);
        assertEquals("German", SubtitleCorrectorFactory.resolveTargetLanguage(partialPrefs, false));
        assertEquals("Japanese", SubtitleCorrectorFactory.resolveTargetLanguage(partialPrefs, true));
    }

    private static final class FakePrefs implements SharedPreferences {
        private final Map<String, Object> values;

        FakePrefs(Map<String, Object> values) {
            this.values = values;
        }

        @Override public Map<String, ?> getAll() { return values; }
        @Override public String getString(String key, String defValue) {
            Object v = values.get(key);
            return v instanceof String s ? s : defValue;
        }
        @SuppressWarnings("unchecked")
        @Override public Set<String> getStringSet(String key, Set<String> defValues) {
            Object v = values.get(key);
            return v instanceof Set<?> s ? (Set<String>) s : defValues;
        }
        @Override public int getInt(String key, int defValue) {
            Object v = values.get(key);
            return v instanceof Integer i ? i : defValue;
        }
        @Override public long getLong(String key, long defValue) {
            Object v = values.get(key);
            return v instanceof Long l ? l : defValue;
        }
        @Override public float getFloat(String key, float defValue) {
            Object v = values.get(key);
            return v instanceof Float f ? f : defValue;
        }
        @Override public boolean getBoolean(String key, boolean defValue) {
            Object v = values.get(key);
            return v instanceof Boolean b ? b : defValue;
        }
        @Override public boolean contains(String key) { return values.containsKey(key); }
        @Override public Editor edit() { throw new UnsupportedOperationException(); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
    }
}
