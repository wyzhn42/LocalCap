package org.offlinecaptions.settings;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;

import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight, dependency-free renderer for GitHub Release Markdown shown inside the update dialog.
 * Supports headings, bullet/numbered lists, bold, italic, inline code, fenced code blocks,
 * clickable links, and compact table rows while stripping raw HTML details blocks (e.g. checksums).
 */
public final class ReleaseMarkdown {
    private static final Pattern DETAILS_BLOCK =
            Pattern.compile("(?is)<details\\b[^>]*>.*?</details>");
    private static final Pattern HTML_TAG =
            Pattern.compile("(?is)</?[a-z][^>]*>");
    private static final Pattern HEADING =
            Pattern.compile("^(#{1,6})\\s+(.+)$");
    private static final Pattern BULLET =
            Pattern.compile("^\\s*[-*+]\\s+(.+)$");
    private static final Pattern ORDERED =
            Pattern.compile("^\\s*(\\d+)\\.\\s+(.+)$");
    private static final Pattern TABLE_SEP =
            Pattern.compile("^\\s*\\|?(?:\\s*:?-+:?\\s*\\|)+\\s*:?-+:?\\s*\\|?\\s*$");
    private static final Pattern INLINE_TOKEN = Pattern.compile(
            "\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)"
                    + "|`([^`]+)`"
                    + "|\\*\\*([^*]+)\\*\\*"
                    + "|__([^_]+)__"
                    + "|(?<!\\*)\\*([^*\n]+)\\*(?!\\*)");

    enum BlockType { HEADING, BULLET, ORDERED, TABLE_ROW, CODE, PARAGRAPH, SPACER }

    record Block(BlockType type, int level, String label, String text) {}

    private ReleaseMarkdown() {}

    /** Pure-Java block parser (unit-testable without Android runtime). */
    static List<Block> parseBlocks(String rawMarkdown) {
        List<Block> blocks = new ArrayList<>();
        if (rawMarkdown == null || rawMarkdown.isBlank()) return blocks;

        String cleaned = DETAILS_BLOCK.matcher(rawMarkdown.replace("\r\n", "\n").replace('\r', '\n'))
                .replaceAll("\n");
        String[] lines = cleaned.split("\n", -1);
        boolean inCode = false;
        StringBuilder codeBuf = new StringBuilder();
        List<String> tableHeader = null;

        for (String rawLine : lines) {
            String trimmed = rawLine.trim();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                if (inCode) {
                    if (codeBuf.length() > 0) {
                        blocks.add(new Block(BlockType.CODE, 0, "", codeBuf.toString().stripTrailing()));
                        codeBuf.setLength(0);
                    }
                    inCode = false;
                } else {
                    tableHeader = null;
                    inCode = true;
                }
                continue;
            }
            if (inCode) {
                codeBuf.append(rawLine).append('\n');
                continue;
            }
            if (trimmed.isEmpty()) {
                tableHeader = null;
                if (!blocks.isEmpty() && blocks.get(blocks.size() - 1).type() != BlockType.SPACER) {
                    blocks.add(new Block(BlockType.SPACER, 0, "", ""));
                }
                continue;
            }
            String noHtml = HTML_TAG.matcher(trimmed).replaceAll("").trim();
            if (noHtml.isEmpty()) continue;

            if (TABLE_SEP.matcher(noHtml).matches()) {
                continue;
            }
            if (noHtml.startsWith("|") && noHtml.endsWith("|") && noHtml.indexOf('|', 1) > 0) {
                List<String> cells = splitTableCells(noHtml);
                if (tableHeader == null) {
                    tableHeader = cells;
                } else {
                    blocks.add(new Block(BlockType.TABLE_ROW, 0, "", formatTableRow(tableHeader, cells)));
                }
                continue;
            }
            tableHeader = null;

            Matcher h = HEADING.matcher(noHtml);
            if (h.matches()) {
                blocks.add(new Block(BlockType.HEADING, h.group(1).length(), "", h.group(2).trim()));
                continue;
            }
            Matcher b = BULLET.matcher(noHtml);
            if (b.matches()) {
                blocks.add(new Block(BlockType.BULLET, 0, "•", b.group(1).trim()));
                continue;
            }
            Matcher o = ORDERED.matcher(noHtml);
            if (o.matches()) {
                blocks.add(new Block(BlockType.ORDERED, 0, o.group(1) + ".", o.group(2).trim()));
                continue;
            }
            blocks.add(new Block(BlockType.PARAGRAPH, 0, "", noHtml));
        }

