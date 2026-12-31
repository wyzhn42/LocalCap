package org.offlinecaptions.ai;

import android.content.Context;
import android.content.SharedPreferences;

import org.offlinecaptions.R;
import org.offlinecaptions.core.SubtitleCorrector;
import org.offlinecaptions.recognition.models.LocalLlmCorrector;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.settings.CaptionSettings;

import java.io.IOException;
import java.nio.file.Path;

/** Resolves the configured Online API or Local Qwen3-0.6B SubtitleCorrector. */
public final class SubtitleCorrectorFactory {
    private SubtitleCorrectorFactory() {}

    public static SubtitleCorrector openForFile(Context context, ModelLibrary library) {
        SharedPreferences prefs = CaptionSettings.preferences(context);
        return openForFile(context, library, isFileCorrectionEnabled(prefs), isFileTranslateEnabled(prefs));
    }

    public static SubtitleCorrector openForFile(Context context, ModelLibrary library,
                                                boolean allowCorrection, boolean forceTranslate) {
        SharedPreferences prefs = CaptionSettings.preferences(context);
        String mode = resolveDisplayMode(prefs, false);
        return openForFile(context, library, allowCorrection, forceTranslate,
                !SubtitleLanguages.MODE_TARGET.equals(mode));
    }

    /** Opens the file corrector with an explicit choice between merged bilingual and translation-only text. */
    public static SubtitleCorrector openForFile(Context context, ModelLibrary library,
                                                boolean allowCorrection, boolean forceTranslate,
                                                boolean bilingual) {
        SharedPreferences prefs = CaptionSettings.preferences(context);
        String target = forceTranslate ? resolveTargetLanguage(prefs, true) : "";
        return openForFile(context, library, allowCorrection, forceTranslate, bilingual, target);
    }

    /** Opens the file corrector with an explicit target language override (e.g. from a TaskSpec). */
    public static SubtitleCorrector openForFile(Context context, ModelLibrary library,
                                                boolean allowCorrection, boolean forceTranslate,
                                                boolean bilingual, String targetOverride) {
        SharedPreferences prefs = CaptionSettings.preferences(context);
        String target = forceTranslate
                ? ((targetOverride != null && !targetOverride.isBlank())
                ? targetOverride : resolveTargetLanguage(prefs, true))
                : "";
        SubtitleCorrector.Options options = new SubtitleCorrector.Options(
                allowCorrection,
                target,
                bilingual);
        if (!options.active()) {
            return null;
        }
        return openConfigured(context, prefs, library, options);
    }

    public static SubtitleCorrector openForLive(Context context) {
        SharedPreferences prefs = CaptionSettings.preferences(context);
        boolean enabled = isLiveTranslateEnabled(prefs);
        String target = enabled ? resolveTargetLanguage(prefs, false) : "";
        String mode = resolveDisplayMode(prefs, true);
        boolean bilingual = !SubtitleLanguages.MODE_TARGET.equals(mode);
        SubtitleCorrector.Options options = new SubtitleCorrector.Options(
                prefs.getBoolean(CaptionSettings.AI_LIVE_CORRECTION, false),
                target,
                bilingual);
        if (!options.active()) {
            return null;
        }
        return openConfigured(context, prefs, new ModelLibrary(context.getApplicationContext()), options);
    }

    public static boolean isFileCorrectionEnabled(SharedPreferences prefs) {
        return prefs.getBoolean(CaptionSettings.AI_FILE_CORRECTION, CaptionSettings.DEFAULT_AI_FILE_CORRECTION);
    }

    public static boolean isLlmAvailable(Context context, SharedPreferences prefs) {
        return isFileLlmConfigured(context, prefs);
    }

    public static boolean isLlmAvailable(ModelLibrary library, SharedPreferences prefs) {
        return isFileLlmConfigured(library, prefs);
    }

    public static boolean isFileLlmConfigured(Context context, SharedPreferences prefs) {
        return isFileLlmConfigured(new ModelLibrary(context.getApplicationContext()), prefs);
    }

    public static boolean isFileLlmConfigured(ModelLibrary library, SharedPreferences prefs) {
        return isFileLlmConfigured(pluginId -> library.available(pluginId) != null, prefs);
    }

    static boolean isFileLlmConfigured(java.util.function.Predicate<String> localPluginAvailable,
                                       SharedPreferences prefs) {
        LlmProfile active = LlmProfileStore.activeProfile(prefs);
        if (active == null) {
            return false;
        }
        if (active.isLocal()) {
            return localPluginAvailable.test(active.localPluginId());
        }
        return !active.baseUrl().isBlank();
    }

    public static boolean isLiveTranslateEnabled(SharedPreferences prefs) {
        if (prefs.contains(CaptionSettings.AI_LIVE_TRANSLATE)) {
            return prefs.getBoolean(CaptionSettings.AI_LIVE_TRANSLATE, false);
        }
        return !prefs.getString(CaptionSettings.AI_LIVE_TARGET_LANG, "").isBlank();
    }

    public static boolean isFileTranslateEnabled(SharedPreferences prefs) {
        if (prefs.contains(CaptionSettings.AI_FILE_TRANSLATE)) {
            return prefs.getBoolean(CaptionSettings.AI_FILE_TRANSLATE, false);
        }
        return !prefs.getString(CaptionSettings.AI_FILE_TARGET_LANG, "").isBlank();
    }

