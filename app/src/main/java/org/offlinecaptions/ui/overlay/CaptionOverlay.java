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

        caption = new TextView(context);
        caption.setTextColor(Color.WHITE);
        caption.setGravity(Gravity.CENTER);
        caption.setShadowLayer(dp(context, 2), 0, dp(context, 1), Color.BLACK);
        caption.setIncludeFontPadding(false);
        caption.setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE);
        caption.setOnTouchListener((view, event) -> drag(event));
        root.addView(caption, new LinearLayout.LayoutParams(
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
        caption.setTextColor(hasCaption ? Color.WHITE : 0xfff5edfa);
        caption.setTextLocale(hasCaption ? Locale.US
                : context.getResources().getConfiguration().getLocales().get(0));
        caption.setTextSize(hasCaption ? appearance.fontSize() : Math.min(appearance.fontSize(), 14));
        int maximumLines = hasCaption ? appearance.maxLines() : 1;
        caption.setMaxLines(maximumLines);

        String message = hasCaption ? fullText : context.getString(emptyMessage);
        Rect area = availableDisplay();
        int windowPadding = root.getPaddingLeft() + root.getPaddingRight();
        if (appearance.showStopButton()) {
            LinearLayout.LayoutParams buttonParams = (LinearLayout.LayoutParams) stopButton.getLayoutParams();
            windowPadding += buttonParams.width + buttonParams.leftMargin;
        }
        int available = Math.max(1, area.width() - dp(context, 16));
        int widthLimit = Math.min(available, Math.max(windowPadding + dp(context, 54),
                available * appearance.widthPercent() / 100));
        TextPaint paint = caption.getPaint();
        int naturalWidth = (int) Math.ceil(Layout.getDesiredWidth(message, paint));
        int windowWidth = Math.max(1, Math.min(widthLimit, naturalWidth + windowPadding + 1));
        int contentWidth = Math.max(1, windowWidth - windowPadding);
        if (hasCaption) {
            StaticLayout layout = StaticLayout.Builder.obtain(message, 0, message.length(), paint, contentWidth)
                    .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
                    .build();
            int firstLine = Math.max(0, layout.getLineCount() - maximumLines);
            caption.setText(message.substring(layout.getLineStart(firstLine)));
        } else {
            caption.setText(TextUtils.ellipsize(message, paint, contentWidth, TextUtils.TruncateAt.END));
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
            WindowMetrics metrics = manager.getCurrentWindowMetrics();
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