        if (inCode && codeBuf.length() > 0) {
            blocks.add(new Block(BlockType.CODE, 0, "", codeBuf.toString().stripTrailing()));
        }
        while (!blocks.isEmpty() && blocks.get(blocks.size() - 1).type() == BlockType.SPACER) {
            blocks.remove(blocks.size() - 1);
        }
        return blocks;
    }

    private static List<String> splitTableCells(String line) {
        String inner = line;
        if (inner.startsWith("|")) inner = inner.substring(1);
        if (inner.endsWith("|")) inner = inner.substring(0, inner.length() - 1);
        String[] parts = inner.split("(?<!\\\\)\\|");
        List<String> cells = new ArrayList<>(parts.length);
        for (String p : parts) {
            cells.add(p.replace("\\|", "|").trim());
        }
        return cells;
    }

    /** Formats a GitHub release table row compactly without raw pipes. */
    private static String formatTableRow(List<String> header, List<String> cells) {
        StringBuilder sb = new StringBuilder();
        String linkPart = "";
        int size = Math.min(header.size(), cells.size());
        for (int i = 0; i < size; i++) {
            String cell = cells.get(i);
            if (cell.isEmpty()) continue;
            if (cell.matches("\\[[^\\]]+]\\(https?://[^)\\s]+\\)")) {
                linkPart = cell;
                continue;
            }
            String col = header.get(i).toLowerCase(java.util.Locale.US);
            if (col.equals("description")) continue;
            if (sb.length() > 0) sb.append("  ");
            sb.append(cell);
        }
        if (!linkPart.isEmpty()) {
            if (sb.length() > 0) sb.append("  ");
            sb.append(linkPart);
        }
        return sb.toString();
    }

    /** Renders Markdown into an Android Spannable for display inside a selectable TextView with links. */
    public static CharSequence render(Context context, String rawMarkdown) {
        List<Block> blocks = parseBlocks(rawMarkdown);
        SpannableStringBuilder out = new SpannableStringBuilder();
        int codeBg = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSurfaceContainerHighest, 0xFFE3E5DB);
        int indentPx = Math.round(16 * context.getResources().getDisplayMetrics().density);

        for (int i = 0; i < blocks.size(); i++) {
            Block block = blocks.get(i);
            if (block.type() == BlockType.SPACER) {
                out.append('\n');
                continue;
            }
            if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
                out.append('\n');
            }
            int start = out.length();
            switch (block.type()) {
                case HEADING -> {
                    appendInline(out, block.text(), codeBg);
                    int end = out.length();
                    out.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    float scale = block.level() <= 1 ? 1.18f : block.level() == 2 ? 1.10f : 1.04f;
                    out.setSpan(new RelativeSizeSpan(scale), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                case BULLET -> {
                    out.append("•  ");
                    appendInline(out, block.text(), codeBg);
                    out.setSpan(new LeadingMarginSpan.Standard(0, indentPx),
                            start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                case ORDERED -> {
                    out.append(block.label()).append("  ");
                    appendInline(out, block.text(), codeBg);
                    out.setSpan(new LeadingMarginSpan.Standard(0, indentPx),
                            start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                case TABLE_ROW -> {
                    out.append("•  ");
                    appendInline(out, block.text(), codeBg);
                    out.setSpan(new LeadingMarginSpan.Standard(0, indentPx),
                            start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                case CODE -> {
                    out.append(block.text());
                    int end = out.length();
                    out.setSpan(new TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new RelativeSizeSpan(0.9f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new BackgroundColorSpan(codeBg), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                case PARAGRAPH -> appendInline(out, block.text(), codeBg);
                case SPACER -> {}
            }
        }
        return out;
    }

    private static void appendInline(SpannableStringBuilder out, String text, int codeBg) {
        Matcher m = INLINE_TOKEN.matcher(text);
        int cursor = 0;
        while (m.find()) {
            if (m.start() > cursor) {
                out.append(text, cursor, m.start());
            }
            if (m.group(1) != null && m.group(2) != null) {
                int s = out.length();
                out.append(m.group(1));
                out.setSpan(new URLSpan(m.group(2)), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(3) != null) {
                int s = out.length();
                out.append(m.group(3));
                out.setSpan(new TypefaceSpan("monospace"), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new BackgroundColorSpan(codeBg), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new RelativeSizeSpan(0.92f), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(4) != null || m.group(5) != null) {
                int s = out.length();
                String inner = m.group(4) != null ? m.group(4) : m.group(5);
                out.append(inner);
                out.setSpan(new StyleSpan(Typeface.BOLD), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(6) != null) {
                int s = out.length();
                out.append(m.group(6));
                out.setSpan(new StyleSpan(Typeface.ITALIC), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            cursor = m.end();
        }
        if (cursor < text.length()) {
            out.append(text, cursor, text.length());
        }
    }
}
