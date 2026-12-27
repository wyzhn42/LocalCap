package org.offlinecaptions.ui.overlay;

import static org.offlinecaptions.ui.Views.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.text.LineBreaker;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.offlinecaptions.R;
import org.offlinecaptions.settings.CaptionSettings.Appearance;
import org.offlinecaptions.ui.Views;

import java.util.Locale;

public final class CaptionOverlay {
    private static final int WINDOW_TYPE = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;

    private final Context context;
    private final WindowManager manager;
    private final WindowManager.LayoutParams params;
    private final LinearLayout root;
    private final LinearLayout textContainer;
    private final TextView sourceCaption;
    private final View splitDivider;
    private final TextView caption;
    private final Button stopButton;
    private final GradientDrawable background;
    private Appearance appearance;
    private boolean attached;
    private float downY;
    private int downPosition;
    private boolean dragging;
    private String fullText = "";
    private int emptyMessage = R.string.status_preparing;

    // This listener handles vertical dragging. The adjacent button handles taps.
    @SuppressLint("ClickableViewAccessibility")
    public CaptionOverlay(Context serviceContext, Runnable stop, Appearance appearance) {
        DisplayManager displays = serviceContext.getSystemService(DisplayManager.class);
        Context displayContext = serviceContext.createDisplayContext(displays.getDisplay(Display.DEFAULT_DISPLAY));
        context = Build.VERSION.SDK_INT >= 30
                ? displayContext.createWindowContext(WINDOW_TYPE, null) : displayContext;
        manager = context.getSystemService(WindowManager.class);
        params = new WindowManager.LayoutParams(1, ViewGroup.LayoutParams.WRAP_CONTENT,
                WINDOW_TYPE, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        params.y = dp(context, 32);
        params.setTitle(context.getString(R.string.app_name));

        root = new LinearLayout(context);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        root.setPadding(dp(context, 8), dp(context, 3), dp(context, 8), dp(context, 3));
        background = Views.rounded(context, 0, 9);
        root.setBackground(background);

        textContainer = new LinearLayout(context);
        textContainer.setOrientation(LinearLayout.VERTICAL);
        textContainer.setGravity(Gravity.CENTER_HORIZONTAL);
        textContainer.setOnTouchListener((view, event) -> drag(event));

        sourceCaption = new TextView(context);
        sourceCaption.setTextColor(0xccffffff);
        sourceCaption.setGravity(Gravity.CENTER);
        sourceCaption.setShadowLayer(dp(context, 2), 0, dp(context, 1), Color.BLACK);
        sourceCaption.setIncludeFontPadding(false);
        sourceCaption.setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE);
        sourceCaption.setVisibility(View.GONE);
        textContainer.addView(sourceCaption, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        splitDivider = new View(context);
        splitDivider.setBackgroundColor(0x33ffffff);
        splitDivider.setVisibility(View.GONE);
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(context, 1)));
        dividerLp.topMargin = dp(context, 2);
        dividerLp.bottomMargin = dp(context, 2);
        textContainer.addView(splitDivider, dividerLp);

