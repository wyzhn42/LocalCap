package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.ON_VARIANT;
import static org.offlinecaptions.ui.Views.color;
import static org.offlinecaptions.ui.Views.dp;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;

import org.offlinecaptions.R;

/**
 * Centralized semantic icon registry and Material 3 tinting helpers.
 *
 * <p>Prevents semantic mismatches (such as using warning triangles for calm loading/waiting states)
 * and keeps icon sizes and role tints consistent across pages.
 */
final class AppIcons {
    static final int INFO = R.drawable.ic_about;
    static final int CHECK = R.drawable.ic_state_check;
    static final int ERROR = R.drawable.ic_state_error;
    static final int WARNING = R.drawable.ic_state_warning;
    static final int STOP = R.drawable.ic_state_stop;
    static final int PLAY = R.drawable.ic_state_play;
    static final int PLAY_GLYPH = R.drawable.ic_play_glyph;
    static final int STOP_GLYPH = R.drawable.ic_stop_glyph;
    static final int CHEVRON = R.drawable.ic_chevron;
    static final int CLOSE = R.drawable.ic_close;
    static final int ARROW_FORWARD = R.drawable.ic_arrow_forward;
    static final int DOWNLOAD = R.drawable.ic_action_download;
    static final int UPLOAD = R.drawable.ic_action_upload;
    static final int EXTERNAL = R.drawable.ic_action_external;
    static final int DELETE = R.drawable.ic_action_delete;
    static final int FOLDER = R.drawable.ic_action_folder;
    static final int INPUT = R.drawable.ic_action_input;
    static final int OUTPUT = R.drawable.ic_action_output;
    static final int STYLE = R.drawable.ic_action_style;
    static final int TRANSLATE = R.drawable.ic_action_translate;
    static final int ADD = R.drawable.ic_action_add;
    static final int MORE_VERT = R.drawable.ic_action_more_vert;
    static final int MEMORY = R.drawable.ic_dashboard_memory;
    static final int ACCELERATION = R.drawable.ic_dashboard_acceleration;
    static final int TAB_CAPTIONS = R.drawable.ic_tab_captions;
    static final int TAB_FILES = R.drawable.ic_tab_files;
    static final int TAB_PLUGINS = R.drawable.ic_tab_plugins;
    static final int FILE_VIDEO = R.drawable.ic_file_video;
    static final int FILE_SRT = R.drawable.ic_file_srt;
    static final int QS_LIVE_CAPTIONS = R.drawable.ic_qs_live_captions;

    private AppIcons() {}

    /** Creates a non-focusable decorative icon ImageView with an explicit ARGB tint color. */
    static ImageView create(Context context, int drawableRes, int tintColor) {
        ImageView icon = new ImageView(context);
        icon.setImageResource(drawableRes);
        icon.setColorFilter(tintColor);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }

    /** Creates a standard leading row icon tinted with a Material 3 color attribute. */
    static ImageView rowIcon(Context context, int drawableRes, int tintAttr) {
        return create(context, drawableRes, color(context, tintAttr));
    }

    /** Creates a standard leading row icon tinted with colorOnSurfaceVariant. */
    static ImageView rowIcon(Context context, int drawableRes) {
        return rowIcon(context, drawableRes, ON_VARIANT);
    }

    /** Creates a standard trailing navigation chevron. */
    static ImageView chevron(Context context) {
        return create(context, CHEVRON, color(context, ON_VARIANT));
    }

    /** Standard layout params for a 20dp leading row icon with 14dp end margin. */
    static LinearLayout.LayoutParams leadingRowParams(Context context) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(context, 20), dp(context, 20));
        lp.setMarginEnd(dp(context, 14));
        return lp;
    }

    /** Standard layout params for a trailing chevron icon. */
    static LinearLayout.LayoutParams trailingChevronParams(Context context, int sizeDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp));
        lp.setMarginStart(dp(context, 4));
        return lp;
    }

    /**
     * Returns true for calm loading/waiting messages that must display an indeterminate spinner
     * instead of a warning or error icon.
     */
    static boolean isWaitingMessage(int messageRes) {
        return messageRes == R.string.status_preparing
                || messageRes == R.string.file_preparing
                || messageRes == R.string.file_scanning
                || messageRes == R.string.file_pausing
                || messageRes == R.string.file_cancelling
                || messageRes == R.string.file_block_model_importing;
    }
}
