package org.offlinecaptions.ai;

import android.content.Context;
import android.content.SharedPreferences;

import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.SecretStore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Stores and migrates multiple saved language model profiles in SharedPreferences.
 *
 * <p>Uses a pure-Java JSON codec (without {@code org.json}) so JVM unit tests run without extra
 * dependencies or Android stubs.
 */
public final class LlmProfileStore {
    public static final String LEGACY_ONLINE_ID = "online:legacy";

    private LlmProfileStore() {}

    public static List<LlmProfile> loadProfiles(SharedPreferences prefs) {
        if (prefs.contains(CaptionSettings.AI_LLM_PROFILES)) {
            return decodeJson(prefs.getString(CaptionSettings.AI_LLM_PROFILES, ""));
        }
        return readLegacyProfiles(prefs);
    }

    public static String activeProfileId(SharedPreferences prefs, List<LlmProfile> profiles) {
        if (profiles == null || profiles.isEmpty()) {
            return "";
        }
        if (prefs.contains(CaptionSettings.AI_LLM_PROFILES)) {
            String stored = prefs.getString(CaptionSettings.AI_ACTIVE_LLM_ID, "");
            if (stored != null && !stored.isBlank() && containsId(profiles, stored)) {
                return stored;
            }
            return profiles.get(0).id();
        }
        String legacyMode = prefs.getString(CaptionSettings.AI_CORRECTION_MODE, "online");
        if ("local".equals(legacyMode) && containsId(profiles, LlmProfile.LOCAL_QWEN3_ID)) {
            return LlmProfile.LOCAL_QWEN3_ID;
        }
        if (containsId(profiles, LEGACY_ONLINE_ID)) {
            return LEGACY_ONLINE_ID;
        }
        return profiles.get(0).id();
    }

    public static LlmProfile activeProfile(SharedPreferences prefs) {
        List<LlmProfile> profiles = loadProfiles(prefs);
        String activeId = activeProfileId(prefs, profiles);
        if (activeId.isEmpty()) {
            return null;
        }
        for (LlmProfile profile : profiles) {
            if (activeId.equals(profile.id())) {
                return profile;
            }
        }
        return null;
    }

    public static LlmProfile activeProfile(Context context, SharedPreferences prefs) {
        ensureMigrated(context, prefs);
        return activeProfile(prefs);
    }

    public static boolean hasProfile(SharedPreferences prefs, String profileId) {
        if (profileId == null || profileId.isBlank()) {
            return false;
        }
        return containsId(loadProfiles(prefs), profileId);
    }

    public static void ensureMigrated(Context context, SharedPreferences prefs) {
        if (prefs.contains(CaptionSettings.AI_LLM_PROFILES)) {
            return;
        }
        List<LlmProfile> migrated = readLegacyProfiles(prefs);
        String activeId = activeProfileId(prefs, migrated);
        if (context != null && containsId(migrated, LEGACY_ONLINE_ID)) {
            String legacyKey = SecretStore.readApiKey(context);
            if (!legacyKey.isEmpty() && SecretStore.readProfileApiKey(context, LEGACY_ONLINE_ID).isEmpty()) {
                SecretStore.writeProfileApiKey(context, LEGACY_ONLINE_ID, legacyKey);
            }
            String legacyHeaders = SecretStore.readCustomHeaders(context);
            if (!legacyHeaders.isEmpty()
                    && SecretStore.readProfileCustomHeaders(context, LEGACY_ONLINE_ID).isEmpty()) {
                SecretStore.writeProfileCustomHeaders(context, LEGACY_ONLINE_ID, legacyHeaders);
            }
        }
        persist(prefs, migrated, activeId);
    }