        caption = new TextView(context);
        caption.setTextColor(Color.WHITE);
        caption.setGravity(Gravity.CENTER);
        caption.setShadowLayer(dp(context, 2), 0, dp(context, 1), Color.BLACK);
        caption.setIncludeFontPadding(false);
        caption.setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE);
        caption.setOnTouchListener((view, event) -> drag(event));
        textContainer.addView(caption, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(textContainer, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        stopButton = new Button(context);
        stopButton.setAllCaps(false);
        stopButton.setText(R.string.overlay_stop);
        stopButton.setContentDescription(context.getString(R.string.stop));
        stopButton.setTextSize(13);
        stopButton.setTextColor(Color.WHITE);
        stopButton.setMinWidth(dp(context, 52));
        stopButton.setMinHeight(dp(context, 48));
        stopButton.setPadding(dp(context, 8), 0, dp(context, 8), 0);
        stopButton.setStateListAnimator(null);
        stopButton.setBackground(Views.buttonBackground(context, 0x20ffffff, 0x33ffffff, 10));
        stopButton.setOnClickListener(view -> stop.run());
        int buttonWidth = Math.max(dp(context, 48),
                (int) Math.ceil(stopButton.getPaint().measureText(stopButton.getText().toString()))
                        + dp(context, 18));
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(buttonWidth, dp(context, 48));
        stopParams.leftMargin = dp(context, 6);
        root.addView(stopButton, stopParams);
        setAppearance(appearance);
    }

    public void show() {
        manager.addView(root, params);
        attached = true;
    }

    public void hide() {
        if (attached) {
            attached = false;
            manager.removeViewImmediate(root);
        }
    }

    public void resize() {
        renderCaption();
    }

    public void setAppearance(Appearance appearance) {
        if (appearance.equals(this.appearance)) {
            return;
        }
        this.appearance = appearance;
        background.setColor(Views.captionBackground(appearance.opacityPercent()));
        stopButton.setVisibility(appearance.showStopButton() ? View.VISIBLE : View.GONE);
        renderCaption();
    }

    public void update(String text, int fallback) {
        fullText = text;
        emptyMessage = fallback;
        renderCaption();
    }

    private void renderCaption() {
        boolean hasCaption = !fullText.isEmpty();
        Locale activeLocale = context.getResources().getConfiguration().getLocales().get(0);
        String displayMode = org.offlinecaptions.ai.SubtitleCorrectorFactory.resolveDisplayMode(
                org.offlinecaptions.settings.CaptionSettings.preferences(context), true);
        int newline = hasCaption ? fullText.indexOf('\n') : -1;
        boolean splitDual = hasCaption && newline > 0 && newline < fullText.length() - 1
                && org.offlinecaptions.ai.SubtitleLanguages.MODE_SPLIT.equals(displayMode);

        caption.setTextColor(hasCaption ? Color.WHITE : 0xfff5edfa);
        caption.setTextLocale(activeLocale);
        caption.setTextSize(appearance.fontSize());
        int maximumLines = hasCaption ? appearance.maxLines() : 1;

        String primaryMessage = splitDual ? fullText.substring(newline + 1).trim()
                : (hasCaption ? fullText : context.getString(emptyMessage));
        String secondaryMessage = splitDual ? fullText.substring(0, newline).trim() : "";

        sourceCaption.setVisibility(splitDual ? View.VISIBLE : View.GONE);
        splitDivider.setVisibility(splitDual ? View.VISIBLE : View.GONE);
        if (splitDual) {
            sourceCaption.setTextLocale(activeLocale);
            sourceCaption.setTextSize(Math.max(10f, appearance.fontSize() * 0.8f));
            sourceCaption.setMaxLines(Math.max(1, maximumLines));
        }

        Rect area = availableDisplay();
        int windowPadding = root.getPaddingLeft() + root.getPaddingRight();
        if (appearance.showStopButton()) {
            LinearLayout.LayoutParams buttonParams = (LinearLayout.LayoutParams) stopButton.getLayoutParams();
            windowPadding += buttonParams.width + buttonParams.leftMargin;
        }
        int available = Math.max(1, area.width() - dp(context, 16));
        int minReadableWidth = Math.min(available, windowPadding + dp(context, 140));
        int widthLimit = Math.min(available, Math.max(Math.max(windowPadding + 1, minReadableWidth),
                available * appearance.widthPercent() / 100));
        TextPaint paint = caption.getPaint();
        float desired = Layout.getDesiredWidth(primaryMessage, paint);
        if (splitDual) {
            desired = Math.max(desired, Layout.getDesiredWidth(secondaryMessage, sourceCaption.getPaint()));
        }
        int naturalWidth = (int) Math.ceil(desired);
        int windowWidth = Math.max(1, Math.min(widthLimit, naturalWidth + windowPadding + 1));
        int contentWidth = Math.max(1, windowWidth - windowPadding);
        if (hasCaption) {
            caption.setMaxLines(splitDual ? Math.max(1, maximumLines) : maximumLines);
            StaticLayout layout = StaticLayout.Builder.obtain(primaryMessage, 0, primaryMessage.length(), paint, contentWidth)
                    .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
                    .build();
            int firstLine = Math.max(0, layout.getLineCount() - maximumLines);
            caption.setText(primaryMessage.substring(layout.getLineStart(firstLine)));
            if (splitDual) {
                TextPaint srcPaint = sourceCaption.getPaint();
                StaticLayout srcLayout = StaticLayout.Builder.obtain(
                        secondaryMessage, 0, secondaryMessage.length(), srcPaint, contentWidth)
                        .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
                        .build();
                int srcFirst = Math.max(0, srcLayout.getLineCount() - Math.max(1, maximumLines));
                sourceCaption.setText(secondaryMessage.substring(srcLayout.getLineStart(srcFirst)));
            }
        } else {
            caption.setMaxLines(1);
            caption.setText(TextUtils.ellipsize(primaryMessage, paint, contentWidth, TextUtils.TruncateAt.END));
        }

        int y = clampPosition(params.y, area.height());
        if (params.width != windowWidth || params.y != y) {
            params.width = windowWidth;
            params.y = y;
            if (attached) {
                manager.updateViewLayout(root, params);
            }
        }
    }

    private boolean drag(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downY = event.getRawY();
                downPosition = params.y;
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                int delta = Math.round(downY - event.getRawY());
                if (!dragging && Math.abs(delta) < ViewConfiguration.get(context).getScaledTouchSlop()) {
                    return true;
                }
                dragging = true;
                params.y = clampPosition(downPosition + delta, availableDisplay().height());
                manager.updateViewLayout(root, params);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                return true;
            default:
                return false;
        }
    }

    private int clampPosition(int position, int height) {
        int windowHeight = Math.max(dp(context, 26), root.getHeight());
        return Math.max(dp(context, 8), Math.min(position, height - windowHeight - dp(context, 8)));
    }

    private Rect availableDisplay() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowMetrics metrics = manager.getMaximumWindowMetrics();
            Insets safe = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            Rect bounds = metrics.getBounds();
            return new Rect(bounds.left + safe.left, bounds.top + safe.top,
                    bounds.right - safe.right, bounds.bottom - safe.bottom);
        }
        DisplayMetrics metrics = new DisplayMetrics();
        manager.getDefaultDisplay().getMetrics(metrics);
        return new Rect(0, 0, metrics.widthPixels, metrics.heightPixels);
    }
}
