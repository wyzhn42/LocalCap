package org.offlinecaptions.core;

import java.io.IOException;
import java.io.Writer;
import java.util.Locale;

public final class SrtWriter {
    private final Writer output;
    private int count;
    private long previousEnd;

    public SrtWriter(Writer output) {
        this.output = output;
    }

    public int count() {
        return count;
    }

    public void append(long startUs, long endUs, String text) throws IOException {
        String caption = text.trim().replaceAll("\\s+", " ");
        long start = Math.max(previousEnd, startUs / 1_000);
        long end = endUs / 1_000;
        if (caption.isEmpty() || start >= end) {
            return;
        }
        output.write(++count + "\n" + timestamp(start) + " --> " + timestamp(end) + "\n");
        int columns = 0;
        for (String word : caption.split(" ")) {
            if (columns > 0) {
                boolean wrap = columns + 1 + word.length() > 42;
                output.write(wrap ? '\n' : ' ');
                columns = wrap ? 0 : columns + 1;
            }
            output.write(word);
            columns += word.length();
        }
        output.write("\n\n");
        previousEnd = end;
    }

    private static String timestamp(long millis) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", millis / 3_600_000,
                millis / 60_000 % 60, millis / 1_000 % 60, millis % 1_000);
    }
}
