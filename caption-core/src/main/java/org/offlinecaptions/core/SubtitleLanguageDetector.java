package org.offlinecaptions.core;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Pure-JVM BCP 47 language detector for subtitle text and ISO track language tags. */
public final class SubtitleLanguageDetector {
    private static final Pattern TIMING_LINE = Pattern.compile(
            "^\\d{2,}:\\d{2}:\\d{2}[,.]\\d{1,3}\\s+-->\\s+\\d{2,}:\\d{2}:\\d{2}[,.]\\d{1,3}.*$");
    private static final Pattern INDEX_LINE = Pattern.compile("^\\d+$");
    private static final Pattern WORD_SPLIT = Pattern.compile("[^\\p{L}']+");

    private static final String SIMPLIFIED_MARKERS =
            "这来个为们时说发会过动还进对没关开与从实头产将发经现样点问长门应觉认听让给请谢谢您爱学书车电";
    private static final String TRADITIONAL_MARKERS =
            "這來個為們時說發會過動還進對沒關開與從實頭產將發經現樣點問長門應覺認聽讓給請謝謝愛學書車電裡邊麼點";

    private static final Set<String> EN_STOP = Set.of(
            "the", "and", "you", "that", "this", "what", "have", "not", "with", "for", "are", "was",
            "just", "don't", "it's", "i'm", "we", "they", "from", "about", "like", "know", "your");
    private static final Set<String> FR_STOP = Set.of(
            "les", "des", "est", "une", "que", "pour", "dans", "pas", "vous", "nous", "avec", "sur",
            "mais", "plus", "comme", "c'est", "qu'il", "suis", "sont", "tout", "bien", "elle");
    private static final Set<String> DE_STOP = Set.of(
            "der", "die", "das", "und", "ist", "nicht", "ich", "ein", "eine", "mit", "von", "für",
            "auf", "aber", "auch", "wie", "sind", "wir", "sie", "haben", "wird", "noch");
    private static final Set<String> ES_STOP = Set.of(
            "que", "los", "las", "una", "por", "para", "con", "pero", "como", "más", "está", "estoy",
            "hola", "gracias", "todo", "esto", "esta", "muy", "bien", "tiene", "tienes", "vamos");
    private static final Set<String> PT_STOP = Set.of(
            "que", "não", "uma", "para", "com", "você", "isso", "mais", "como", "está", "estou",
            "obrigado", "muito", "tudo", "bem", "aqui", "agora", "também", "nosso", "esse");

    private SubtitleLanguageDetector() {}

    public static String detectBcp47(String srtOrText) {
        if (srtOrText == null || srtOrText.isBlank()) {
            return "";
        }
        String sample = extractDialogueText(srtOrText);
        if (sample.isBlank()) {
            return "";
        }

        int kana = 0;
        int hangul = 0;
        int cjk = 0;
        int cyrillic = 0;
        int arabic = 0;
        int thai = 0;
        int devanagari = 0;
        int latin = 0;
        int simpScore = 0;
        int tradScore = 0;
        int accentedFrench = 0;
        int accentedGerman = 0;
        int accentedSpanish = 0;
        int accentedPortuguese = 0;

        for (int i = 0; i < sample.length(); i++) {
            char c = sample.charAt(i);
            if ((c >= '\u3040' && c <= '\u309F') || (c >= '\u30A0' && c <= '\u30FF')) {
                kana++;
            } else if ((c >= '\uAC00' && c <= '\uD7AF') || (c >= '\u1100' && c <= '\u11FF')) {
                hangul++;
            } else if ((c >= '\u4E00' && c <= '\u9FFF') || (c >= '\u3400' && c <= '\u4DBF')) {
                cjk++;
                if (SIMPLIFIED_MARKERS.indexOf(c) >= 0) simpScore++;
                if (TRADITIONAL_MARKERS.indexOf(c) >= 0) tradScore++;
            } else if (c >= '\u0400' && c <= '\u04FF') {
                cyrillic++;
            } else if (c >= '\u0600' && c <= '\u06FF') {
                arabic++;
            } else if (c >= '\u0E00' && c <= '\u0E7F') {
                thai++;
            } else if (c >= '\u0900' && c <= '\u097F') {
                devanagari++;
            } else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
                latin++;
            } else if (Character.isLetter(c)) {
                latin++;
                if ("éèêëàâçîïôùûüœ".indexOf(Character.toLowerCase(c)) >= 0) accentedFrench++;
                if ("äöüß".indexOf(Character.toLowerCase(c)) >= 0) accentedGerman++;
                if ("ñ¿¡áíóú".indexOf(Character.toLowerCase(c)) >= 0) accentedSpanish++;
                if ("ãõçáéíóúâêô".indexOf(Character.toLowerCase(c)) >= 0) accentedPortuguese++;
            }
        }

