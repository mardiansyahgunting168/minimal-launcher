package com.local.minimal;

import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.view.Gravity;
import android.widget.FrameLayout;

import java.util.Random;

/**
 * The always-on screen: Android's screen saver ("Daydream") showing the clock face on
 * black, dimmed, while the device charges or sits in a dock. Pick it under Settings >
 * Display > Screen saver. The face moves a little every minute so nothing burns in.
 */
public final class ClockDream extends DreamService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private ClockFace face;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            face.refresh();
            int range = Ui.dp(ClockDream.this, 24);
            face.setTranslationX(random.nextInt(2 * range + 1) - range);
            face.setTranslationY(random.nextInt(2 * range + 1) - range);
            handler.postDelayed(this, 60_000);
        }
    };

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(false);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        face = new ClockFace(this);
        face.setAlpha(0.8f);
        int side = Ui.dp(this, Ui.tablet(this) ? 56 : 28);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
        lp.leftMargin = side;
        lp.rightMargin = side;
        root.addView(face, lp);
        setContentView(root);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        handler.post(tick);
    }

    @Override
    public void onDreamingStopped() {
        handler.removeCallbacks(tick);
        super.onDreamingStopped();
    }
}
