package com.local.minimal;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The launcher's one popup style: a dark sheet that rises from the bottom, with a grab
 * handle, a small-caps title and full-width rows. Every menu and detail view uses it,
 * so long-press menus, settings and screen time look alike.
 */
final class Sheet {
    private final Activity activity;
    private final Dialog dialog;
    private final LinearLayout body;

    Sheet(Activity activity, String title) {
        this.activity = activity;
        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.SURFACE);
        float r = dp(24);
        bg.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        root.setBackground(bg);
        root.setPadding(dp(24), dp(10), dp(24), dp(20));

        View handle = new View(activity);
        GradientDrawable hb = new GradientDrawable();
        hb.setColor(0xFF3A3A3A);
        hb.setCornerRadius(dp(2));
        handle.setBackground(hb);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(36), dp(4));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.bottomMargin = dp(18);
        root.addView(handle, hp);

        if (title != null) {
            TextView t = Ui.label(activity, title);
            t.setTextColor(Ui.MUTED);
            t.setPadding(0, 0, 0, dp(8));
            root.addView(t);
        }

        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(body);
        root.addView(scroll, Ui.matchWidth());

        dialog.setContentView(root);
    }

    /** A tappable row: label, optional detail below, optional trailing text. */
    Sheet item(String label, String detail, String trailing, Runnable action) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPadding(0, dp(10), 0, dp(10));
        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.text(activity, label, 17, 400, Ui.WHITE));
        if (detail != null) {
            TextView d = Ui.text(activity, detail, 13, 400, Ui.MUTED);
            d.setPadding(0, dp(2), 0, 0);
            texts.addView(d);
        }
        row.addView(texts, Ui.weight(1f));
        if (trailing != null) row.addView(Ui.text(activity, trailing, 14, 500, Ui.MUTED));
        if (action != null) {
            row.setBackground(ripple());
            row.setOnClickListener(v -> {
                dialog.dismiss();
                action.run();
            });
        }
        addDivided(row);
        return this;
    }

    Sheet item(String label, Runnable action) {
        return item(label, null, null, action);
    }

    /** Any view, full width. */
    Sheet view(View v) {
        body.addView(v, Ui.matchWidth());
        return this;
    }

    /** Small grey text, such as a legend or a footnote. */
    Sheet note(String s) {
        TextView t = Ui.text(activity, s, 12, 400, Ui.FAINT);
        t.setPadding(0, dp(12), 0, 0);
        body.addView(t, Ui.matchWidth());
        return this;
    }

    void dismiss() {
        dialog.dismiss();
    }

    void show() {
        dialog.show();
        Window w = dialog.getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        int screen = activity.getResources().getDisplayMetrics().widthPixels;
        w.setLayout(Math.min(screen, dp(560)), ViewGroup.LayoutParams.WRAP_CONTENT);
        w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        w.setWindowAnimations(android.R.style.Animation_InputMethod);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(0.6f);
    }

    private void addDivided(View row) {
        if (body.getChildCount() > 0 && !(body.getChildAt(body.getChildCount() - 1) instanceof Divider)) {
            body.addView(new Divider(activity), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        body.addView(row, Ui.matchWidth());
    }

    private RippleDrawable ripple() {
        return new RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), null, new ColorDrawable(Color.WHITE));
    }

    private int dp(float v) {
        return Ui.dp(activity, v);
    }

    private static final class Divider extends View {
        Divider(Activity a) {
            super(a);
            setBackgroundColor(Ui.LINE);
        }
    }
}
