package com.local.minimal;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Process;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Today's screen time per app, read from the system usage events, plus the average
 * of the previous seven days so a heavy day stands out.
 *
 * Foreground time is summed from activity resumed/paused events, the same source the
 * system's own Digital Wellbeing uses. It needs the "Usage access" special permission.
 */
final class ScreenTime {
    static final long MINUTE = 60_000L;
    static final long HOUR = 60 * MINUTE;

    /** Daily totals above these mark the day, and single apps, as heavy or worse. */
    static final long DAY_MODERATE = 2 * HOUR;
    static final long DAY_HIGH = 4 * HOUR;
    static final long APP_HEAVY = HOUR;
    static final long APP_ADDICTIVE = 2 * HOUR;

    // UsageEvents.Event constants; the names changed in API 29 but the values did not.
    private static final int RESUMED = 1;
    private static final int PAUSED = 2;
    private static final int STOPPED = 23;
    private static final int SCREEN_ON = 15;
    private static final int SCREEN_OFF = 16;

    static final class AppUsage {
        final String packageName;
        final String label;
        final long millis;
        AppUsage(String packageName, String label, long millis) {
            this.packageName = packageName;
            this.label = label;
            this.millis = millis;
        }
    }

    static final class Report {
        final long today;
        /** Average daily total over the previous seven days that have any usage; 0 if none. */
        final long weekAverage;
        /** Today's apps, most used first. */
        final List<AppUsage> apps;
        /** Total over the last seven days, today included. */
        final long week;
        /** The last seven days' apps, most used first. */
        final List<AppUsage> weekApps;
        Report(long today, long weekAverage, List<AppUsage> apps, long week, List<AppUsage> weekApps) {
            this.today = today;
            this.weekAverage = weekAverage;
            this.apps = apps;
            this.week = week;
            this.weekApps = weekApps;
        }
    }

    /** Days in the weekly view: today and the six before it. */
    static final int WEEK_DAYS = 7;

    private ScreenTime() {}

