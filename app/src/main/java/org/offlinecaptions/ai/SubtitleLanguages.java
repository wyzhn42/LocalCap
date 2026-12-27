package org.offlinecaptions.ai;

import android.content.Context;

import org.offlinecaptions.R;

/** Shared target language and display mode definitions for live and file subtitle translation. */
public final class SubtitleLanguages {
    public static final String MODE_TARGET = "target";
    public static final String MODE_BILINGUAL = "bilingual";
    public static final String MODE_SPLIT = "split";

    /** File export language choices: source only, translation only, two files, or merged lines. */
    public static final String EXPORT_SOURCE = "source";
    public static final String EXPORT_TARGET = "target";
    public static final String EXPORT_BOTH = "both";
    public static final String EXPORT_MERGED = "merged";

    public static final String[] CODES = {
            "",
            "Simplified Chinese",
            "Traditional Chinese",
            "English",
            "Japanese",
            "Korean",
            "French",
            "German",
            "Spanish"
    };

    private static final int[] LABEL_RES = {
            R.string.translate_off,
            R.string.lang_zh_cn,
            R.string.lang_zh_tw,
            R.string.lang_en,
            R.string.lang_ja,
            R.string.lang_ko,
            R.string.lang_fr,
            R.string.lang_de,
            R.string.lang_es
    };

    private SubtitleLanguages() {}

    public static String[] labels(Context context) {
        String[] result = new String[LABEL_RES.length];
        for (int i = 0; i < LABEL_RES.length; i++) {
            result[i] = context.getString(LABEL_RES[i]);
        }
        return result;
    }

    public static boolean isPreset(String code) {
        if (code == null || code.isBlank()) return false;
        for (int i = 1; i < CODES.length; i++) {
            if (CODES[i].equals(code)) return true;
        }
        return false;
    }

    public static int indexOf(String code) {
        if (code == null || code.isBlank()) return 0;
        for (int i = 0; i < CODES.length; i++) {
            if (CODES[i].equals(code)) return i;
        }
        return 0;
    }

    public static String label(Context context, String code) {
        if (code == null || code.isBlank()) {
            return context.getString(LABEL_RES[0]);
        }
        int idx = indexOf(code);
        if (idx > 0) {
            return context.getString(LABEL_RES[idx]);
        }
        return code.trim();
    }

    public static String[] liveModeValues() {
        return new String[] { MODE_TARGET, MODE_BILINGUAL, MODE_SPLIT };
    }

    public static String[] liveModeLabels(Context context) {
        return new String[] {
                context.getString(R.string.translate_mode_target),
                context.getString(R.string.translate_mode_bilingual),
                context.getString(R.string.translate_mode_split)
        };
    }

    public static String[] fileModeValues() {
        return new String[] { MODE_TARGET, MODE_BILINGUAL };
    }

    public static String[] fileModeLabels(Context context) {
        return new String[] {
                context.getString(R.string.translate_mode_target),
                context.getString(R.string.translate_mode_bilingual)
        };
    }

    public static String modeLabel(Context context, String mode) {
        if (MODE_SPLIT.equals(mode)) return context.getString(R.string.translate_mode_split);
        if (MODE_BILINGUAL.equals(mode)) return context.getString(R.string.translate_mode_bilingual);
        return context.getString(R.string.translate_mode_target);
    }

    public static int modeIndex(String[] values, String current) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) return i;
        }
        return 0;
    }

    public static String[] exportValues() {
        return new String[] { EXPORT_SOURCE, EXPORT_TARGET, EXPORT_BOTH, EXPORT_MERGED };
    }

    public static String[] exportLabels(Context context) {
        return new String[] {
                context.getString(R.string.export_lang_source),
                context.getString(R.string.export_lang_target),
                context.getString(R.string.export_lang_both),
                context.getString(R.string.export_lang_merged)
        };
    }

    public static String[] exportDetails(Context context) {
        return new String[] {
                context.getString(R.string.export_lang_source_detail),
                context.getString(R.string.export_lang_target_detail),
                context.getString(R.string.export_lang_both_detail),
                context.getString(R.string.export_lang_merged_detail)
        };
    }

    public static String exportLabel(Context context, String value) {
        String[] values = exportValues();
        return exportLabels(context)[modeIndex(values, value)];
    }
}
