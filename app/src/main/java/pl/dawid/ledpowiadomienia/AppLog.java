package pl.dawid.ledpowiadomienia;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** Prosty dziennik zdarzeń widoczny na ekranie aplikacji. */
public final class AppLog {
    public interface Listener { void onLog(String all); }

    private static final ArrayDeque<String> lines = new ArrayDeque<>();
    private static Listener listener;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private AppLog() {}

    public static synchronized void i(String msg) {
        Log.i("LedPowiadomienia", msg);
        String t = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        lines.addFirst(t + "  " + msg);
        while (lines.size() > 40) lines.removeLast();
        final Listener l = listener;
        if (l != null) {
            final String all = text();
            main.post(() -> l.onLog(all));
        }
    }

    public static synchronized String text() {
        return String.join("\n", lines);
    }

    public static synchronized void setListener(Listener l) {
        listener = l;
    }
}
