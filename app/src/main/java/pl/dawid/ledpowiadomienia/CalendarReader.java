package pl.dawid.ledpowiadomienia;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.CalendarContract;

import java.util.Calendar;

/** Najbliższe wydarzenie z kalendarza telefonu (Google Calendar i inne konta). */
public final class CalendarReader {

    public static final class Event {
        public String title;
        public long begin;
        public boolean allDay;
    }

    private CalendarReader() {}

    public static boolean hasPermission(Context ctx) {
        return ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    /** Najbliższe wydarzenie w ciągu najbliższych {@code hours} godzin (trwające też się liczą). */
    public static Event next(Context ctx, int hours) {
        if (!hasPermission(ctx)) return null;
        long now = System.currentTimeMillis();
        String[] proj = {CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY};
        Event best = null;
        Event bestAllDay = null;
        try (Cursor c = CalendarContract.Instances.query(ctx.getContentResolver(), proj,
                now - 6 * 3600_000L, now + hours * 3600_000L)) {
            if (c == null) return null;
            while (c.moveToNext()) {
                String title = c.getString(0);
                long begin = c.getLong(1);
                long end = c.getLong(2);
                boolean allDay = c.getInt(3) == 1;
                if (title == null || title.trim().isEmpty() || end < now) continue;
                Event e = new Event();
                e.title = title.trim();
                e.begin = begin;
                e.allDay = allDay;
                if (allDay) {
                    if (bestAllDay == null && isToday(begin)) bestAllDay = e;
                } else if (best == null || begin < best.begin) {
                    best = e;
                }
            }
        } catch (Exception e) {
            AppLog.i("Kalendarz: " + e.getMessage());
        }
        return best != null ? best : bestAllDay;
    }

    /** Wydarzenia całodniowe są zapisane w UTC – sprawdzamy datę w UTC. */
    private static boolean isToday(long utcMillis) {
        Calendar ev = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        ev.setTimeInMillis(utcMillis);
        Calendar now = Calendar.getInstance();
        return ev.get(Calendar.YEAR) == now.get(Calendar.YEAR)
                && ev.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR);
    }

    /** Etykieta czasu, np. "za 25 min", "14:30", "teraz", "dziś". */
    public static String timeLabel(Event e) {
        if (e.allDay) return "Dziś: ";
        long diffMin = (e.begin - System.currentTimeMillis()) / 60_000L;
        if (diffMin <= 0) return "Teraz: ";
        if (diffMin < 60) return "Za " + diffMin + " min: ";
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(e.begin);
        Calendar now = Calendar.getInstance();
        String hm = String.format(java.util.Locale.getDefault(), "%d:%02d",
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
        boolean tomorrow = c.get(Calendar.DAY_OF_YEAR) != now.get(Calendar.DAY_OF_YEAR);
        return (tomorrow ? "Jutro " : "") + hm + " ";
    }
}