    public static void saveProfile(Context context, SharedPreferences prefs, LlmProfile profile, boolean select) {
        if (profile == null || profile.id().isEmpty()) {
            return;
        }
        ensureMigrated(context, prefs);
        List<LlmProfile> profiles = new ArrayList<>(loadProfiles(prefs));
        String currentActive = activeProfileId(prefs, profiles);
        boolean replaced = false;
        for (int i = 0; i < profiles.size(); i++) {
            if (profile.id().equals(profiles.get(i).id())) {
                profiles.set(i, profile);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            profiles.add(profile);
        }
        String nextActive = (select || currentActive.isEmpty() || !containsId(profiles, currentActive))
                ? profile.id() : currentActive;
        persist(prefs, profiles, nextActive);
    }

    public static void setActiveProfile(Context context, SharedPreferences prefs, String profileId) {
        if (profileId == null || profileId.isBlank()) {
            return;
        }
        ensureMigrated(context, prefs);
        List<LlmProfile> profiles = loadProfiles(prefs);
        if (!containsId(profiles, profileId)) {
            return;
        }
        persist(prefs, profiles, profileId);
    }

    public static void deleteProfile(Context context, SharedPreferences prefs, String profileId) {
        if (profileId == null || profileId.isBlank()) {
            return;
        }
        ensureMigrated(context, prefs);
        List<LlmProfile> profiles = new ArrayList<>(loadProfiles(prefs));
        String currentActive = activeProfileId(prefs, profiles);
        boolean removed = profiles.removeIf(p -> profileId.equals(p.id()));
        if (!removed) {
            return;
        }
        if (context != null) {
            SecretStore.deleteProfileSecrets(context, profileId);
            if (LEGACY_ONLINE_ID.equals(profileId)) {
                SecretStore.writeApiKey(context, "");
                SecretStore.writeCustomHeaders(context, "");
            }
        }
        String nextActive;
        if (profiles.isEmpty()) {
            nextActive = "";
        } else if (profileId.equals(currentActive) || !containsId(profiles, currentActive)) {
            nextActive = profiles.get(0).id();
        } else {
            nextActive = currentActive;
        }
        persist(prefs, profiles, nextActive);
    }

    public static String readApiKey(Context context, LlmProfile profile) {
        if (profile == null || profile.isLocal()) {
            return "";
        }
        String key = SecretStore.readProfileApiKey(context, profile.id());
        if (key.isEmpty() && LEGACY_ONLINE_ID.equals(profile.id())) {
            return SecretStore.readApiKey(context);
        }
        return key;
    }

    public static String readCustomHeaders(Context context, LlmProfile profile) {
        if (profile == null || profile.isLocal()) {
            return "";
        }
        String headers = SecretStore.readProfileCustomHeaders(context, profile.id());
        if (headers.isEmpty() && LEGACY_ONLINE_ID.equals(profile.id())) {
            return SecretStore.readCustomHeaders(context);
        }
        return headers;
    }

    public static String encodeJson(List<LlmProfile> profiles) {
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        if (profiles != null) {
            boolean first = true;
            for (LlmProfile p : profiles) {
                if (p == null || p.id().isEmpty()) continue;
                if (!first) sb.append(',');
                first = false;
                sb.append('{');
                appendField(sb, "id", p.id(), true);
                appendField(sb, "kind", p.kind().id(), false);
                appendField(sb, "name", p.name(), false);
                appendField(sb, "localPluginId", p.localPluginId(), false);
                appendField(sb, "baseUrl", p.baseUrl(), false);
                appendField(sb, "model", p.model(), false);
                appendField(sb, "extraBody", p.extraBody(), false);
                appendField(sb, "thinkingSchemeId", p.thinkingSchemeId(), false);
                appendField(sb, "verifiedHash", p.verifiedHash(), false);
                sb.append('}');
            }
        }
        sb.append(']');
        return sb.toString();
    }

    public static List<LlmProfile> decodeJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonParser parser = new JsonParser(json);
            List<LlmProfile> parsed = parser.parseProfileArray();
            if (parsed.isEmpty()) {
                return List.of();
            }
            List<LlmProfile> result = new ArrayList<>();
            Set<String> seen = new LinkedHashSet<>();
            for (LlmProfile profile : parsed) {
                if (profile.id().isEmpty() || !seen.add(profile.id())) {
                    continue;
                }
                result.add(profile);
            }
            return result;
        } catch (IllegalArgumentException ignored) {
            return List.of();
        }
    }

    private static List<LlmProfile> readLegacyProfiles(SharedPreferences prefs) {
        List<LlmProfile> result = new ArrayList<>();
        String legacyUrl = prefs.getString(CaptionSettings.AI_API_BASE_URL, "");
        if (legacyUrl != null && !legacyUrl.isBlank()) {
            result.add(LlmProfile.online(
                    LEGACY_ONLINE_ID,
                    "",
                    legacyUrl,
                    prefs.getString(CaptionSettings.AI_API_MODEL, ""),
                    prefs.getString(CaptionSettings.AI_API_EXTRA_BODY, ""),
                    prefs.getString(CaptionSettings.AI_API_THINKING_SCHEME, ""),
                    prefs.getString(CaptionSettings.AI_API_VERIFIED_HASH, "")));
        }
        if ("local".equals(prefs.getString(CaptionSettings.AI_CORRECTION_MODE, "online"))) {
            result.add(LlmProfile.localQwen3());
        }
        return result;
    }

    private static void persist(SharedPreferences prefs, List<LlmProfile> profiles, String activeId) {
        String legacyMode = "online";
        for (LlmProfile profile : profiles) {
            if (activeId.equals(profile.id())) {
                legacyMode = profile.kind().id();
                break;
            }
        }
        prefs.edit()
                .putString(CaptionSettings.AI_LLM_PROFILES, encodeJson(profiles))
                .putString(CaptionSettings.AI_ACTIVE_LLM_ID, activeId)
                .putString(CaptionSettings.AI_CORRECTION_MODE, legacyMode)
                .apply();
    }

    private static boolean containsId(List<LlmProfile> profiles, String id) {
        for (LlmProfile profile : profiles) {
            if (id.equals(profile.id())) {
                return true;
            }
        }
        return false;
    }

    private static void appendField(StringBuilder sb, String key, String value, boolean first) {
        if (!first) sb.append(',');
        appendJsonString(sb, key);
        sb.append(':');
        appendJsonString(sb, value == null ? "" : value);
    }

    private static void appendJsonString(StringBuilder sb, String value) {
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }

    /** Minimal strict JSON parser dedicated to profile array deserialization. */
    private static final class JsonParser {
        private final String src;
        private int pos;

        JsonParser(String src) {
            this.src = src;
        }

        List<LlmProfile> parseProfileArray() {
            skipWhitespace();
            expect('[');
            skipWhitespace();
            List<LlmProfile> list = new ArrayList<>();
            if (peek() == ']') {
                pos++;
                skipWhitespace();
                if (pos != src.length()) throw new IllegalArgumentException("Trailing characters");
                return list;
            }
            while (true) {
                skipWhitespace();
                list.add(parseProfileObject());
                skipWhitespace();
                char next = peek();
                if (next == ',') {
                    pos++;
                } else if (next == ']') {
                    pos++;
                    break;
                } else {
                    throw new IllegalArgumentException("Expected ',' or ']'");
                }
            }
            skipWhitespace();
            if (pos != src.length()) throw new IllegalArgumentException("Trailing characters");
            return list;
        }

        private LlmProfile parseProfileObject() {
            expect('{');
            skipWhitespace();
            Map<String, String> fields = new LinkedHashMap<>();
            if (peek() == '}') {
                pos++;
                return toProfile(fields);
            }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                skipWhitespace();
                if (peek() == '"') {
                    fields.put(key, parseString());
                } else {
                    skipValue();
                }
                skipWhitespace();
                char next = peek();
                if (next == ',') {
                    pos++;
                } else if (next == '}') {
                    pos++;
                    break;
                } else {
                    throw new IllegalArgumentException("Expected ',' or '}'");
                }
            }
            return toProfile(fields);
        }

        private LlmProfile toProfile(Map<String, String> fields) {
            return new LlmProfile(
                    fields.getOrDefault("id", ""),
                    LlmProfile.Kind.fromId(fields.getOrDefault("kind", "online")),
                    fields.getOrDefault("name", ""),
                    fields.getOrDefault("localPluginId", ""),
                    fields.getOrDefault("baseUrl", ""),
                    fields.getOrDefault("model", ""),
                    fields.getOrDefault("extraBody", ""),
                    fields.getOrDefault("thinkingSchemeId", ""),
                    fields.getOrDefault("verifiedHash", ""));
        }

        private String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (pos < src.length()) {
                char c = src.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (pos >= src.length()) throw new IllegalArgumentException("Unterminated escape");
                    char esc = src.charAt(pos++);
                    switch (esc) {
                        case '"' -> sb.append('"');
                        case '\\' -> sb.append('\\');
                        case '/' -> sb.append('/');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (pos + 4 > src.length()) throw new IllegalArgumentException("Invalid unicode escape");
                            String hex = src.substring(pos, pos + 4);
                            try {
                                sb.append((char) Integer.parseInt(hex, 16));
                            } catch (NumberFormatException e) {
                                throw new IllegalArgumentException("Invalid unicode hex", e);
                            }
                            pos += 4;
                        }
                        default -> throw new IllegalArgumentException("Unknown escape sequence");
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated string");
        }

        private void skipValue() {
            char c = peek();
            if (c == '"') {
                parseString();
            } else if (c == '{') {
                pos++;
                int depth = 1;
                while (pos < src.length() && depth > 0) {
                    char ch = src.charAt(pos);
                    if (ch == '"') {
                        parseString();
                    } else {
                        if (ch == '{') depth++;
                        else if (ch == '}') depth--;
                        pos++;
                    }
                }
                if (depth != 0) throw new IllegalArgumentException("Unterminated object");
            } else if (c == '[') {
                pos++;
                int depth = 1;
                while (pos < src.length() && depth > 0) {
                    char ch = src.charAt(pos);
                    if (ch == '"') {
                        parseString();
                    } else {
                        if (ch == '[') depth++;
                        else if (ch == ']') depth--;
                        pos++;
                    }
                }
                if (depth != 0) throw new IllegalArgumentException("Unterminated array");
            } else {
                int start = pos;
                while (pos < src.length()) {
                    char ch = src.charAt(pos);
                    if (ch == ',' || ch == '}' || ch == ']' || Character.isWhitespace(ch)) break;
                    pos++;
                }
                if (pos == start) throw new IllegalArgumentException("Empty JSON value");
            }
        }

        private void skipWhitespace() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
                pos++;
            }
        }

        private char peek() {
            if (pos >= src.length()) {
                throw new IllegalArgumentException("Unexpected end of JSON");
            }
            return src.charAt(pos);
        }

        private void expect(char expected) {
            if (peek() != expected) {
                throw new IllegalArgumentException("Expected '" + expected + "'");
            }
            pos++;
        }
    }
}
