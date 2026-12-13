package com.local.minimal;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * The launcher's lock screen: the clock face shown over the system lock screen when the
 * screen turns on. Swipe up to unlock: the system's own PIN, pattern or fingerprint
 * check still runs, this screen only sits in front of it.
 */
public final class LockActivity extends Activity {
    private ClockFace face;
    private float downY;

    /** Unlocked some other way, such as with a fingerprint: get out of the way. */
    private final BroadcastReceiver unlocked = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            finish();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
        } else {
            w.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        }
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        face = new ClockFace(this);
        root.addView(face, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        TextView hint = Ui.label(this, "Swipe up to unlock");
        hint.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(hint, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int side = Ui.dp(this, Ui.tablet(this) ? 56 : 28);
            face.setPadding(side, insets.getSystemWindowInsetTop() + Ui.dp(this, Ui.tablet(this) ? 64 : 40), side, 0);
            hint.setPadding(side, 0, side, insets.getSystemWindowInsetBottom() + Ui.dp(this, 28));
            return insets.consumeSystemWindowInsets();
        });
        setContentView(root);
        registerReceiver(unlocked, new IntentFilter(Intent.ACTION_USER_PRESENT));
    }

    @Override
    protected void onResume() {
        super.onResume();
        face.refresh();
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(unlocked);
        super.onDestroy();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) downY = ev.getY();
        if (ev.getActionMasked() == MotionEvent.ACTION_UP && downY - ev.getY() > Ui.dp(this, 80)) unlock();
        return true;
    }

    @Override
    public void onBackPressed() {
        unlock();
    }

    /** Hands over to the system lock screen (PIN, pattern, fingerprint), or just closes. */
    private void unlock() {
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (km == null || !km.isKeyguardLocked()) {
            finish();
            return;
        }
        km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override public void onDismissSucceeded() {
                finish();
            }
        });
    }
}
