package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

import org.offlinecaptions.R;

@SuppressLint("ViewConstructor") // Created with a label and navigation callback in code.
final class StatusCard extends MaterialCardView {
    private final CharSequence label;
    private final TextView value;
    private final TextView titleView;

    StatusCard(Context context, int title, int icon, Runnable onClick) {
        super(context);
        label = context.getText(title);
        int surface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainer,
                Color.TRANSPARENT);
        int variant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant,
                Color.GRAY);
        setCardBackgroundColor(surface);
        setStrokeWidth(0);
        setCardElevation(0);
        setRadius(dp(context, 20));
        setFocusable(true);
        setOnClickListener(view -> onClick.run());

        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padding = dp(context, 16);
        row.setPadding(padding, dp(context, 12), padding, dp(context, 12));
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        titleView = new TextView(context);
        titleView.setText(label);
        StatusMark.show(titleView, icon, com.google.android.material.R.attr.colorOnSurfaceVariant);
        labels.addView(titleView);
        value = new TextView(context);
        value.setTextColor(MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface,
                Color.BLACK));
        value.setTextSize(18);
        labels.addView(value);
        row.addView(labels, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(variant);
        row.addView(chevron, new LinearLayout.LayoutParams(dp(context, 24), dp(context, 24)));
        addView(row);
        setValue("");
    }

    void setValue(CharSequence text) {
        boolean hasValue = text != null && text.length() > 0;
        titleView.setTextSize(hasValue ? 14 : 17);
        value.setText(text);
        value.setVisibility(hasValue ? View.VISIBLE : View.GONE);
        setContentDescription(hasValue ? getContext().getString(R.string.label_and_value, label, text) : label);
    }
}