    static boolean hasAccess(Context c) {
        AppOpsManager ops = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
        int mode = Build.VERSION.SDK_INT >= 29
            ? ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName())
            : ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
        if (mode == AppOpsManager.MODE_DEFAULT) {
            return c.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS)
                == PackageManager.PERMISSION_GRANTED;
        }
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    /** Reads usage from the system; call off the main thread. */
    static Report load(Context c) {
        long now = System.currentTimeMillis();
        long midnight = startOfDay(now);
        Map<String, Long> today = foreground(c, midnight, now);

        Map<String, Long> week = new HashMap<>(today);
        long pastSum = 0;
        int daysWithUse = 0;
        for (int d = 1; d <= 7; d++) {
            long start = midnight - d * 24 * HOUR;
            Map<String, Long> day = foreground(c, start, start + 24 * HOUR);
            long total = sum(day);
            if (total > 0) {
                pastSum += total;
                daysWithUse++;
            }
            if (d < WEEK_DAYS) {
                for (Map.Entry<String, Long> e : day.entrySet()) week.merge(e.getKey(), e.getValue(), Long::sum);
            }
        }

        PackageManager pm = c.getPackageManager();
        return new Report(sum(today), daysWithUse == 0 ? 0 : pastSum / daysWithUse,
            ranked(pm, today), sum(week), ranked(pm, week));
    }

    /** Apps with at least a minute of use, most used first. */
    private static List<AppUsage> ranked(PackageManager pm, Map<String, Long> usage) {
        List<AppUsage> apps = new ArrayList<>();
        for (Map.Entry<String, Long> e : usage.entrySet()) {
            if (e.getValue() < MINUTE) continue;
            apps.add(new AppUsage(e.getKey(), label(pm, e.getKey()), e.getValue()));
        }
        Collections.sort(apps, (a, b) -> Long.compare(b.millis, a.millis));
        return apps;
    }

    /** Foreground time per launchable app between start and end. */
    private static Map<String, Long> foreground(Context c, long start, long end) {
        UsageStatsManager usm = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
        UsageEvents events = usm.queryEvents(start, end);
        Map<String, Long> totals = new HashMap<>();
        // Per app: when it came to the front, and which of its activities are resumed.
        // An app's session runs while any of its activities is resumed, so a hand-over
        // between two of its activities neither splits nor ends it. STOPPED usually follows
        // PAUSED for the same activity; it only matters when the PAUSED event is missing.
        Map<String, Long> since = new HashMap<>();
        Map<String, Set<String>> resumed = new HashMap<>();
        Set<String> seen = new HashSet<>();
        long screenOn = start;
        UsageEvents.Event e = new UsageEvents.Event();
        while (events.hasNextEvent()) {
            events.getNextEvent(e);
            String pkg = e.getPackageName();
            String cls = e.getClassName();
            long t = e.getTimeStamp();
            switch (e.getEventType()) {
                case RESUMED: {
                    Set<String> active = resumed.computeIfAbsent(pkg, k -> new HashSet<>());
                    if (active.isEmpty()) since.put(pkg, t);
                    active.add(cls);
                    seen.add(pkg);
                    break;
                }
                case PAUSED:
                case STOPPED: {
                    Set<String> active = resumed.get(pkg);
                    if (active != null && active.remove(cls)) {
                        if (active.isEmpty()) {
                            add(totals, pkg, t - since.remove(pkg));
                            resumed.remove(pkg);
                        }
                    } else if (!seen.contains(pkg)) {
                        // First event for this app is a pause: it was in front when the window
                        // began, but no earlier than the last time the screen came on.
                        add(totals, pkg, t - screenOn);
                    }
                    seen.add(pkg);
                    break;
                }
                case SCREEN_ON:
                    screenOn = t;
                    break;
                case SCREEN_OFF:
                    for (Map.Entry<String, Long> o : since.entrySet()) add(totals, o.getKey(), t - o.getValue());
                    since.clear();
                    resumed.clear();
                    break;
                default:
                    break;
            }
        }
        long stop = Math.min(end, System.currentTimeMillis());
        for (Map.Entry<String, Long> o : since.entrySet()) add(totals, o.getKey(), stop - o.getValue());

        // Count only apps a person opens: not this launcher, not system UI.
        PackageManager pm = c.getPackageManager();
        totals.keySet().removeIf(p -> p.equals(c.getPackageName())
            || pm.getLaunchIntentForPackage(p) == null);
        return totals;
    }

    private static void add(Map<String, Long> m, String pkg, long ms) {
        if (ms > 0) m.merge(pkg, ms, Long::sum);
    }

    private static long sum(Map<String, Long> m) {
        long s = 0;
        for (long v : m.values()) s += v;
        return s;
    }

    private static String label(PackageManager pm, String pkg) {
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private static long startOfDay(long t) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(t);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    // ---------------------------------------------------------------- Wording

    static String duration(long ms) {
        long m = ms / MINUTE;
        if (m < 1) return "<1m";
        if (m < 60) return m + "m";
        return (m / 60) + "h " + String.format("%02dm", m % 60);
    }

    static String dayLevel(long ms) {
        if (ms >= DAY_HIGH) return "High";
        if (ms >= DAY_MODERATE) return "Moderate";
        return "Balanced";
    }

    /** "Addictive", "Heavy" or "" for a single app's use per day. */
    static String appLevel(long ms) {
        if (ms >= APP_ADDICTIVE) return "Addictive";
        if (ms >= APP_HEAVY) return "Heavy";
        return "";
    }

    /**
     * "Avg 3h 10m", or "" when there is no history yet. Today is still running, so a
     * percentage against full past days would read low every morning; the plain
     * average lets the reader compare.
     */
    static String average(Report r) {
        return r.weekAverage > 0 ? "Avg " + duration(r.weekAverage) : "";
    }

    static Intent accessSettings() {
        return new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS);
    }
}
