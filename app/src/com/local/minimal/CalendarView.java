package com.local.minimal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;

/**
 * A plain calendar: either one week as a row (phones, where Home has little room, and
 * the week view) or a whole month (tablets and the month view). Today is a white disc,
 * days with events carry a dot, days outside the month are faint. The week starts on
 * the locale's first day.
 */
final class CalendarView extends LinearLayout {
    interface OnDay {
        void pick(Calendar day);
    }

    private final boolean weekOnly;
    private final int cell;
    private Set<Integer> marked = Collections.emptySet();
    private OnDay onDay;
    private boolean title = true;

    CalendarView(Context c, boolean weekOnly, int cellDp) {
        super(c);
        this.weekOnly = weekOnly;
        this.cell = Ui.dp(c, cellDp);
        setOrientation(VERTICAL);
    }

    /** Days (see {@link #key}) that get a dot. Call before {@link #show}. */
    void setMarked(Set<Integer> days) {
        marked = days;
    }

    /** Makes each day tappable. Call before {@link #show}. */
    void setOnDay(OnDay listener) {
        onDay = listener;
    }

    /** Leaves out the "December 2026" line above the month: the caller shows its own. */
    void hideTitle() {
        title = false;
    }

    /** Draws the week, or the month, containing {@code anchor}. */
    void show(Calendar anchor) {
        removeAllViews();
        Calendar today = Calendar.getInstance();
        Calendar day = (Calendar) anchor.clone();
        int rows;
        if (weekOnly) {
            rows = 1;
        } else {
            day.set(Calendar.DAY_OF_MONTH, 1);
            if (title) {
                TextView t = Ui.label(getContext(),
                    new SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(day.getTime()));
                t.setTextColor(Ui.MUTED);
                t.setPadding(0, 0, 0, Ui.dp(getContext(), 8));
                addView(t);
            }
            rows = 6;
        }
        int month0 = day.get(Calendar.MONTH);
        // Back up to the first day of the week.
        int back = (day.get(Calendar.DAY_OF_WEEK) - day.getFirstDayOfWeek() + 7) % 7;
        day.add(Calendar.DAY_OF_MONTH, -back);

        addView(weekdayRow((Calendar) day.clone()));
        for (int r = 0; r < rows; r++) {
            if (!weekOnly && r == 5 && day.get(Calendar.MONTH) != month0) break;
            LinearLayout row = new LinearLayout(getContext());
            for (int i = 0; i < 7; i++) {
                boolean isToday = sameDay(day, today);
                boolean inMonth = weekOnly || day.get(Calendar.MONTH) == month0;
                TextView cellView = dayCell(day.get(Calendar.DAY_OF_MONTH), isToday, inMonth,
                    marked.contains(key(day)));
                if (onDay != null) {
                    Calendar picked = (Calendar) day.clone();
                    cellView.setOnClickListener(v -> onDay.pick(picked));
                }
                row.addView(cellView, Ui.weight(1f));
                day.add(Calendar.DAY_OF_MONTH, 1);
            }
            addView(row, Ui.matchWidth());
        }
    }

    private LinearLayout weekdayRow(Calendar day) {
        LinearLayout row = new LinearLayout(getContext());
        SimpleDateFormat f = new SimpleDateFormat("EEEEE", Locale.getDefault());
        for (int i = 0; i < 7; i++) {
            TextView t = Ui.text(getContext(), f.format(day.getTime()), 11, 500, Ui.FAINT);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, 0, 0, Ui.dp(getContext(), 4));
            row.addView(t, Ui.weight(1f));
            day.add(Calendar.DAY_OF_MONTH, 1);
        }
        return row;
    }

    private TextView dayCell(int n, boolean today, boolean inMonth, boolean hasEvents) {
        TextView t = new DayCell(getContext(), today, hasEvents);
        t.setText(String.valueOf(n));
        Ui.style(t, weekOnly ? 15 : 14, today ? 600 : 400,
            today ? 0xFF000000 : inMonth ? Ui.SOFT : Ui.FAINT);
        t.setGravity(Gravity.CENTER);
        t.setHeight(cell);
        return t;
    }

    /**
     * A day number; today's sits on a white disc as wide as the cell is tall. A day with
     * events has a small dot under the number.
     */
    private static final class DayCell extends TextView {
        private final Paint disc;
        private final Paint dot;

        DayCell(Context c, boolean today, boolean hasEvents) {
            super(c);
            disc = today ? new Paint(Paint.ANTI_ALIAS_FLAG) : null;
            if (disc != null) disc.setColor(Ui.WHITE);
            dot = hasEvents ? new Paint(Paint.ANTI_ALIAS_FLAG) : null;
            if (dot != null) dot.setColor(today ? 0xFF000000 : Ui.MUTED);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float r = Math.min(getWidth(), getHeight()) * 0.42f;
            if (disc != null) canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, r, disc);
            super.onDraw(canvas);
            if (dot != null) {
                canvas.drawCircle(getWidth() / 2f, getHeight() / 2f + r * 0.68f,
                    Ui.dp(getContext(), 2), dot);
            }
        }
    }

    /** Identifies a calendar day, for {@link #setMarked}. */
    static int key(Calendar day) {
        return day.get(Calendar.YEAR) * 400 + day.get(Calendar.DAY_OF_YEAR);
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
            && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }
}
