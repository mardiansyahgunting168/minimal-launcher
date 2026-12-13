package com.local.minimal;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal launcher: date, clock, today's screen time and a few pinned apps on black.
 * Swipe up for a searchable list of every app with the keyboard open; swipe down for
 * notifications. Phones stay in portrait; tablets rotate and use two columns in landscape.
 */
public class MainActivity extends Activity {

    /**
     * Apps pinned on first start: Phone, Messages, WhatsApp, Calculator. Each row lists
     * the packages that provide that app on different brands; the first installed wins.
     */
    private static final String[][] DEFAULT_PINS = {
        {"com.android.contacts", "com.google.android.dialer", "com.android.dialer"},
        {"com.android.mms", "com.google.android.apps.messaging", "com.android.messaging"},
        {"com.whatsapp"},
        {"com.miui.calculator", "com.google.android.calculator", "com.android.calculator2"},
    };
    private static final int MAX_PINS = 8;
    static final String PREFS = "launcher";
    private static final String KEY_PINS = "pins_v2";
    private static final String KEY_COLOR_ICONS = "color_icons";

    private static final String KEY_WEEK_VIEW = "screen_time_week";
    private static final String KEY_CALENDAR_MODE = "calendar_mode";
    private static final String KEY_ASKED_CALENDAR = "asked_calendar";
    private static final int REQUEST_CALENDAR = 1;
    private static final int REQUEST_HOME = 2;
    private static final int DAY = 0, WEEK = 1, MONTH = 2;
    private static final String CREDIT = "Aplikasi ini dibuat oleh Mardiansyah Gunting";

    private static final int WHITE = Ui.WHITE;
    private static final int MUTED = Ui.MUTED;
    private static final int FAINT = Ui.FAINT;

    static final class App {
        final String label;
        final ComponentName component;
        App(String label, ComponentName component) {
            this.label = label;
            this.component = component;
        }
    }

    private final List<App> allApps = new ArrayList<>();
    private final List<App> shownApps = new ArrayList<>();
    private final Map<String, Bitmap> iconCache = new HashMap<>();
    private final ExecutorService background = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;

    /** Smallest width of 600dp or more. */
    private boolean tablet;
    /** Tablet in landscape: clock and screen time on the left, apps on the right. */
    private boolean wide;

