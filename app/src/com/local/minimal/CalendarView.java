package com.local.minimal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/**
 * A plain calendar: either this week as one row (phones, where Home has little room) or
 * a whole month (tablets and the calendar sheet). Today is a white disc; days outside
 * the month are faint. The week starts on the locale's first day.
 */
final class CalendarView extends LinearLayout {
    private final boolean weekOnly;
    private final int cell;

    CalendarView(Context c, boolean weekOnly, int cellDp) {
        super(c);
        this.weekOnly = weekOnly;
        this.cell = Ui.dp(c, cellDp);
        setOrientation(VERTICAL);
    }

    /** Draws the week containing today, or the month containing {@code month}. */
    void show(Calendar month) {
        removeAllViews();
        Calendar today = Calendar.getInstance();
        Calendar day = (Calendar) month.clone();
        int rows;
        if (weekOnly) {
            day = (Calendar) today.clone();
            rows = 1;
        } else {
            day.set(Calendar.DAY_OF_MONTH, 1);
            TextView title = Ui.label(getContext(),
                new SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(day.getTime()));
            title.setTextColor(Ui.MUTED);
            title.setPadding(0, 0, 0, Ui.dp(getContext(), 8));
            addView(title);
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
                row.addView(dayCell(day.get(Calendar.DAY_OF_MONTH), isToday, inMonth), Ui.weight(1f));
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

    private TextView dayCell(int n, boolean today, boolean inMonth) {
        TextView t = new DayCell(getContext(), today);
        t.setText(String.valueOf(n));
        Ui.style(t, weekOnly ? 15 : 14, today ? 600 : 400,
            today ? 0xFF000000 : inMonth ? Ui.SOFT : Ui.FAINT);
        t.setGravity(Gravity.CENTER);
        t.setHeight(cell);
        return t;
    }

    /** A day number; today's sits on a white disc as wide as the cell is tall. */
    private static final class DayCell extends TextView {
        private final Paint disc;

        DayCell(Context c, boolean today) {
            super(c);
            disc = today ? new Paint(Paint.ANTI_ALIAS_FLAG) : null;
            if (disc != null) disc.setColor(Ui.WHITE);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (disc != null) {
                float r = Math.min(getWidth(), getHeight()) * 0.42f;
                canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, r, disc);
            }
            super.onDraw(canvas);
        }
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
            && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }
}
