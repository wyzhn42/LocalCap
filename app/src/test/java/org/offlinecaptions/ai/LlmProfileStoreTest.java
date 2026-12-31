package org.offlinecaptions.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.junit.Test;
import org.offlinecaptions.recognition.models.LocalLlmCorrector;
import org.offlinecaptions.settings.CaptionSettings;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class LlmProfileStoreTest {
    @Test
    public void jsonRoundTripPreservesUnicodeAndEscapedExtraBody() {
        LlmProfile local = LlmProfile.localQwen3();
        LlmProfile onlineA = LlmProfile.online(
                "online:a",
                "工作账号 \"主力\"",
                "https://api.example.com/v1",
                "gpt-4o-mini",
                "{\"enable_thinking\":false,\"note\":\"line1\\nline2\\\\end\"}",
                "enable_thinking",
                "abc123");
        LlmProfile onlineB = LlmProfile.online(
                "online:b",
                "",
                "http://127.0.0.1:11434/api/chat",
                "qwen3:8b",
                "",
                "none",
                "def456");

        String json = LlmProfileStore.encodeJson(List.of(local, onlineA, onlineB));
        List<LlmProfile> decoded = LlmProfileStore.decodeJson(json);

        assertEquals(3, decoded.size());
        assertEquals(local, decoded.get(0));
        assertEquals(onlineA, decoded.get(1));
        assertEquals(onlineB, decoded.get(2));
        assertTrue(LlmProfileStore.decodeJson("{not-valid-json").isEmpty());
        assertTrue(LlmProfileStore.decodeJson("[{\"id\":\"x\"}] trailing").isEmpty());
        assertTrue(LlmProfileStore.decodeJson("").isEmpty());
    }

    @Test
    public void legacyMigrationHandlesAllLegacyCombinations() {
        MutablePrefs empty = new MutablePrefs();
        assertTrue(LlmProfileStore.loadProfiles(empty).isEmpty());
        assertNull(LlmProfileStore.activeProfile(empty));

        MutablePrefs onlineOnly = new MutablePrefs();
        onlineOnly.put(CaptionSettings.AI_API_BASE_URL, "https://api.openai.com/v1");
        onlineOnly.put(CaptionSettings.AI_API_MODEL, "gpt-4o-mini");
        onlineOnly.put(CaptionSettings.AI_CORRECTION_MODE, "online");
        List<LlmProfile> onlineList = LlmProfileStore.loadProfiles(onlineOnly);
        assertEquals(1, onlineList.size());
        assertEquals(LlmProfileStore.LEGACY_ONLINE_ID, onlineList.get(0).id());
        assertEquals(LlmProfileStore.LEGACY_ONLINE_ID,
                LlmProfileStore.activeProfileId(onlineOnly, onlineList));

        MutablePrefs localOnly = new MutablePrefs();
        localOnly.put(CaptionSettings.AI_CORRECTION_MODE, "local");
        List<LlmProfile> localList = LlmProfileStore.loadProfiles(localOnly);
        assertEquals(1, localList.size());
        assertTrue(localList.get(0).isLocal());
        assertEquals(LlmProfile.LOCAL_QWEN3_ID,
                LlmProfileStore.activeProfileId(localOnly, localList));

        MutablePrefs both = new MutablePrefs();
        both.put(CaptionSettings.AI_API_BASE_URL, "https://openrouter.ai/api/v1");
        both.put(CaptionSettings.AI_API_MODEL, "qwen/qwen-plus");
        both.put(CaptionSettings.AI_CORRECTION_MODE, "local");
        List<LlmProfile> bothList = LlmProfileStore.loadProfiles(both);
        assertEquals(2, bothList.size());
        assertEquals(LlmProfile.LOCAL_QWEN3_ID, LlmProfileStore.activeProfileId(both, bothList));

        LlmProfileStore.ensureMigrated(null, both);
        assertTrue(both.contains(CaptionSettings.AI_LLM_PROFILES));
        assertEquals(LlmProfile.LOCAL_QWEN3_ID, both.getString(CaptionSettings.AI_ACTIVE_LLM_ID, ""));
    }

    @Test
    public void crudOperationsAddSelectEditAndDeleteProperly() {
        MutablePrefs prefs = new MutablePrefs();
        LlmProfile local = LlmProfile.localQwen3();
        LlmProfile online1 = LlmProfile.online("online:1", "Primary", "https://api.a.com/v1", "model-a", "", "none", "h1");
        LlmProfile online2 = LlmProfile.online("online:2", "Backup", "https://api.b.com/v1", "model-b", "", "none", "h2");

        LlmProfileStore.saveProfile(null, prefs, online1, true);
        LlmProfileStore.saveProfile(null, prefs, online2, false);
        LlmProfileStore.saveProfile(null, prefs, local, false);

        assertEquals(3, LlmProfileStore.loadProfiles(prefs).size());
        assertEquals("online:1", LlmProfileStore.activeProfile(prefs).id());

        LlmProfileStore.setActiveProfile(null, prefs, local.id());
        assertEquals(LocalLlmCorrector.QWEN3_LLM_ID, LlmProfileStore.activeProfile(prefs).localPluginId());
        assertEquals("local", prefs.getString(CaptionSettings.AI_CORRECTION_MODE, ""));

        LlmProfile edited = LlmProfile.online("online:1", "Renamed", "https://api.a.com/v1", "model-a2", "", "none", "h3");
        LlmProfileStore.saveProfile(null, prefs, edited, false);
        assertEquals(3, LlmProfileStore.loadProfiles(prefs).size());
        assertEquals(local.id(), LlmProfileStore.activeProfile(prefs).id());
        assertEquals("Renamed", LlmProfileStore.loadProfiles(prefs).get(0).name());

        LlmProfileStore.deleteProfile(null, prefs, "online:2");
        assertEquals(2, LlmProfileStore.loadProfiles(prefs).size());
        assertEquals(local.id(), LlmProfileStore.activeProfile(prefs).id());

        LlmProfileStore.deleteProfile(null, prefs, local.id());
        assertEquals(1, LlmProfileStore.loadProfiles(prefs).size());
        assertEquals("online:1", LlmProfileStore.activeProfile(prefs).id());
        assertEquals("online", prefs.getString(CaptionSettings.AI_CORRECTION_MODE, ""));

        LlmProfileStore.deleteProfile(null, prefs, "online:1");
        assertTrue(LlmProfileStore.loadProfiles(prefs).isEmpty());
        assertNull(LlmProfileStore.activeProfile(prefs));
        assertFalse(LlmProfileStore.hasProfile(prefs, "online:1"));
    }

    @Test
    public void displayTitleAndHostSummaryFormatCleanly() {
        assertEquals("Qwen3 0.6B", LlmProfile.localQwen3().displayTitle("Qwen3 0.6B"));
        LlmProfile named = LlmProfile.online("online:1", "Office API", "https://api.example.com:443/v1", "gpt-4o", "", "", "");
        assertEquals("Office API", named.displayTitle("Qwen3 0.6B"));
        assertEquals("api.example.com", named.onlineSubtitle());

        LlmProfile unnamed = LlmProfile.online("online:2", "", "http://127.0.0.1:11434/v1", "", "", "", "");
        assertEquals("127.0.0.1:11434", unnamed.displayTitle("Qwen3 0.6B"));
        assertEquals("127.0.0.1:11434", unnamed.onlineSubtitle());

        LlmProfile withModel = LlmProfile.online("online:3", "", "https://api.deepseek.com/v1", "deepseek-chat", "", "", "");
        assertEquals("deepseek-chat", withModel.displayTitle("Qwen3 0.6B"));
        assertEquals("api.deepseek.com", withModel.onlineSubtitle());
        assertNotNull(LlmProfile.newOnlineId());
    }

    private static final class MutablePrefs implements SharedPreferences {
        private final Map<String, Object> values = new HashMap<>();

        void put(String key, Object value) {
            values.put(key, value);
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

        @Override public Editor edit() {
            return new Editor() {
                private final Map<String, Object> pending = new HashMap<>();
                private final Map<String, Boolean> removed = new HashMap<>();
                private boolean clear;

                @Override public Editor putString(String key, String value) {
                    if (value == null) remove(key);
                    else { pending.put(key, value); removed.remove(key); }
                    return this;
                }
                @Override public Editor putStringSet(String key, Set<String> v) {
                    pending.put(key, v); removed.remove(key); return this;
                }
                @Override public Editor putInt(String key, int v) {
                    pending.put(key, v); removed.remove(key); return this;
                }
                @Override public Editor putLong(String key, long v) {
                    pending.put(key, v); removed.remove(key); return this;
                }
                @Override public Editor putFloat(String key, float v) {
                    pending.put(key, v); removed.remove(key); return this;
                }
                @Override public Editor putBoolean(String key, boolean v) {
                    pending.put(key, v); removed.remove(key); return this;
                }
                @Override public Editor remove(String key) {
                    pending.remove(key); removed.put(key, Boolean.TRUE); return this;
                }
                @Override public Editor clear() { clear = true; pending.clear(); return this; }
                @Override public boolean commit() { apply(); return true; }
                @Override public void apply() {
                    if (clear) values.clear();
                    for (String key : removed.keySet()) values.remove(key);
                    values.putAll(pending);
                }
            };
        }

        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
    }
}
