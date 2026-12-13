package com.local.minimal;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Minimal text launcher: clock, date and a short list of pinned apps on the home
 * screen; swipe up for a searchable list of every app; swipe down for notifications.
 */
public class MainActivity extends Activity {

    /** Apps pinned on first start, in order, when they are installed. */
    private static final String[] DEFAULT_PINS = {
        "com.android.contacts", "com.android.mms", "com.whatsapp", "com.miui.calculator",
    };
    private static final int MAX_PINS = 8;
    private static final String PREFS = "launcher";
    private static final String KEY_PINS = "pins_v2";
    private static final String KEY_COLOR_ICONS = "color_icons";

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
    private SharedPreferences prefs;

    private LinearLayout home;
    private LinearLayout pinsView;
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

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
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
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(packageReceiver);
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

        // Home: clock, date, pinned apps, hint.
        home = new LinearLayout(this);
        home.setOrientation(LinearLayout.VERTICAL);
        home.setPadding(dp(32), dp(48), dp(32), dp(24));

        TextClock clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("HH:mm");
        style(clock, 64, "sans-serif-thin");
        clock.setOnClickListener(v -> launchPackage("com.android.deskclock"));
        clock.setOnLongClickListener(v -> { showIconStyleMenu(); return true; });
        home.addView(clock);

        TextClock date = new TextClock(this);
        date.setFormat24Hour("EEEE, d MMMM");
        date.setFormat12Hour("EEEE, d MMMM");
        style(date, 16, "sans-serif-light");
        date.setAlpha(0.85f);
        home.addView(date);

        View spacer = new View(this);
        home.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        pinsView = new LinearLayout(this);
        pinsView.setOrientation(LinearLayout.VERTICAL);
        home.addView(pinsView);

        View spacer2 = new View(this);
        home.addView(spacer2, new LinearLayout.LayoutParams(1, 0, 1f));

        TextView hint = new TextView(this);
        hint.setText("geser ke atas untuk semua aplikasi");
        style(hint, 12, "sans-serif-light");
        hint.setAlpha(0.55f);
        hint.setGravity(Gravity.CENTER_HORIZONTAL);
        hint.setOnClickListener(v -> openDrawer());
        home.addView(hint, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(home);

        // Drawer: search field and the full app list over a dark scrim.
        drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setBackgroundColor(Color.BLACK);
        drawer.setPadding(dp(32), dp(24), dp(32), 0);
        drawer.setVisibility(View.GONE);

        search = new EditText(this);
        search.setHint("Cari aplikasi");
        search.setHintTextColor(0x88FFFFFF);
        search.setTextColor(Color.WHITE);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        search.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        search.setBackground(null);
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_GO);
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
        drawer.addView(search);

        list = new ListView(this);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setSelector(android.R.color.transparent);
        adapter = new AppAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> launch(shownApps.get(pos)));
        // Scrolling means browsing, not typing: give the list the full screen.
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView v, int state) {
                if (state == SCROLL_STATE_TOUCH_SCROLL) hideKeyboard();
            }
            @Override public void onScroll(android.widget.AbsListView v, int a, int b, int c) {}
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            showAppMenu(shownApps.get(pos));
            return true;
        });
        drawer.addView(list, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(drawer);

        // Draw behind the status and navigation bars, but keep content clear of them.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            home.setPadding(dp(32), top + dp(48), dp(32), bottom + dp(24));
            drawer.setPadding(dp(32), top + dp(24), dp(32), bottom);
            return insets.consumeSystemWindowInsets();
        });
        return root;
    }

    private void style(TextView t, int sp, String font) {
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(Typeface.create(font, Typeface.NORMAL));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void renderPins() {
        pinsView.removeAllViews();
        for (App app : pinnedApps()) {
            TextView t = new TextView(this);
            t.setText(app.label);
            style(t, 24, "sans-serif-light");
            t.setPadding(0, dp(12), 0, dp(12));
            setIcon(t, app, 40);
            t.setOnClickListener(v -> launch(app));
            t.setOnLongClickListener(v -> { showAppMenu(app); return true; });
            pinsView.addView(t);
        }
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

    /** Watch every touch, so a swipe that starts on a pinned app still counts. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        GestureDetector g = drawer.getVisibility() == View.VISIBLE ? drawerGestures : homeGestures;
        g.onTouchEvent(ev);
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
        home.animate().alpha(0f).setDuration(160).start();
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
            home.setAlpha(1f);
            return;
        }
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

    /** Long-press on the clock: choose between coloured and black-and-white icons. */
    private void showIconStyleMenu() {
        String[] items = {"Ikon berwarna", "Ikon hitam-putih"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Gaya ikon")
            .setSingleChoiceItems(items, colorIcons() ? 0 : 1, (d, which) -> {
                prefs.edit().putBoolean(KEY_COLOR_ICONS, which == 0).apply();
                iconCache.clear();
                renderPins();
                adapter.notifyDataSetChanged();
                d.dismiss();
            })
            .show();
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
            for (String pkg : DEFAULT_PINS) {
                App a = firstOfPackage(pkg);
                if (a != null) ids.add(a.component.flattenToString());
            }
            savePins(ids);
        } else if (!saved.isEmpty()) {
            Collections.addAll(ids, saved.split("\\|"));
        }
        return ids;
    }

    /** The Phone entry of com.android.contacts is the dialer, not the contact list. */
    private App firstOfPackage(String pkg) {
        App first = null;
        for (App a : allApps) {
            if (!a.component.getPackageName().equals(pkg)) continue;
            String cls = a.component.getClassName();
            if (cls.contains("Dialer") || cls.contains("TwelveKey")) return a;
            if (first == null) first = a;
        }
        return first;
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
            Toast.makeText(this, "Maksimal " + MAX_PINS + " aplikasi di Home", Toast.LENGTH_SHORT).show();
            return;
        } else {
            ids.add(id);
            savePins(ids);
        }
        renderPins();
    }

    private void showAppMenu(App app) {
        boolean pinned = pinIds().contains(app.component.flattenToString());
        String[] items = {
            pinned ? "Hapus dari Home" : "Tambah ke Home",
            "Info aplikasi",
            "Uninstall",
        };
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(app.label)
            .setItems(items, (d, which) -> {
                String pkg = app.component.getPackageName();
                if (which == 0) {
                    togglePin(app);
                } else if (which == 1) {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", pkg, null)));
                } else {
                    startActivity(new Intent(Intent.ACTION_DELETE,
                        Uri.fromParts("package", pkg, null)));
                }
            })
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
            Toast.makeText(this, "Tidak bisa membuka " + app.label, Toast.LENGTH_SHORT).show();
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
                t = new TextView(MainActivity.this);
                style(t, 19, "sans-serif-light");
                t.setPadding(0, dp(10), 0, dp(10));
            }
            App app = shownApps.get(p);
            t.setText(app.label);
            setIcon(t, app, 32);
            return t;
        }
    }
}
