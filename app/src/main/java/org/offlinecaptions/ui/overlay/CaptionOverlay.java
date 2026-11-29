package org.offlinecaptions.ui.overlay;

import static org.offlinecaptions.ui.Views.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.text.LineBreaker;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.text.StaticLayout;
import android.text.TextPaint;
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
import org.offlinecaptions.ui.Views;

import java.util.Locale;

public final class CaptionOverlay {
    private static final int MAX_LINES = 3;
    private static final int WINDOW_TYPE = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;

    private final Context context;
    private final WindowManager manager;
    private final WindowManager.LayoutParams params;
    private final LinearLayout root;
    private final TextView caption;
    private boolean attached;
    private float downY;
    private int downPosition;
    private boolean dragging;
    private String fullText = "";
    private int emptyMessage = R.string.status_preparing;

    // This listener handles vertical dragging. The adjacent button handles taps.
    @SuppressLint("ClickableViewAccessibility")
    public CaptionOverlay(Context serviceContext, Runnable stop, int fontSize) {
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
        root.setPadding(dp(context, 14), dp(context, 8), dp(context, 6), dp(context, 8));
        root.setBackground(Views.rounded(context, Views.CAPTION_BACKGROUND, 14));

        caption = new TextView(context);
        caption.setTextColor(Color.WHITE);
        caption.setTextSize(fontSize);
        caption.setMaxLines(MAX_LINES);
        caption.setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE);
        caption.setOnTouchListener((view, event) -> drag(event));
        caption.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop,
                oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft && !fullText.isEmpty()) {
                renderCaption();
            }
        });
        root.addView(caption, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        Button stopButton = new Button(context);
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
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stopParams.leftMargin = dp(context, 10);
        root.addView(stopButton, stopParams);
        renderCaption();
        positionWindow();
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
        positionWindow();
        if (attached) {
            manager.updateViewLayout(root, params);
        }
    }

    public void setFontSize(int size) {
        caption.setTextSize(size);
        renderCaption();
    }

    public void update(String text, int fallback) {
        fullText = text;
        emptyMessage = fallback;
        renderCaption();
    }

    private void renderCaption() {
        if (fullText.isEmpty()) {
            caption.setTextColor(0xffe0e9e4);
            caption.setTextLocale(context.getResources().getConfiguration().getLocales().get(0));
            caption.setText(emptyMessage);
            return;
        }
        caption.setTextColor(Color.WHITE);
        caption.setTextLocale(Locale.US);
        int width = caption.getWidth() - caption.getTotalPaddingLeft() - caption.getTotalPaddingRight();
        if (width <= 0) {
            caption.setText(fullText);
            return;
        }
        StaticLayout layout = StaticLayout.Builder
                .obtain(fullText, 0, fullText.length(), new TextPaint(caption.getPaint()), width)
                .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
                .build();
        int firstLine = Math.max(0, layout.getLineCount() - MAX_LINES);
        caption.setText(fullText.substring(layout.getLineStart(firstLine)));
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

    private void positionWindow() {
        Rect area = availableDisplay();
        params.width = Math.max(dp(context, 160),
                Math.min(area.width() - dp(context, 28), dp(context, 720)));
        params.y = clampPosition(params.y, area.height());
    }

    private int clampPosition(int position, int height) {
        int windowHeight = Math.max(dp(context, 84), root.getHeight());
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
