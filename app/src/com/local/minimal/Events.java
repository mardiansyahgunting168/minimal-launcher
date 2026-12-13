package com.local.minimal;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Instances;
import android.text.format.DateFormat;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

/**
 * Events from the calendars on the device (Google, Exchange, local...), read through the
 * system calendar provider. Needs READ_CALENDAR; without it every query is empty.
 */
final class Events {
    static final class Event {
        final long id;
        final String title;
        /** Local time. All-day events run from local midnight to local midnight. */
        final long begin, end;
        final boolean allDay;

        Event(long id, String title, long begin, long end, boolean allDay) {
            this.id = id;
            this.title = title;
            this.begin = begin;
            this.end = end;
            this.allDay = allDay;
        }
    }

    private Events() {}

    static boolean hasAccess(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    /** Every visible event that overlaps [from, to), earliest first; all-day ones first on a day. */
    static List<Event> load(Context c, long from, long to) {
        List<Event> out = new ArrayList<>();
        if (!hasAccess(c)) return out;
        // All-day instances are stored in UTC: widen the query by a day on each side,
        // convert them to local time, then filter.
        long day = 24L * 60 * 60 * 1000;
        Uri.Builder b = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, from - day);
        ContentUris.appendId(b, to + day);
        String[] cols = {Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY};
        try (Cursor q = c.getContentResolver().query(b.build(), cols,
                Instances.VISIBLE + "=1 AND " + Instances.SELF_ATTENDEE_STATUS + "!="
                    + CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED,
                null, Instances.BEGIN + " ASC")) {
            if (q == null) return out;
            TimeZone tz = TimeZone.getDefault();
            while (q.moveToNext()) {
                boolean allDay = q.getInt(4) != 0;
                long begin = q.getLong(2), end = q.getLong(3);
                if (allDay) {
                    begin -= tz.getOffset(begin);
                    end -= tz.getOffset(end);
                }
                if (end <= from || begin >= to) continue;
                String title = q.getString(1);
                if (title == null || title.trim().isEmpty()) title = "(No title)";
                out.add(new Event(q.getLong(0), title, begin, end, allDay));
            }
        } catch (RuntimeException e) {
            return out; // A broken calendar provider should not take Home down.
        }
        Collections.sort(out, (x, y) -> x.begin != y.begin ? Long.compare(x.begin, y.begin)
            : Boolean.compare(!x.allDay, !y.allDay));
        return out;
    }

    /** The next few events that have not ended, within the next day. */
    static List<Event> upcoming(Context c, int max) {
        long now = System.currentTimeMillis();
        List<Event> all = load(c, now, now + 24L * 60 * 60 * 1000);
        return all.size() > max ? all.subList(0, max) : all;
    }

    /** "All day" or "09:00 – 10:30" in the device's 12/24-hour format. */
    static String time(Context c, Event e) {
        if (e.allDay) return "All day";
        java.text.DateFormat f = DateFormat.getTimeFormat(c);
        return f.format(e.begin) + " – " + f.format(e.end);
    }

    static void open(Activity a, Event e) {
        Intent i = new Intent(Intent.ACTION_VIEW,
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id));
        i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin);
        i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end);
        try {
            a.startActivity(i);
        } catch (android.content.ActivityNotFoundException ex) {
            Toast.makeText(a, "No calendar app installed", Toast.LENGTH_SHORT).show();
        }
    }
}
