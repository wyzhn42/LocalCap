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
        if (!prefs.getBoolean(CaptionSettings.AI_FILE_CORRECTION, false)) {
            return null;
        }
        String mode = prefs.getString(CaptionSettings.AI_CORRECTION_MODE, "online");
        if ("local".equals(mode)) {
            ModelPack llm = library.available(LocalLlmCorrector.QWEN3_LLM_ID);
            if (llm == null) return null;
            try {
                Path dir = library.prepare(llm);
                return LocalLlmCorrector.open(dir);
            } catch (IOException | RuntimeException | LinkageError ignored) {
                return null;
            }
        }
        return openOnline(context, prefs);
    }

    public static SubtitleCorrector openForLive(Context context) {
        SharedPreferences prefs = CaptionSettings.preferences(context);
        if (!prefs.getBoolean(CaptionSettings.AI_LIVE_CORRECTION, false)) {
            return null;
        }
        if ("local".equals(prefs.getString(CaptionSettings.AI_CORRECTION_MODE, "online"))) {
            ModelLibrary library = new ModelLibrary(context.getApplicationContext());
            ModelPack llm = library.available(LocalLlmCorrector.QWEN3_LLM_ID);
            if (llm == null) return null;
            try {
                return LocalLlmCorrector.open(library.prepare(llm));
            } catch (IOException | RuntimeException | LinkageError ignored) {
                return null;
            }
        }
        return openOnline(context, prefs);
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
        ModelLibrary library = new ModelLibrary(context.getApplicationContext());
        ModelPack llm = library.available(LocalLlmCorrector.QWEN3_LLM_ID);
        if (llm == null) {
            throw new IOException(context.getString(R.string.ai_test_local_not_installed));
        }
        if (!LocalLlmCorrector.isRuntimeAvailable()) {
            throw new IOException(context.getString(R.string.ai_test_local_runtime_missing));
        }
        Path dir = library.prepare(llm);
        return LocalLlmCorrector.open(dir);
    }

    private static SubtitleCorrector openOnline(Context context, SharedPreferences prefs) {
        String url = prefs.getString(CaptionSettings.AI_API_BASE_URL, "");
        if (url == null || url.isBlank()) {
            return null;
        }
        String key = org.offlinecaptions.settings.SecretStore.readApiKey(context);
        String model = prefs.getString(CaptionSettings.AI_API_MODEL, "");
        String customHeaders = prefs.getString(CaptionSettings.AI_API_CUSTOM_HEADERS, "");
        String extraBody = prefs.getString(CaptionSettings.AI_API_EXTRA_BODY, "");
        return new OnlineLlmCorrector(url, key, model, customHeaders, extraBody);
    }
}
