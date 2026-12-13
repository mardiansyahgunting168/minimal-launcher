package com.local.minimal;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Colours, type and sizes shared by the Home screen, the sheets and the calendar. */
final class Ui {
    static final int WHITE = Color.WHITE;
    static final int SOFT = 0xFFD0D0D0;
    static final int MUTED = 0xFF8E8E8E;
    static final int FAINT = 0xFF555555;
    static final int LINE = 0xFF1C1C1C;
    static final int SURFACE = 0xFF141414;

    private Ui() {}

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static boolean tablet(Context c) {
        return c.getResources().getConfiguration().smallestScreenWidthDp >= 600;
    }

    static TextView text(Context c, String s, int sp, int weight, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        style(t, sp, weight, color);
        return t;
    }

    /** Small spaced capitals, used for section labels. */
    static TextView label(Context c, String s) {
        TextView t = text(c, s, 11, 500, FAINT);
        t.setAllCaps(true);
        t.setLetterSpacing(0.18f);
        return t;
    }

    static void style(TextView t, int sp, int weight, int color) {
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(font(weight));
    }

    /** System sans-serif at the given weight (100-900); named families before Android 9. */
    static Typeface font(int weight) {
        if (Build.VERSION.SDK_INT >= 28) return Typeface.create(Typeface.SANS_SERIF, weight, false);
        if (weight <= 300) return Typeface.create("sans-serif-light", Typeface.NORMAL);
        if (weight >= 500) return Typeface.create("sans-serif-medium", Typeface.NORMAL);
        return Typeface.SANS_SERIF;
    }

    static LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }
}
