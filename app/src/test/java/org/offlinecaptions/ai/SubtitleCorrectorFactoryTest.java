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
