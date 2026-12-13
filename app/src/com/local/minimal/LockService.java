package com.local.minimal;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;

/**
 * Keeps the lock screen ready: when the screen turns off, opens {@link LockActivity} so
 * it is the first thing seen when the screen turns on again. Android only lets an app
 * start a screen from the background with "Display over other apps", and only keeps
 * this listener alive as a foreground service, hence the quiet notification.
 */
public final class LockService extends Service {
    static final String KEY_ENABLED = "lock_screen";
    private static final String CHANNEL = "lock";

    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            showLockScreen();
        }
    };

    static boolean enabled(Context c) {
        return prefs(c).getBoolean(KEY_ENABLED, false);
    }

    static void setEnabled(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_ENABLED, on).apply();
        if (on) start(c);
        else c.stopService(new Intent(c, LockService.class));
    }

    /** Starts the service if the lock screen is on and allowed; safe to call often. */
    static void start(Context c) {
        if (!enabled(c) || !Settings.canDrawOverlays(c)) return;
        try {
            c.startForegroundService(new Intent(c, LockService.class));
        } catch (RuntimeException e) {
            // Not allowed from the background right now: Home starts it on next resume.
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Lock screen",
            NotificationManager.IMPORTANCE_MIN));
        Notification n = new Notification.Builder(this, CHANNEL)
            .setSmallIcon(getApplicationInfo().icon)
            .setContentTitle("Lock screen is on")
            .setContentText("Turn it off in Launcher settings")
            .setOngoing(true)
            .build();
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(1, n);
            }
        } catch (RuntimeException e) {
            stopSelf();
            return;
        }
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!enabled(this)) stopSelf();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try {
            unregisterReceiver(screenOff);
        } catch (IllegalArgumentException e) {
            // Never registered: startForeground failed.
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void showLockScreen() {
        // During a call the screen turns off at the ear: leave the call screen alone.
        AudioManager am = getSystemService(AudioManager.class);
        int mode = am == null ? AudioManager.MODE_NORMAL : am.getMode();
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
                || mode == AudioManager.MODE_RINGTONE) {
            return;
        }
        try {
            startActivity(new Intent(this, LockActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (RuntimeException e) {
            // Blocked by the system (permission revoked): nothing to show.
        }
    }

    /** Restarts the service after a reboot or an update of the launcher. */
    public static final class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            start(c);
        }
    }
}