    /**
     * Export language for file subtitles. Without translation, only the source language is exported.
     */
    public static String resolveExportLanguage(SharedPreferences prefs) {
        if (!isFileTranslateEnabled(prefs)) return SubtitleLanguages.EXPORT_SOURCE;
        return switch (prefs.getString(CaptionSettings.FILE_EXPORT_LANGUAGE, "")) {
            case SubtitleLanguages.EXPORT_SOURCE -> SubtitleLanguages.EXPORT_SOURCE;
            case SubtitleLanguages.EXPORT_TARGET -> SubtitleLanguages.EXPORT_TARGET;
            case SubtitleLanguages.EXPORT_BOTH -> SubtitleLanguages.EXPORT_BOTH;
            case SubtitleLanguages.EXPORT_MERGED -> SubtitleLanguages.EXPORT_MERGED;
            // Keep the layout chosen with the former display mode until the user picks an export language.
            default -> SubtitleLanguages.MODE_TARGET.equals(resolveDisplayMode(prefs, false))
                    ? SubtitleLanguages.EXPORT_TARGET : SubtitleLanguages.EXPORT_MERGED;
        };
    }

    public static String resolveTargetLanguage(SharedPreferences prefs, boolean isFile) {
        String scoped = prefs.getString(isFile
                ? CaptionSettings.AI_FILE_TARGET_LANG : CaptionSettings.AI_LIVE_TARGET_LANG, "");
        if (!scoped.isBlank()) return scoped;
        String legacyGlobal = prefs.getString(CaptionSettings.TRANSLATE_TARGET_LANG, "");
        if (!legacyGlobal.isBlank()) return legacyGlobal;
        return "Simplified Chinese";
    }

    public static String resolveDisplayMode(SharedPreferences prefs, boolean isLive) {
        String global = prefs.getString(CaptionSettings.TRANSLATE_DISPLAY_MODE, "");
        if (!global.isBlank()) {
            if (!isLive && SubtitleLanguages.MODE_SPLIT.equals(global)) {
                return SubtitleLanguages.MODE_BILINGUAL;
            }
            return global;
        }
        return isLive
                ? prefs.getString(CaptionSettings.AI_LIVE_DISPLAY_MODE, SubtitleLanguages.MODE_SPLIT)
                : prefs.getString(CaptionSettings.AI_FILE_DISPLAY_MODE, SubtitleLanguages.MODE_BILINGUAL);
    }

    private static SubtitleCorrector openConfigured(Context context, SharedPreferences prefs,
                                                    ModelLibrary library, SubtitleCorrector.Options options) {
        LlmProfile active = LlmProfileStore.activeProfile(context, prefs);
        if (active == null) {
            return null;
        }
        if (active.isLocal()) {
            ModelPack llm = library.available(active.localPluginId());
            if (llm == null) return null;
            try {
                return LocalLlmCorrector.open(library.prepare(llm), options);
            } catch (IOException | RuntimeException | LinkageError error) {
                android.util.Log.w("LocalCapFiles", "Failed to open local LLM", error);
                return null;
            }
        }
        return openOnline(context, active, options);
    }

    public static OnlineLlmCorrector openOnlineForTest(Context context, String url, String key, String model,
                                                       String customHeaders, String extraBody, String sessionId)
            throws IOException {
        if (url == null || url.isBlank()) {
            throw new IOException(context.getString(R.string.ai_test_online_no_url));
        }
        return new OnlineLlmCorrector(url, key, model, customHeaders, extraBody, sessionId);
    }

    public static LocalLlmCorrector openLocalForTest(Context context) throws IOException {
        return openLocalForTest(context, LocalLlmCorrector.QWEN3_LLM_ID);
    }

    public static LocalLlmCorrector openLocalForTest(Context context, String pluginId) throws IOException {
        ModelLibrary library = new ModelLibrary(context.getApplicationContext());
        String resolvedId = (pluginId == null || pluginId.isBlank()) ? LocalLlmCorrector.QWEN3_LLM_ID : pluginId;
        ModelPack llm = library.available(resolvedId);
        if (llm == null) {
            throw new IOException(context.getString(R.string.ai_test_local_not_installed));
        }
        if (!LocalLlmCorrector.isRuntimeAvailable()) {
            throw new IOException(context.getString(R.string.ai_test_local_runtime_missing));
        }
        Path dir = library.prepare(llm);
        return LocalLlmCorrector.open(dir);
    }

    private static SubtitleCorrector openOnline(Context context, LlmProfile profile,
                                                SubtitleCorrector.Options options) {
        String url = profile.baseUrl();
        if (url.isBlank()) {
            return null;
        }
        String key = LlmProfileStore.readApiKey(context, profile);
        String model = profile.model();
        String customHeaders = LlmProfileStore.readCustomHeaders(context, profile);
        String extraBody = profile.extraBody();
        ThinkingDisableScheme thinkingScheme = ThinkingDisableScheme.fromId(profile.thinkingSchemeId());
        return new OnlineLlmCorrector(url, key, model, customHeaders, extraBody,
                AiRequestOptions.newSessionId(), options, thinkingScheme);
    }
}