    private LinearLayout home;
    private LinearLayout pinsView;
    private LinearLayout screenTimeView;
    private CalendarView calendar;
    private ScreenTime.Report lastReport;
    private LinearLayout drawer;
    private EditText search;
    private ListView list;
    private AppAdapter adapter;
    private GestureDetector homeGestures;
    private GestureDetector drawerGestures;

    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            loadApps();
        }
    };

    /** Redraws the calendar when the day changes or the clock is set. */
    private final BroadcastReceiver dateReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            showHomeCalendar();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Configuration cfg = getResources().getConfiguration();
        tablet = cfg.smallestScreenWidthDp >= 600;
        wide = tablet && cfg.screenWidthDp > cfg.screenHeightDp;
        if (!tablet) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        setupWindow();
        setContentView(buildUi());
        setupGestures();
        loadApps();

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(packageReceiver, f);

        IntentFilter dates = new IntentFilter(Intent.ACTION_DATE_CHANGED);
        dates.addAction(Intent.ACTION_TIME_CHANGED);
        dates.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(dateReceiver, dates);
    }

    @Override
    protected void onResume() {
        super.onResume();
        showHomeCalendar();
        refreshScreenTime();
        LockService.start(this);
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(packageReceiver);
        unregisterReceiver(dateReceiver);
        background.shutdownNow();
        super.onDestroy();
    }

    /** Pressing Home while the launcher is open closes the app list. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        closeDrawer(false);
    }

    @Override
    public void onBackPressed() {
        if (drawer.getVisibility() == View.VISIBLE) closeDrawer(true);
    }

    // ---------------------------------------------------------------- UI

    private void setupWindow() {
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.addView(buildHome());
        root.addView(buildDrawer());

        // Draw behind the status and navigation bars, but keep content clear of them.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            int side = sidePadding(wide ? 1200 : 640);
            home.setPadding(side, top + dp(tablet ? 64 : 40), side, bottom + dp(20));
            int listSide = sidePadding(640);
            drawer.setPadding(listSide, top + dp(20), listSide, bottom);
            return insets.consumeSystemWindowInsets();
        });
        return root;
    }

    /** Horizontal padding that keeps content at most maxDp wide, and never under 28dp. */
    private int sidePadding(int maxDp) {
        int width = getResources().getDisplayMetrics().widthPixels;
        return Math.max(dp(tablet ? 56 : 28), (width - dp(maxDp)) / 2);
    }

    private View buildHome() {
        home = new LinearLayout(this);
        home.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.addView(buildClock());

        // Phones show this week in one row; tablets have room for the month.
        calendar = new CalendarView(this, !tablet, tablet ? 40 : 38);
        calendar.setOnClickListener(v -> showCalendar(calendarMode(), Calendar.getInstance()));
        LinearLayout.LayoutParams calp = matchWidth();
        calp.topMargin = dp(tablet ? 40 : 28);
        if (!wide) info.addView(calendar, calp);

        screenTimeView = new LinearLayout(this);
        screenTimeView.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams stp = matchWidth();
        stp.topMargin = dp(tablet ? 40 : 28);
        info.addView(screenTimeView, stp);

        pinsView = new LinearLayout(this);
        pinsView.setOrientation(LinearLayout.VERTICAL);

        TextView hint = text("Swipe up for apps", 11, 500, FAINT);
        hint.setAllCaps(true);
        hint.setLetterSpacing(0.18f);
        hint.setGravity(Gravity.CENTER_HORIZONTAL);
        hint.setOnClickListener(v -> openDrawer());

        if (wide) {
            info.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
            hint.setGravity(Gravity.START);
            info.addView(hint, matchWidth());
            home.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

            LinearLayout right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.CENTER_VERTICAL);
            right.setPadding(dp(48), 0, 0, 0);
            LinearLayout.LayoutParams rcal = matchWidth();
            rcal.bottomMargin = dp(40);
            right.addView(calendar, rcal);
            right.addView(pinsView, matchWidth());
            home.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        } else {
            home.addView(info, matchWidth());
            home.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
            home.addView(pinsView, matchWidth());
            home.addView(new View(this), new LinearLayout.LayoutParams(1, dp(tablet ? 64 : 40)));
            home.addView(hint, matchWidth());
        }
        return home;
    }

    /** Date above a large, light clock. */
    private View buildClock() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        TextClock date = new TextClock(this);
        date.setFormat24Hour("EEEE, d MMMM");
        date.setFormat12Hour("EEEE, d MMMM");
        styleText(date, tablet ? 15 : 13, 500, MUTED);
        date.setAllCaps(true);
        date.setLetterSpacing(0.14f);
        box.addView(date);

        TextClock clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("h:mm");
        styleText(clock, tablet ? 120 : 88, 200, WHITE);
        clock.setLetterSpacing(-0.03f);
        clock.setIncludeFontPadding(false);
        LinearLayout.LayoutParams cp = matchWidth();
        cp.topMargin = dp(6);
        box.addView(clock, cp);

        box.setOnClickListener(v -> launchPackage("com.android.deskclock"));
        box.setOnLongClickListener(v -> { showSettings(); return true; });
        return box;
    }

    private View buildDrawer() {
        drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setBackgroundColor(Color.BLACK);
        drawer.setVisibility(View.GONE);
        // Home stays underneath: a tap on an empty part of the list (its side margins,
        // below the last app) must stop here, not open the calendar or screen time.
        drawer.setClickable(true);

        search = new EditText(this);
        search.setHint("Search apps");
        search.setHintTextColor(FAINT);
        styleText(search, tablet ? 26 : 22, 300, WHITE);
        search.setBackground(null);
        search.setPadding(0, dp(12), 0, dp(12));
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { filter(s.toString()); }
        });
        search.setOnEditorActionListener((v, action, ev) -> {
            boolean go = action == EditorInfo.IME_ACTION_GO
                || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER);
            if (go && !shownApps.isEmpty()) launch(shownApps.get(0));
            return go;
        });
        drawer.addView(search, matchWidth());
        drawer.addView(line(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        list = new ListView(this);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setSelector(android.R.color.transparent);
        list.setPadding(0, dp(8), 0, dp(8));
        list.setClipToPadding(false);
        adapter = new AppAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> launch(shownApps.get(pos)));
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            showAppMenu(shownApps.get(pos));
            return true;
        });
        // Scrolling means browsing, not typing: give the list the full screen.
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int state) {
                if (state == SCROLL_STATE_TOUCH_SCROLL) hideKeyboard();
            }
            @Override public void onScroll(AbsListView v, int a, int b, int c) {}
        });
        drawer.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return drawer;
    }

    private void renderPins() {
        pinsView.removeAllViews();
        for (App app : pinnedApps()) {
            TextView t = text(app.label, tablet ? 26 : 22, 300, WHITE);
            t.setPadding(0, dp(11), 0, dp(11));
            setIcon(t, app, tablet ? 46 : 40);
            t.setOnClickListener(v -> launch(app));
            t.setOnLongClickListener(v -> { showAppMenu(app); return true; });
            pinsView.addView(t, matchWidth());
        }
    }

    // ---------------------------------------------------------------- Screen time

    private void refreshScreenTime() {
        if (!ScreenTime.hasAccess(this)) {
            renderScreenTime(null);
            return;
        }
        background.execute(() -> {
            ScreenTime.Report r;
            try {
                r = ScreenTime.load(getApplicationContext());
            } catch (RuntimeException e) {
                r = null;
            }
            ScreenTime.Report report = r;
            runOnUiThread(() -> renderScreenTime(report));
        });
    }

    private boolean weekView() {
        return prefs.getBoolean(KEY_WEEK_VIEW, false);
    }

    private void setWeekView(boolean week) {
        prefs.edit().putBoolean(KEY_WEEK_VIEW, week).apply();
        renderScreenTime(lastReport);
    }

    /**
     * Today's (or this week's) total with its level, then the three most used apps.
     * Null: no usage access yet.
     */
    private void renderScreenTime(ScreenTime.Report r) {
        lastReport = r;
        screenTimeView.removeAllViews();
        boolean week = weekView();

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.label(this, "Screen time"), Ui.weight(1f));
        if (r != null) head.addView(periodToggle(week, this::setWeekView));
        screenTimeView.addView(head, matchWidth());

        if (r == null) {
            TextView ask = text("Tap to turn on usage access", 15, 400, MUTED);
            ask.setPadding(0, dp(8), 0, 0);
            screenTimeView.addView(ask);
            screenTimeView.setOnClickListener(v -> startActivity(ScreenTime.accessSettings()));
            return;
        }

        LinearLayout total = new LinearLayout(this);
        total.setGravity(Gravity.BOTTOM);
        total.addView(text(ScreenTime.duration(week ? r.week : r.today), tablet ? 34 : 28, 300, WHITE));
        TextView level = text(summary(r, week), 13, 400, MUTED);
        level.setPadding(dp(12), 0, 0, dp(5));
        total.addView(level);
        LinearLayout.LayoutParams tp = matchWidth();
        tp.topMargin = dp(4);
        tp.bottomMargin = dp(6);
        screenTimeView.addView(total, tp);

        List<ScreenTime.AppUsage> apps = week ? r.weekApps : r.apps;
        int rows = Math.min(3, apps.size());
        for (int i = 0; i < rows; i++) screenTimeView.addView(usageRow(apps.get(i), 14, week));
        screenTimeView.setOnClickListener(v -> showScreenTimeDetails(r));
    }

    /** Day: "Moderate · Avg 3h 10m". Week: "Avg 2h 05m/day · Moderate". */
    private static String summary(ScreenTime.Report r, boolean week) {
        if (week) {
            long perDay = r.week / ScreenTime.WEEK_DAYS;
            return "Avg " + ScreenTime.duration(perDay) + "/day  ·  " + ScreenTime.dayLevel(perDay);
        }
        String s = ScreenTime.dayLevel(r.today);
        String avg = ScreenTime.average(r);
        return avg.isEmpty() ? s : s + "  ·  " + avg;
    }

    /** "DAY  WEEK": the chosen period is white, the other faint. */
    private View periodToggle(boolean week, java.util.function.Consumer<Boolean> onChange) {
        return toggle(new String[] {"Day", "Week"}, week ? 1 : 0, i -> onChange.accept(i == 1));
    }

    /** Spaced capitals side by side; the chosen one is white, the others faint. */
    private View toggle(String[] names, int chosen, java.util.function.IntConsumer onChange) {
        LinearLayout box = new LinearLayout(this);
        for (int i = 0; i < names.length; i++) {
            int index = i;
            TextView t = Ui.label(this, names[i]);
            t.setTextColor(i == chosen ? WHITE : FAINT);
            t.setPadding(dp(10), dp(8), dp(i == names.length - 1 ? 0 : 10), dp(8));
            t.setOnClickListener(v -> onChange.accept(index));
            box.addView(t);
        }
        return box;
    }

    /**
     * App name, a "Heavy"/"Addictive" tag when its use per day passes the limit, and its
     * time for the period.
     */
    private View usageRow(ScreenTime.AppUsage u, int sp, boolean week) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));
        TextView name = text(u.label, sp, 400, 0xFFD0D0D0);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String tag = ScreenTime.appLevel(week ? u.millis / ScreenTime.WEEK_DAYS : u.millis);
        if (!tag.isEmpty()) {
            TextView t = text(tag, 10, 600, Color.BLACK);
            t.setAllCaps(true);
            t.setLetterSpacing(0.1f);
            t.setPadding(dp(6), dp(2), dp(6), dp(2));
            t.setBackgroundColor(tag.equals("Addictive") ? WHITE : MUTED);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(10);
            row.addView(t, lp);
        }
        row.addView(text(ScreenTime.duration(u.millis), sp, 400, MUTED));
        return row;
    }

    private void showScreenTimeDetails(ScreenTime.Report r) {
        boolean week = weekView();
        Sheet sheet = new Sheet(this, week ? "Screen time · last 7 days" : "Screen time · today");

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(ScreenTime.duration(week ? r.week : r.today), 30, 300, WHITE));
        texts.addView(text(summary(r, week), 13, 400, MUTED));
        head.addView(texts, Ui.weight(1f));
        head.addView(periodToggle(week, w -> {
            sheet.dismiss();
            setWeekView(w);
            showScreenTimeDetails(r);
        }));
        head.setPadding(0, 0, 0, dp(10));
        sheet.view(head);

        List<ScreenTime.AppUsage> apps = week ? r.weekApps : r.apps;
        int rows = Math.min(15, apps.size());
        for (int i = 0; i < rows; i++) sheet.view(usageRow(apps.get(i), 15, week));
        if (rows == 0) sheet.view(text("No app use yet.", 15, 400, MUTED));
        sheet.note(week
            ? "Tags use the average per day: Heavy 1h+, Addictive 2h+."
            : "Heavy: 1h+ today. Addictive: 2h+ today.");
        sheet.item("Usage access", null, null, () -> startActivity(ScreenTime.accessSettings()));
        sheet.show();
    }

    // ---------------------------------------------------------------- Calendar

    /** The Home calendar, with a dot on the days that have events. */
    private void showHomeCalendar() {
        Calendar now = Calendar.getInstance();
        int mode = tablet ? MONTH : WEEK;
        Calendar[] range = range(mode, now);
        calendar.setMarked(markedDays(Events.load(this, range[0].getTimeInMillis(), range[1].getTimeInMillis())));
        calendar.show(now);
    }

    private int calendarMode() {
        return prefs.getInt(KEY_CALENDAR_MODE, MONTH);
    }

    /**
     * The calendar sheet: Day, Week or Month around {@code anchor}, then every event in
     * that period by day. Tap a day in the grid for that day, an event to open it.
     */
    private void showCalendar(int mode, Calendar anchor) {
        prefs.edit().putInt(KEY_CALENDAR_MODE, mode).apply();
        Sheet sheet = new Sheet(this, null);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.label(this, rangeTitle(mode, anchor));
        title.setTextColor(MUTED);
        head.addView(title, Ui.weight(1f));
        head.addView(toggle(new String[] {"Day", "Week", "Month"}, mode, m -> {
            sheet.dismiss();
            showCalendar(m, anchor);
        }));
        head.setPadding(0, 0, 0, dp(8));
        sheet.view(head);

        Calendar[] range = range(mode, anchor);
        List<Events.Event> events = Events.load(this, range[0].getTimeInMillis(), range[1].getTimeInMillis());
        if (mode != DAY) {
            CalendarView grid = new CalendarView(this, mode == WEEK, 44);
            grid.hideTitle();
            grid.setMarked(markedDays(events));
            grid.setOnDay(d -> { sheet.dismiss(); showCalendar(DAY, d); });
            grid.show(anchor);
            sheet.view(grid);
        }

        LinearLayout nav = new LinearLayout(this);
        nav.setPadding(0, dp(8), 0, 0);
        TextView prev = Ui.label(this, "‹ Previous");
        TextView next = Ui.label(this, "Next ›");
        TextView today = Ui.label(this, "Today");
        next.setGravity(Gravity.END);
        today.setGravity(Gravity.CENTER_HORIZONTAL);
        for (TextView t : new TextView[] {prev, today, next}) {
            t.setTextColor(MUTED);
            t.setPadding(0, dp(12), 0, dp(12));
            nav.addView(t, Ui.weight(1f));
        }
        prev.setOnClickListener(v -> { sheet.dismiss(); showCalendar(mode, shift(mode, anchor, -1)); });
        next.setOnClickListener(v -> { sheet.dismiss(); showCalendar(mode, shift(mode, anchor, 1)); });
        today.setOnClickListener(v -> { sheet.dismiss(); showCalendar(mode, Calendar.getInstance()); });
        sheet.view(nav);

        if (!Events.hasAccess(this)) {
            sheet.item("Show your events", "Allow access to the calendars on this device", null,
                this::askCalendarAccess);
        } else if (events.isEmpty()) {
            sheet.note(mode == DAY ? "No events this day." : mode == WEEK ? "No events this week." : "No events this month.");
        } else {
            addAgenda(sheet, events, range);
        }
        sheet.item("Open calendar app", null, null, this::openCalendarApp);
        sheet.show();
    }

    /**
     * Events under a heading per day; an event over several days is listed on each. When
     * the period includes today, the list starts at today.
     */
    private void addAgenda(Sheet sheet, List<Events.Event> events, Calendar[] range) {
        java.text.SimpleDateFormat dayName = new java.text.SimpleDateFormat("EEEE, d MMMM", Locale.getDefault());
        // A period that includes today lists from today on: past days are rarely wanted.
        Calendar day = (Calendar) range[0].clone();
        Calendar today = range(DAY, Calendar.getInstance())[0];
        if (today.after(day) && today.before(range[1])) day = today;
        while (day.before(range[1])) {
            long from = day.getTimeInMillis();
            Calendar nextDay = (Calendar) day.clone();
            nextDay.add(Calendar.DAY_OF_MONTH, 1);
            long to = nextDay.getTimeInMillis();
            boolean first = true;
            for (Events.Event e : events) {
                if (e.end <= from || e.begin >= to) continue;
                if (first) {
                    TextView h = Ui.label(this, dayName.format(day.getTime()));
                    h.setTextColor(sameDay(day, Calendar.getInstance()) ? WHITE : FAINT);
                    h.setPadding(0, dp(16), 0, dp(2));
                    sheet.view(h);
                    first = false;
                }
                sheet.item(e.title, Events.time(this, e), null, () -> Events.open(this, e));
            }
            day = nextDay;
        }
    }

    private void askCalendarAccess() {
        boolean asked = prefs.getBoolean(KEY_ASKED_CALENDAR, false);
        if (asked && !shouldShowRequestPermissionRationale(android.Manifest.permission.READ_CALENDAR)) {
            // Denied for good: only the app's settings page can turn it on now.
            Toast.makeText(this, "Allow Calendar under Permissions", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null)));
            return;
        }
        prefs.edit().putBoolean(KEY_ASKED_CALENDAR, true).apply();
        requestPermissions(new String[] {android.Manifest.permission.READ_CALENDAR}, REQUEST_CALENDAR);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code != REQUEST_CALENDAR || !Events.hasAccess(this)) return;
        showHomeCalendar();
        showCalendar(calendarMode(), Calendar.getInstance());
    }

    /** [start, end) of the day, week or month containing {@code anchor}, at local midnight. */
    private static Calendar[] range(int mode, Calendar anchor) {
        Calendar start = (Calendar) anchor.clone();
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        Calendar end = (Calendar) start.clone();
        if (mode == DAY) {
            end.add(Calendar.DAY_OF_MONTH, 1);
        } else if (mode == WEEK) {
            int back = (start.get(Calendar.DAY_OF_WEEK) - start.getFirstDayOfWeek() + 7) % 7;
            start.add(Calendar.DAY_OF_MONTH, -back);
            end = (Calendar) start.clone();
            end.add(Calendar.DAY_OF_MONTH, 7);
        } else {
            start.set(Calendar.DAY_OF_MONTH, 1);
            end = (Calendar) start.clone();
            end.add(Calendar.MONTH, 1);
        }
        return new Calendar[] {start, end};
    }

    /** "Sunday, 13 December", "7 – 13 Dec 2026" or "December 2026". */
    private static String rangeTitle(int mode, Calendar anchor) {
        Locale l = Locale.getDefault();
        if (mode == DAY) return new java.text.SimpleDateFormat("EEEE, d MMMM yyyy", l).format(anchor.getTime());
        if (mode == MONTH) return new java.text.SimpleDateFormat("MMMM yyyy", l).format(anchor.getTime());
        Calendar[] r = range(WEEK, anchor);
        Calendar last = (Calendar) r[1].clone();
        last.add(Calendar.DAY_OF_MONTH, -1);
        return new java.text.SimpleDateFormat("d MMM", l).format(r[0].getTime()) + " – "
            + new java.text.SimpleDateFormat("d MMM yyyy", l).format(last.getTime());
    }

    private static Calendar shift(int mode, Calendar anchor, int by) {
        Calendar c = (Calendar) anchor.clone();
        c.add(mode == DAY ? Calendar.DAY_OF_MONTH : mode == WEEK ? Calendar.WEEK_OF_YEAR : Calendar.MONTH, by);
        return c;
    }

    /** Every day an event touches, as {@link CalendarView#key}. */
    private static java.util.Set<Integer> markedDays(List<Events.Event> events) {
        java.util.Set<Integer> days = new java.util.HashSet<>();
        for (Events.Event e : events) {
            Calendar d = Calendar.getInstance();
            d.setTimeInMillis(e.begin);
            // An event ending exactly at midnight does not touch the next day.
            for (int i = 0; i < 62 && d.getTimeInMillis() < e.end; i++) {
                days.add(CalendarView.key(d));
                d.add(Calendar.DAY_OF_MONTH, 1);
                d.set(Calendar.HOUR_OF_DAY, 0);
                d.set(Calendar.MINUTE, 0);
                d.set(Calendar.SECOND, 0);
                d.set(Calendar.MILLISECOND, 0);
            }
        }
        return days;
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
            && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private void openCalendarApp() {
        Uri today = Uri.parse("content://com.android.calendar/time/" + System.currentTimeMillis());
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, today));
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, "No calendar app installed", Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------- Settings

    /** Long-press on the clock. */
    private void showSettings() {
        new Sheet(this, "Launcher settings")
            .item("Icon style", "Tap to switch",
                colorIcons() ? "Color" : "Monochrome", () -> {
                    prefs.edit().putBoolean(KEY_COLOR_ICONS, !colorIcons()).apply();
                    iconCache.clear();
                    renderPins();
                    adapter.notifyDataSetChanged();
                })
            .item("Screen time period", null, weekView() ? "Week" : "Day",
                () -> setWeekView(!weekView()))
            .item("Lock screen", "Clock and next events before you unlock",
                LockService.enabled(this) ? "On" : "Off", this::toggleLockScreen)
            .item("Always-on clock", "Screen saver while charging: choose Minimal clock", null,
                this::openScreenSaverSettings)
            .item("Essential apps", "Brave, F-Droid, FUTO Keyboard", null, this::showEssentials)
            .item("Screen time access", null, null, () -> startActivity(ScreenTime.accessSettings()))
            .item(isDefaultHome() ? "Default launcher" : "Set as default launcher",
                isDefaultHome() ? "Minimal is your Home app" : "Use Minimal when you press Home",
                isDefaultHome() ? "✓" : null, this::requestDefaultHome)
            .item("About", null, null, this::showAbout)
            .note(CREDIT)
            .show();
    }

    /**
     * Turns the lock screen on or off. It needs "Display over other apps" to appear when
     * the screen turns on; without it, this opens that setting first.
     */
    private void toggleLockScreen() {
        boolean on = !LockService.enabled(this);
        if (on && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow Minimal to display over other apps, then turn Lock screen on again",
                Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.fromParts("package", getPackageName(), null)));
            return;
        }
        LockService.setEnabled(this, on);
        Toast.makeText(this, on ? "Lock screen on" : "Lock screen off", Toast.LENGTH_SHORT).show();
    }

    /** Whether pressing Home opens Minimal. */
    private boolean isDefaultHome() {
        if (Build.VERSION.SDK_INT >= 29) {
            android.app.role.RoleManager rm = getSystemService(android.app.role.RoleManager.class);
            if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) {
                return rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME);
            }
        }
        ResolveInfo home = getPackageManager().resolveActivity(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return home != null && home.activityInfo != null && getPackageName().equals(home.activityInfo.packageName);
    }

    /**
     * Asks the system to make Minimal the Home app: the role dialog on Android 10+, the
     * Home app setting otherwise, or when already default (to switch back) or when the
     * dialog is unavailable or refused.
     */
    private void requestDefaultHome() {
        if (!isDefaultHome() && Build.VERSION.SDK_INT >= 29) {
            android.app.role.RoleManager rm = getSystemService(android.app.role.RoleManager.class);
            if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) {
                try {
                    startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), REQUEST_HOME);
                    return;
                } catch (android.content.ActivityNotFoundException e) {
                    // Fall through to the settings page.
                }
            }
        }
        openHomeSettings();
    }

    private void openHomeSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (android.content.ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != REQUEST_HOME) return;
        // Some builds (Huawei among them) close the role dialog at once, or the user
        // dismissed it: offer the settings page, where the choice is always possible.
        if (!isDefaultHome()) openHomeSettings();
        else Toast.makeText(this, "Minimal is now your Home app", Toast.LENGTH_SHORT).show();
    }

    private void openScreenSaverSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_DREAM_SETTINGS));
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, "This device has no screen saver setting", Toast.LENGTH_SHORT).show();
        }
    }

    private void showAbout() {
        String version;
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            version = "";
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(text("Minimal Launcher", 22, 300, WHITE));
        box.addView(text("Version " + version, 13, 400, MUTED));
        TextView credit = text(CREDIT, 16, 400, Ui.SOFT);
        credit.setPadding(0, dp(18), 0, dp(4));
        box.addView(credit);
        box.addView(text("Open source under the MIT License. No ads, no tracking.", 13, 400, MUTED));
        box.setPadding(0, 0, 0, dp(8));
        new Sheet(this, "About").view(box).show();
    }

    /** Brave, F-Droid and FUTO Keyboard: installed ones open, missing ones go to their download page. */
    private void showEssentials() {
        Sheet sheet = new Sheet(this, "Essential apps");
        for (Essentials.Item item : Essentials.ITEMS) {
            boolean have = Essentials.installed(this, item);
            sheet.item(item.name, item.description, have ? "OPEN" : "GET",
                () -> Essentials.open(this, item));
        }
        sheet.note("Android lets apps install other apps only with your confirmation.");
        sheet.show();
    }

    // ---------------------------------------------------------------- Gestures

    private void setupGestures() {
        homeGestures = new GestureDetector(this, new Fling() {
            @Override void onUp() { openDrawer(); }
            @Override void onDown() { expandNotifications(); }
        });
        drawerGestures = new GestureDetector(this, new Fling() {
            @Override void onDown() {
                if (!list.canScrollVertically(-1)) closeDrawer(true);
            }
        });
    }

    private float downX, downY;
    private boolean swiping;

    /**
     * Watch every touch, so a swipe that starts on a pinned app still counts as a swipe.
     * Once the finger has moved past the touch slop the gesture is a swipe, not a tap:
     * the views underneath get ACTION_CANCEL, so no app opens and no long-press fires.
     * On Home any direction counts; in the app list only sideways moves do, because the
     * list needs vertical moves to scroll and cancels its own taps when it does.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        boolean inList = drawer.getVisibility() == View.VISIBLE;
        (inList ? drawerGestures : homeGestures).onTouchEvent(ev);

        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                swiping = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!swiping) {
                    float dx = Math.abs(ev.getX() - downX), dy = Math.abs(ev.getY() - downY);
                    int slop = ViewConfiguration.get(this).getScaledTouchSlop();
                    swiping = inList ? dx > slop && dx > dy : dx > slop || dy > slop;
                    if (swiping) {
                        MotionEvent cancel = MotionEvent.obtain(ev);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                    }
                }
                break;
            default:
                break;
        }
        if (swiping) return true;
        return super.dispatchTouchEvent(ev);
    }

    private abstract class Fling extends GestureDetector.SimpleOnGestureListener {
        void onUp() {}
        void onDown() {}

        @Override
        public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
            if (e1 == null) return false;
            float dy = e2.getY() - e1.getY();
            float dx = e2.getX() - e1.getX();
            if (Math.abs(dy) < dp(60) || Math.abs(dy) < Math.abs(dx) || Math.abs(vy) < 400) {
                return false;
            }
            if (dy < 0) onUp(); else onDown();
            return true;
        }
    }

    private void openDrawer() {
        if (drawer.getVisibility() == View.VISIBLE) return;
        search.setText("");
        list.setSelection(0);
        drawer.setAlpha(0f);
        drawer.setTranslationY(dp(40));
        drawer.setVisibility(View.VISIBLE);
        drawer.animate().alpha(1f).translationY(0).setDuration(160).start();
        home.animate().alpha(0f).setDuration(160)
            .withEndAction(() -> home.setVisibility(View.INVISIBLE)).start();
        showKeyboard();
    }

    /** Focus the search field and open the keyboard, so typing can start at once. */
    private void showKeyboard() {
        search.requestFocus();
        // The field must be laid out and focused in the window before the IME accepts it.
        search.postDelayed(() -> {
            if (drawer.getVisibility() != View.VISIBLE) return;
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            imm.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
        }, 80);
    }

    private void closeDrawer(boolean animate) {
        hideKeyboard();
        search.clearFocus();
        if (drawer.getVisibility() != View.VISIBLE) return;
        if (!animate) {
            drawer.animate().cancel();
            home.animate().cancel();
            drawer.setVisibility(View.GONE);
            home.setVisibility(View.VISIBLE);
            home.setAlpha(1f);
            return;
        }
        home.setVisibility(View.VISIBLE);
        home.animate().alpha(1f).setDuration(140).start();
        drawer.animate().alpha(0f).translationY(dp(40)).setDuration(140)
            .withEndAction(() -> drawer.setVisibility(View.GONE)).start();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    /** StatusBarManager.expandNotificationsPanel is not public API; fail quietly. */
    private void expandNotifications() {
        try {
            Object sb = getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager")
                .getMethod("expandNotificationsPanel").invoke(sb);
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- Apps

    private void loadApps() {
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        PackageManager pm = getPackageManager();
        allApps.clear();
        iconCache.clear();
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            allApps.add(new App(ri.loadLabel(pm).toString().trim(),
                new ComponentName(pkg, ri.activityInfo.name)));
        }
        Collections.sort(allApps, (a, b) -> a.label.compareToIgnoreCase(b.label));
        filter(search.getText().toString());
        renderPins();
    }

    private boolean colorIcons() {
        return prefs.getBoolean(KEY_COLOR_ICONS, true);
    }

    /** Puts the app's icon (coloured or flat white, per setting) left of the label. */
    private void setIcon(TextView t, App app, int sizeDp) {
        int size = dp(sizeDp);
        boolean color = colorIcons();
        String key = app.component.flattenToString() + "@" + size + (color ? "c" : "m");
        Bitmap b = iconCache.get(key);
        if (b == null) {
            try {
                Drawable icon = getPackageManager().getActivityIcon(app.component);
                b = color ? IconRenderer.renderColor(icon, size)
                    : IconRenderer.render(icon, size, dp(1) * 1.2f);
            } catch (PackageManager.NameNotFoundException e) {
                b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            }
            iconCache.put(key, b);
        }
        BitmapDrawable d = new BitmapDrawable(getResources(), b);
        d.setBounds(0, 0, size, size);
        t.setCompoundDrawables(d, null, null, null);
        t.setCompoundDrawablePadding(dp(18));
        t.setGravity(Gravity.CENTER_VERTICAL);
    }

    private void filter(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        shownApps.clear();
        for (App a : allApps) {
            if (q.isEmpty() || a.label.toLowerCase(Locale.ROOT).contains(q)) shownApps.add(a);
        }
        adapter.notifyDataSetChanged();
    }

    private App find(String flat) {
        for (App a : allApps) if (a.component.flattenToString().equals(flat)) return a;
        return null;
    }

    private List<String> pinIds() {
        List<String> ids = new ArrayList<>();
        String saved = prefs.getString(KEY_PINS, null);
        if (saved == null) {
            for (String[] choices : DEFAULT_PINS) {
                for (String pkg : choices) {
                    App a = firstOfPackage(pkg);
                    if (a != null) {
                        ids.add(a.component.flattenToString());
                        break;
                    }
                }
            }
            savePins(ids);
        } else if (!saved.isEmpty()) {
            Collections.addAll(ids, saved.split("\\|"));
        }
        return ids;
    }

    /**
     * The package's launcher entry. com.android.contacts holds the dialer on Xiaomi and
     * Huawei but only the contact list elsewhere, so from it only a dialer entry counts.
     */
    private App firstOfPackage(String pkg) {
        boolean dialerOnly = pkg.equals("com.android.contacts");
        for (App a : allApps) {
            if (!a.component.getPackageName().equals(pkg)) continue;
            String cls = a.component.getClassName();
            boolean dialer = cls.contains("Dialer") || cls.contains("TwelveKey");
            if (dialer || !dialerOnly) return a;
        }
        return null;
    }

    private void savePins(List<String> ids) {
        prefs.edit().putString(KEY_PINS, String.join("|", ids)).apply();
    }

    private List<App> pinnedApps() {
        List<App> apps = new ArrayList<>();
        for (String id : pinIds()) {
            App a = find(id);
            if (a != null) apps.add(a);
        }
        return apps;
    }

    private void togglePin(App app) {
        List<String> ids = pinIds();
        String id = app.component.flattenToString();
        if (ids.remove(id)) {
            savePins(ids);
        } else if (ids.size() >= MAX_PINS) {
            Toast.makeText(this, "Home holds up to " + MAX_PINS + " apps", Toast.LENGTH_SHORT).show();
            return;
        } else {
            ids.add(id);
            savePins(ids);
        }
        renderPins();
    }

    private void showAppMenu(App app) {
        boolean pinned = pinIds().contains(app.component.flattenToString());
        String pkg = app.component.getPackageName();
        new Sheet(this, app.label)
            .item(pinned ? "Remove from Home" : "Add to Home", () -> togglePin(app))
            .item("App info", () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", pkg, null))))
            .item("Uninstall", () -> startActivity(new Intent(Intent.ACTION_DELETE,
                Uri.fromParts("package", pkg, null))))
            .show();
    }

    private void launch(App app) {
        Intent i = new Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Can't open " + app.label, Toast.LENGTH_SHORT).show();
            loadApps();
        }
    }

    private void launchPackage(String pkg) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) startActivity(i);
    }

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return shownApps.size(); }
        @Override public Object getItem(int p) { return shownApps.get(p); }
        @Override public long getItemId(int p) { return p; }

        @Override
        public View getView(int p, View convert, ViewGroup parent) {
            TextView t = (TextView) convert;
            if (t == null) {
                t = text("", tablet ? 20 : 18, 300, WHITE);
                t.setPadding(0, dp(9), 0, dp(9));
            }
            App app = shownApps.get(p);
            t.setText(app.label);
            setIcon(t, app, tablet ? 36 : 32);
            return t;
        }
    }

    // ---------------------------------------------------------------- Helpers

    private TextView text(String s, int sp, int weight, int color) {
        return Ui.text(this, s, sp, weight, color);
    }

    private void styleText(TextView t, int sp, int weight, int color) {
        Ui.style(t, sp, weight, color);
    }

    private View line() {
        View v = new View(this);
        v.setBackgroundColor(Ui.LINE);
        return v;
    }

    private LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int v) {
        return Ui.dp(this, v);
    }
}
