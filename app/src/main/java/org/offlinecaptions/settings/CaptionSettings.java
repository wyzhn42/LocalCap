package org.offlinecaptions.settings;

import android.content.Context;
import android.content.SharedPreferences;

public final class CaptionSettings {
    public static final String FONT_SIZE = "font_size";
    public static final int MIN_FONT_SIZE = 16;
    public static final int MAX_FONT_SIZE = 34;
    private static final int DEFAULT_FONT_SIZE = 22;

    private CaptionSettings() {}

    public static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("captions", Context.MODE_PRIVATE);
    }

    public static int fontSize(SharedPreferences preferences) {
        return preferences.getInt(FONT_SIZE, DEFAULT_FONT_SIZE);
    }
}
