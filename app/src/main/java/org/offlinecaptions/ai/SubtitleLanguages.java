package org.offlinecaptions.ai;

import android.content.Context;

import org.offlinecaptions.R;
import org.offlinecaptions.core.SubtitleLanguageDetector;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shared target language, BCP 47 naming tags, and display mode definitions for live and file translation. */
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

    private static final Pattern COLLISION_TAIL = Pattern.compile("\\s*\\(\\d+\\)$");
    private static final Pattern BILINGUAL_SUFFIX = Pattern.compile(
            "\\.([A-Za-z]{2,4}(?:-[A-Za-z]{2,4})?)_([A-Za-z]{2,4}(?:-[A-Za-z]{2,4})?)$");
    private static final Pattern SINGLE_TAG_SUFFIX = Pattern.compile(
            "\\.([A-Za-z]{2,3}-[A-Za-z]{2,4}|en|eng|zh|zho|chi|chs|cht|cmn|yue|ja|jpn|ko|kor|fr|fra|fre|de|deu|ger|es|spa|ru|rus|pt|por|it|ita|vi|vie|th|tha|id|ind|hi|hin|tr|tur|ar|ara)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LEGACY_TRANSLATED_SUFFIX = Pattern.compile(
            "(?:\\.(?:translated|bilingual))+$", Pattern.CASE_INSENSITIVE);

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

    /** Maps a preset or custom language name to a safe BCP 47 suffix (e.g. zh-CN, en-US). */
    public static String bcp47Tag(String codeOrCustom) {
        if (codeOrCustom == null || codeOrCustom.isBlank()) {
            return "";
        }
        String trimmed = codeOrCustom.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        switch (lower) {
            case "simplified chinese", "zh-cn", "zh_cn", "zh-hans", "chs", "简体中文", "简中" -> { return "zh-CN"; }
            case "traditional chinese", "zh-tw", "zh_tw", "zh-hant", "cht", "繁體中文", "繁体中文", "繁中" -> { return "zh-TW"; }
            case "cantonese", "yue", "zh-hk", "zh_hk", "粤语", "粵語" -> { return "zh-HK"; }
            case "english", "american english", "en-us", "en_us", "英语", "英文", "美式英语" -> { return "en-US"; }
            case "british english", "en-gb", "en_gb", "英式英语" -> { return "en-GB"; }
            case "japanese", "ja-jp", "ja_jp", "日本語", "日语", "日文" -> { return "ja-JP"; }
            case "korean", "ko-kr", "ko_kr", "한국어", "韩语", "韩文" -> { return "ko-KR"; }
            case "french", "fr-fr", "fr_fr", "français", "法语", "法文" -> { return "fr-FR"; }
            case "german", "de-de", "de_de", "deutsch", "德语", "德文" -> { return "de-DE"; }
            case "spanish", "es-es", "es_es", "español", "西班牙语", "西语" -> { return "es-ES"; }
            case "russian", "ru-ru", "ru_ru", "俄语", "俄文" -> { return "ru-RU"; }
            case "brazilian portuguese", "pt-br", "pt_br", "巴西葡萄牙语" -> { return "pt-BR"; }
            case "portuguese", "pt-pt", "pt_pt", "葡萄牙语" -> { return "pt-PT"; }
            case "italian", "it-it", "it_it", "意大利语" -> { return "it-IT"; }
            case "arabic", "ar-sa", "ar_sa", "阿拉伯语" -> { return "ar-SA"; }
            case "vietnamese", "vi-vn", "vi_vn", "越南语" -> { return "vi-VN"; }
            case "thai", "th-th", "th_th", "泰语" -> { return "th-TH"; }
            case "indonesian", "id-id", "id_id", "印尼语", "印度尼西亚语" -> { return "id-ID"; }
            case "hindi", "hi-in", "hi_in", "印地语" -> { return "hi-IN"; }
            case "turkish", "tr-tr", "tr_tr", "土耳其语" -> { return "tr-TR"; }
            default -> {}
        }
        String iso = SubtitleLanguageDetector.isoToDefaultBcp47(trimmed, "");
        if (!iso.isEmpty()) {
            return iso;
        }
        String sanitized = trimmed.replaceAll("[^\\p{L}\\p{N}_-]+", "-").replaceAll("^-+|-+$", "");
        return sanitized.isEmpty() ? "target" : sanitized;
    }

    /** Extracts a normalized trailing language tag from a subtitle file name if present. */
    public static String extractLanguageTagFromFileName(String fileName) {
        String base = stripExtensionAndCollision(fileName);
        if (base.isEmpty()) return "";
        Matcher bi = BILINGUAL_SUFFIX.matcher(base);
        if (bi.find()) {
            String second = SubtitleLanguageDetector.isoToDefaultBcp47(bi.group(2), "");
            return second.isEmpty() ? bi.group(2) : second;
        }
        Matcher single = SINGLE_TAG_SUFFIX.matcher(base);
        if (single.find()) {
            String mapped = SubtitleLanguageDetector.isoToDefaultBcp47(single.group(1), "");
            return mapped.isEmpty() ? single.group(1) : mapped;
        }
        return "";
    }

    /** Strips trailing known language tags or legacy translated/bilingual suffixes from a base file name. */
    public static String stripKnownLanguageSuffix(String nameOrBase) {
        if (nameOrBase == null || nameOrBase.isEmpty()) return "";
        String base = nameOrBase;
        int dot = base.lastIndexOf('.');
        int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (dot > slash) {
            String ext = base.substring(dot + 1).toLowerCase(Locale.ROOT);
            if (org.offlinecaptions.core.SubtitleFormats.EXTENSIONS.contains(ext)
                    || ext.matches("mp4|m4v|mkv|webm|mov|avi|ts|mts|m2ts|3gp|3g2|flv|wmv|mpg|mpeg|ogv|mp3|m4a|aac|wav|flac|ogg|opus|wma")) {
                base = base.substring(0, dot);
            }
        }
        String current = COLLISION_TAIL.matcher(base.trim()).replaceAll("").trim();
        for (int pass = 0; pass < 4; pass++) {
            String before = current;
            current = LEGACY_TRANSLATED_SUFFIX.matcher(current).replaceAll("").trim();
            Matcher bi = BILINGUAL_SUFFIX.matcher(current);
            if (bi.find()) {
                current = current.substring(0, bi.start()).trim();
            } else {
                Matcher single = SINGLE_TAG_SUFFIX.matcher(current);
                if (single.find()) {
                    current = current.substring(0, single.start()).trim();
                }
            }
            if (current.equals(before)) break;
        }
        return current.isEmpty() ? base : current;
    }

    /** Returns true when a subtitle filename already represents the target language or a legacy translated copy. */
    public static boolean isAlreadyTargetLanguage(String fileName, String targetLangTag) {
        if (fileName == null || fileName.isBlank()) return false;
        String base = stripExtensionAndCollision(fileName);
        if (LEGACY_TRANSLATED_SUFFIX.matcher(base).find()) {
            return true;
        }
        if (targetLangTag == null || targetLangTag.isBlank()) {
            return false;
        }
        String target = bcp47Tag(targetLangTag);
        Matcher bi = BILINGUAL_SUFFIX.matcher(base);
        if (bi.find()) {
            String second = normalizeTagOrRaw(bi.group(2));
            return second.equalsIgnoreCase(target);
        }
        Matcher single = SINGLE_TAG_SUFFIX.matcher(base);
        if (single.find()) {
            String tag = normalizeTagOrRaw(single.group(1));
            return tag.equalsIgnoreCase(target);
        }
        return false;
    }

    /** Builds the output suffix: target tag for single-language, or src_target (underscore) for bilingual. */
    public static String buildOutputSuffix(String sourceLangTag, String targetLangTag, boolean bilingual) {
        String dst = bcp47Tag(targetLangTag);
        if (dst.isEmpty()) dst = "target";
        if (!bilingual) {
            return dst;
        }
        String src = normalizeTagOrRaw(sourceLangTag);
        if (src.isEmpty()) {
            return "orig_" + dst;
        }
        if (src.equalsIgnoreCase(dst)) {
            return dst;
        }
        return src + "_" + dst;
    }

    private static String normalizeTagOrRaw(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String mapped = SubtitleLanguageDetector.isoToDefaultBcp47(raw, "");
        return mapped.isEmpty() ? raw.trim() : mapped;
    }

    private static String stripExtensionAndCollision(String fileName) {
        if (fileName == null || fileName.isEmpty()) return "";
        int slash = Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\'));
        String name = slash >= 0 ? fileName.substring(slash + 1) : fileName;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return COLLISION_TAIL.matcher(base.trim()).replaceAll("").trim();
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
