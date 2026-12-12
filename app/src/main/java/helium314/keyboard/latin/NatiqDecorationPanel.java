// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin;

import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import helium314.keyboard.latin.common.NatiqTextDecoration;
import helium314.keyboard.latin.common.NatiqTextDecoration.Style;

final class NatiqDecorationPanel extends ScrollView {
    interface OnAction {
        void apply(String decorated, boolean insert);
    }

    NatiqDecorationPanel(Context context, String original,
            int background, int foreground, Runnable close, OnAction action) {
        super(context);
        setBackgroundColor(background | 0xFF000000);
        setLayoutDirection(View.LAYOUT_DIRECTION_LOCALE);
        setFillViewport(true);

        final LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        final int padding = Math.round(8 * getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding, padding, padding);
        addView(content);

        final TextView preview = new TextView(context);
        preview.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        preview.setTextColor(foreground);
        preview.setText(original);
        preview.setMaxLines(3);
        preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
        preview.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        final Style[] styles = {Style.ORIGINAL, Style.SPARKLE, Style.ORNAMENT, Style.SANS_BOLD, Style.MONOSPACE};
        final int[] labels = {R.string.natiq_decorate_original, R.string.natiq_decorate_sparkle,
                R.string.natiq_decorate_ornament, R.string.natiq_decorate_bold, R.string.natiq_decorate_mono};
        // Preview truncation is visual only. Keep the full result separately for either action.
        final String[] current = {original};
        final HorizontalScrollView styleScroll = new HorizontalScrollView(context);
        final LinearLayout choices = new LinearLayout(context);
        styleScroll.addView(choices);
        for (int i = 0; i < labels.length; i++) {
            final Style style = styles[i];
            final Button choice = button(choices, labels[i], foreground);
            choice.setSelected(i == 0);
            choice.setOnClickListener(v -> {
                current[0] = NatiqTextDecoration.apply(original, style);
                preview.setText(current[0]);
                for (int j = 0; j < choices.getChildCount(); j++) {
                    choices.getChildAt(j).setSelected(choices.getChildAt(j) == v);
                }
            });
        }
        content.addView(styleScroll);
        content.addView(preview);

        final LinearLayout actions = new LinearLayout(context);
        content.addView(actions);
        button(actions, R.string.natiq_decorate_copy, foreground)
                .setOnClickListener(v -> action.apply(current[0], false));
        button(actions, R.string.natiq_decorate_replace, foreground)
                .setOnClickListener(v -> action.apply(current[0], true));
        button(actions, android.R.string.cancel, foreground)
                .setOnClickListener(v -> close.run());

        final TextView note = new TextView(context);
        note.setText(R.string.natiq_decorate_unicode_note);
        note.setTextColor(foreground);
        content.addView(note);
    }

    private static Button button(LinearLayout parent, int label, int color) {
        final Button button = new Button(parent.getContext());
        button.setAllCaps(false);
        button.setText(label);
        button.setTextColor(color);
        parent.addView(button);
        return button;
    }
}
