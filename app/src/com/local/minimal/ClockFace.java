package com.local.minimal;

import android.content.Context;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.List;

/**
 * Date, a large clock and the next events: the face of the lock screen and of the
 * always-on screen saver, in the same type as Home.
 */
final class ClockFace extends LinearLayout {
    private final LinearLayout agenda;

    ClockFace(Context c) {
        super(c);
        setOrientation(VERTICAL);
        boolean tablet = Ui.tablet(c);

        TextClock date = new TextClock(c);
        date.setFormat24Hour("EEEE, d MMMM");
        date.setFormat12Hour("EEEE, d MMMM");
        Ui.style(date, tablet ? 15 : 13, 500, Ui.MUTED);
        date.setAllCaps(true);
        date.setLetterSpacing(0.14f);
        addView(date);

        TextClock clock = new TextClock(c);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("h:mm");
        Ui.style(clock, tablet ? 120 : 88, 200, Ui.WHITE);
        clock.setLetterSpacing(-0.03f);
        clock.setIncludeFontPadding(false);
        LayoutParams cp = Ui.matchWidth();
        cp.topMargin = Ui.dp(c, 6);
        addView(clock, cp);

        agenda = new LinearLayout(c);
        agenda.setOrientation(VERTICAL);
        LayoutParams ap = Ui.matchWidth();
        ap.topMargin = Ui.dp(c, 28);
        addView(agenda, ap);
    }

    /** Reloads the next three events of the coming 24 hours. */
    void refresh() {
        agenda.removeAllViews();
        List<Events.Event> next = Events.upcoming(getContext(), 3);
        if (next.isEmpty()) return;
        agenda.addView(Ui.label(getContext(), "Up next"));
        java.text.DateFormat f = DateFormat.getTimeFormat(getContext());
        for (Events.Event e : next) {
            LinearLayout row = new LinearLayout(getContext());
            row.setPadding(0, Ui.dp(getContext(), 8), 0, 0);
            TextView when = Ui.text(getContext(), e.allDay ? "All day" : f.format(e.begin), 15, 400, Ui.MUTED);
            when.setMinWidth(Ui.dp(getContext(), 72));
            row.addView(when);
            TextView what = Ui.text(getContext(), e.title, 15, 400, Ui.SOFT);
            what.setSingleLine(true);
            what.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(what, Ui.weight(1f));
            agenda.addView(row, Ui.matchWidth());
        }
    }
}