        int total = kana + hangul + cjk + cyrillic + arabic + thai + devanagari + latin;
        if (total < 3) {
            return "";
        }
        if (kana >= 2 && kana >= total * 0.06) {
            return "ja-JP";
        }
        if (hangul >= 2 && hangul >= total * 0.15) {
            return "ko-KR";
        }
        if (cjk >= 2 && cjk >= total * 0.15) {
            return tradScore > simpScore ? "zh-TW" : "zh-CN";
        }
        if (cyrillic >= 3 && cyrillic >= total * 0.25) {
            return "ru-RU";
        }
        if (arabic >= 3 && arabic >= total * 0.25) {
            return "ar-SA";
        }
        if (thai >= 3 && thai >= total * 0.25) {
            return "th-TH";
        }
        if (devanagari >= 3 && devanagari >= total * 0.25) {
            return "hi-IN";
        }
        if (latin >= 3) {
            return detectLatinLanguage(sample, accentedFrench, accentedGerman, accentedSpanish, accentedPortuguese);
        }
        return "";
    }

    private static String detectLatinLanguage(String sample, int accFr, int accDe, int accEs, int accPt) {
        int en = 0, fr = accFr, de = accDe, es = accEs, pt = accPt;
        String[] words = WORD_SPLIT.split(sample.toLowerCase(Locale.ROOT));
        for (String w : words) {
            if (w.isEmpty()) continue;
            if (EN_STOP.contains(w)) en += 2;
            if (FR_STOP.contains(w)) fr += 2;
            if (DE_STOP.contains(w)) de += 2;
            if (ES_STOP.contains(w)) es += 2;
            if (PT_STOP.contains(w)) pt += 2;
        }
        int max = en;
        String best = "en-US";
        if (fr > max) { max = fr; best = "fr-FR"; }
        if (de > max) { max = de; best = "de-DE"; }
        if (es > max) { max = es; best = "es-ES"; }
        if (pt > max) { max = pt; best = "pt-BR"; }
        if (max == 0 && words.length < 2) {
            return "";
        }
        return best;
    }

    public static String isoToDefaultBcp47(String isoOrTag, String sampleText) {
        if (isoOrTag == null || isoOrTag.isBlank()) {
            return "";
        }
        String normalized = isoOrTag.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        if (normalized.equals("und") || normalized.equals("unknown")) {
            return "";
        }
        int dash = normalized.indexOf('-');
        if (dash > 0 && dash < normalized.length() - 1) {
            String lang = normalized.substring(0, dash);
            String region = normalized.substring(dash + 1);
            if (lang.length() == 2 && region.length() == 2) {
                return lang + "-" + region.toUpperCase(Locale.ROOT);
            }
            if (lang.equals("zh") && region.equals("hans")) return "zh-CN";
            if (lang.equals("zh") && region.equals("hant")) return "zh-TW";
            normalized = lang;
        }
        return switch (normalized) {
            case "en", "eng" -> "en-US";
            case "zh", "zho", "chi", "cmn", "chs" -> {
                String detected = detectBcp47(sampleText);
                yield "zh-TW".equals(detected) ? "zh-TW" : "zh-CN";
            }
            case "cht" -> "zh-TW";
            case "yue" -> "zh-HK";
            case "ja", "jpn" -> "ja-JP";
            case "ko", "kor" -> "ko-KR";
            case "fr", "fra", "fre" -> "fr-FR";
            case "de", "deu", "ger" -> "de-DE";
            case "es", "spa" -> "es-ES";
            case "ru", "rus" -> "ru-RU";
            case "pt", "por" -> "pt-BR";
            case "it", "ita" -> "it-IT";
            case "vi", "vie" -> "vi-VN";
            case "th", "tha" -> "th-TH";
            case "id", "ind" -> "id-ID";
            case "hi", "hin" -> "hi-IN";
            case "tr", "tur" -> "tr-TR";
            case "ar", "ara" -> "ar-SA";
            default -> "";
        };
    }

    private static String extractDialogueText(String srtOrText) {
        List<SubtitleCorrector.Cue> cues = SrtBatchProcessor.parse(srtOrText);
        StringBuilder sb = new StringBuilder();
        if (!cues.isEmpty()) {
            for (int i = 0; i < cues.size() && sb.length() < 4000; i++) {
                SubtitleCorrector.Cue cue = cues.get(i);
                if (i == 0 && SrtIntro.isIntroCue(cue)) {
                    continue;
                }
                if (sb.length() > 0) sb.append(' ');
                sb.append(cue.text());
            }
            return sb.toString();
        }
        for (String line : srtOrText.replace("\r\n", "\n").split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || INDEX_LINE.matcher(t).matches() || TIMING_LINE.matcher(t).matches()) {
                continue;
            }
            if (sb.length() > 0) sb.append(' ');
            sb.append(t);
            if (sb.length() >= 4000) break;
        }
        return sb.toString();
    }
}
