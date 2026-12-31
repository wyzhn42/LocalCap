package org.offlinecaptions.settings;

import android.content.Context;
import android.content.SharedPreferences;

public final class CaptionSettings {
    public static final String MODEL_PACK = "model_pack";
    public static final String PAUSE_BASED_EXPORT = "pause_based_export";
    public static final String NEMOTRON_CPU_TUNING = "nemotron_live_cpu_tuning";
    public static final String SHOW_STOP = "overlay_show_stop";
    public static final String AUDIO_TRACK_PREFERENCE = "file_audio_track_preference";
    public static final String AI_CORRECTION_MODE = "ai_correction_mode";
    public static final String AI_LOCAL_ENGINE = "ai_local_engine";
    public static final String AI_ONLINE_ENGINE = "ai_online_engine";
    public static final String AI_API_BASE_URL = "ai_api_base_url";
    public static final String AI_API_KEY = "ai_api_key";
    public static final String AI_API_MODEL = "ai_api_model";
    public static final String AI_API_CUSTOM_HEADERS = "ai_api_custom_headers";
    public static final String AI_API_EXTRA_BODY = "ai_api_extra_body";
    public static final String AI_API_THINKING_SCHEME = "ai_api_thinking_scheme";
    public static final String AI_API_VERIFIED_HASH = "ai_api_verified_hash";
    public static final String AI_LLM_PROFILES = "ai_llm_profiles";
    public static final String AI_ACTIVE_LLM_ID = "ai_active_llm_id";
    public static final String AI_LIVE_CORRECTION = "ai_live_correction";
    public static final String AI_FILE_CORRECTION = "ai_file_correction";
    public static final String AI_LIVE_TRANSLATE = "ai_live_translate";
    public static final String AI_FILE_TRANSLATE = "ai_file_translate";
    public static final boolean DEFAULT_PAUSE_BASED_EXPORT = true;
    public static final boolean DEFAULT_AI_FILE_CORRECTION = true;
    public static final String TRANSLATE_TARGET_LANG = "translate_target_lang";
    public static final String TRANSLATE_DISPLAY_MODE = "translate_display_mode";
    public static final String AI_LIVE_TARGET_LANG = "ai_live_target_lang";
    public static final String AI_LIVE_BILINGUAL = "ai_live_bilingual";
    public static final String AI_LIVE_DISPLAY_MODE = "ai_live_display_mode";
    public static final String AI_FILE_TARGET_LANG = "ai_file_target_lang";
    public static final String AI_FILE_BILINGUAL = "ai_file_bilingual";
    public static final String AI_FILE_DISPLAY_MODE = "ai_file_display_mode";
    public static final String FILE_EXPORT_LANGUAGE = "file_export_language";
    public static final String EXPORT_INCLUDE_INTRO = "export_include_intro";
    public static final boolean DEFAULT_EXPORT_INCLUDE_INTRO = true;
    public static final String LAST_UPDATE_CHECK_MS = "last_update_check_ms";

    public enum IntSetting {
        FONT_SIZE("font_size", 12, 34, 22),
        WIDTH("overlay_width_percent", 25, 100, 68),
        OPACITY("overlay_opacity_percent", 0, 100, 65),
        LINES("overlay_lines", 1, 4, 2);

        public final String key;
        public final int min;
        public final int max;
        private final int defaultValue;

        IntSetting(String key, int min, int max, int defaultValue) {
            this.key = key;
            this.min = min;
            this.max = max;
            this.defaultValue = defaultValue;
        }

        public int read(SharedPreferences preferences) {
            return Math.max(min, Math.min(max, preferences.getInt(key, defaultValue)));
        }
    }

    public record Appearance(int fontSize, int widthPercent, int opacityPercent,
                             int maxLines, boolean showStopButton) {}

    private CaptionSettings() {}

    public static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("captions", Context.MODE_PRIVATE);
    }

    public static Appearance appearance(SharedPreferences settings) {
        return new Appearance(IntSetting.FONT_SIZE.read(settings), IntSetting.WIDTH.read(settings),
                IntSetting.OPACITY.read(settings), IntSetting.LINES.read(settings),
                settings.getBoolean(SHOW_STOP, false));
    }

    public static boolean isAppearanceKey(String key) {
        if (SHOW_STOP.equals(key)) {
            return true;
        }
        for (IntSetting setting : IntSetting.values()) {
            if (setting.key.equals(key)) {
                return true;
            }
        }
        return false;
    }
}
