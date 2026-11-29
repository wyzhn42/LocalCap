package org.offlinecaptions.ui.settings;

import static org.offlinecaptions.ui.Views.dp;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.offlinecaptions.R;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.ui.Views;

import java.util.function.IntConsumer;

public final class SettingsScreen {
    private static final int INK = 0xff1c2924;
    private static final int MUTED = 0xff485a51;
    private static final int ACCENT = 0xff13634e;

    private final Context context;
    private final ScrollView root;
    private final TextView statusView;
    private final Button actionButton;

    public SettingsScreen(Context context, int fontSize, Runnable onAction, IntConsumer onFontSize) {
        this.context = context;
        root = new ScrollView(context);
        root.setFillViewport(true);
        root.setClipToPadding(false);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets edges;
            if (Build.VERSION.SDK_INT >= 30) {
                edges = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            } else {
                edges = insets.getSystemWindowInsets();
            }
            view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
            return insets;
        });

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(context, 24), dp(context, 32), dp(context, 24), dp(context, 28));
        content.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop,
                oldRight, oldBottom) -> {
            int gutter = Math.max(dp(context, 24), (right - left - dp(context, 584)) / 2);
            if (view.getPaddingLeft() != gutter) {
                view.setPadding(gutter, dp(context, 32), gutter, dp(context, 28));
            }
        });
        root.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text(R.string.app_name, 32, INK);
        title.setTypeface(null, Typeface.BOLD);
        title.setAccessibilityHeading(true);
        add(content, title, 0);
        add(content, text(R.string.intro, 16, MUTED), 10);

        statusView = text(R.string.status_off, 15, MUTED);
        statusView.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(content, statusView, 28);

        actionButton = new Button(context);
        actionButton.setAllCaps(false);
        actionButton.setTextSize(16);
        actionButton.setMinHeight(dp(context, 54));
        actionButton.setStateListAnimator(null);
        actionButton.setOnClickListener(view -> onAction.run());
        add(content, actionButton, 10);
        add(content, text(R.string.usage, 14, MUTED), 12);

        LinearLayout settings = new LinearLayout(context);
        settings.setOrientation(LinearLayout.VERTICAL);
        settings.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 16));
        settings.setBackground(Views.rounded(context, Color.WHITE, 18));
        add(content, settings, 28);

        row(settings, R.string.language_label, R.string.language_value, 0);
        TextView sizeValue = row(settings, R.string.size_label, 0, 14);
        SeekBar size = new SeekBar(context);
        size.setMin(CaptionSettings.MIN_FONT_SIZE);
        size.setMax(CaptionSettings.MAX_FONT_SIZE);
        size.setProgress(fontSize);
        size.setMinHeight(dp(context, 48));
        size.setContentDescription(context.getString(R.string.size_label));
        size.setProgressTintList(ColorStateList.valueOf(ACCENT));
        size.setThumbTintList(ColorStateList.valueOf(ACCENT));
        add(settings, size, 0);

        add(settings, text(R.string.preview_label, 13, MUTED), 4);
        TextView preview = text(R.string.preview_text, size.getProgress(), Color.WHITE);
        preview.setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12));
        preview.setBackground(Views.rounded(context, Views.CAPTION_BACKGROUND, 12));
        add(settings, preview, 8);
        sizeValue.setText(context.getString(R.string.size_value, size.getProgress()));
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int value, boolean fromUser) {
                sizeValue.setText(context.getString(R.string.size_value, value));
                preview.setTextSize(value);
                if (fromUser) {
                    onFontSize.accept(value);
                }
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        add(content, text(R.string.privacy, 14, MUTED), 18);
    }

    private TextView row(LinearLayout settings, int label, int value, int topMargin) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = text(label, 16, INK);
        row.addView(heading, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView detail = text(value, 15, MUTED);
        row.addView(detail);
        add(settings, row, topMargin);
        return detail;
    }

    private TextView text(int resId, int size, int color) {
        TextView view = new TextView(context);
        view.setTextSize(size);
        view.setTextColor(color);
        if (resId != 0) {
            view.setText(resId);
        }
        return view;
    }

    private void add(LinearLayout parent, View view, int topMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, topMargin);
        parent.addView(view, params);
    }

    public View view() {
        return root;
    }

    public void renderStatus(int status, int action, boolean running) {
        statusView.setText(status);
        actionButton.setText(action);
        actionButton.setTextColor(running ? ACCENT : Color.WHITE);
        actionButton.setBackground(Views.buttonBackground(context,
                running ? 0xffdcebe3 : ACCENT, running ? 0x2613634e : 0x33ffffff, 14));
    }
}
