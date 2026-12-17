package pl.dawid.ledpowiadomienia;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/** Ustawienia aplikacji. */
public final class Prefs {
    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences("led", Context.MODE_PRIVATE);
    }

    public String mac() { return sp.getString("mac", ""); }
    public String deviceName() { return sp.getString("name", ""); }
    public void setDevice(String mac, String name) {
        sp.edit().putString("mac", mac).putString("name", name).apply();
    }

    public boolean enabled() { return sp.getBoolean("enabled", true); }
    public void setEnabled(boolean v) { sp.edit().putBoolean("enabled", v).apply(); }

    public boolean showContent() { return sp.getBoolean("content", true); }
    public void setShowContent(boolean v) { sp.edit().putBoolean("content", v).apply(); }

    public boolean clockAfter() { return sp.getBoolean("clock", true); }
    public void setClockAfter(boolean v) { sp.edit().putBoolean("clock", v).apply(); }

    public int brightness() { return sp.getInt("brightness", 50); }
    public void setBrightness(int v) { sp.edit().putInt("brightness", v).apply(); }

    /** Ile sekund pokazywać powiadomienie. */
    public int duration() { return sp.getInt("duration", 12); }
    public void setDuration(int v) { sp.edit().putInt("duration", v).apply(); }

    public int speed() { return sp.getInt("speed", 60); }
    public void setSpeed(int v) { sp.edit().putInt("speed", v).apply(); }

    public int textSize() { return sp.getInt("textSize", 24); }
    public void setTextSize(int v) { sp.edit().putInt("textSize", v).apply(); }

    // ---- tablica (zegar / pogoda / kalendarz)

    public boolean dashboard() { return sp.getBoolean("dashboard", true); }
    public void setDashboard(boolean v) { sp.edit().putBoolean("dashboard", v).apply(); }

    public boolean showWeather() { return sp.getBoolean("weather", true); }
    public void setShowWeather(boolean v) { sp.edit().putBoolean("weather", v).apply(); }

    public boolean showCalendar() { return sp.getBoolean("calendar", true); }
    public void setShowCalendar(boolean v) { sp.edit().putBoolean("calendar", v).apply(); }

    /** Co ile sekund zmienia się ekran tablicy. */
    public int cycleSeconds() { return sp.getInt("cycle", 15); }
    public void setCycleSeconds(int v) { sp.edit().putInt("cycle", v).apply(); }

    public String city() { return sp.getString("city", "Częstochowa"); }
    public double lat() { return Double.longBitsToDouble(sp.getLong("lat", Double.doubleToLongBits(50.8118))); }
    public double lon() { return Double.longBitsToDouble(sp.getLong("lon", Double.doubleToLongBits(19.1203))); }
    public void setPlace(String city, double lat, double lon) {
        sp.edit().putString("city", city)
                .putLong("lat", Double.doubleToLongBits(lat))
                .putLong("lon", Double.doubleToLongBits(lon)).apply();
    }

    // ---- multimedia

    /** Styl wizualizera 0..4 (wbudowane w ekran). */
    public int vizStyle() { return sp.getInt("vizStyle", 0); }
    public void setVizStyle(int v) { sp.edit().putInt("vizStyle", v).apply(); }

    /** true = mikrofon, false = muzyka grana w telefonie. */
    public boolean vizMic() { return sp.getBoolean("vizMic", false); }
    public void setVizMic(boolean v) { sp.edit().putBoolean("vizMic", v).apply(); }

    /** Tryby wizualizera. */
    public static final int VIZ_FULL = 0, VIZ_EDGE = 1, VIZ_HYBRID = 2;

    /** 0 = pełny ekran (wbudowany), 1 = ramka rysowana w telefonie, 2 = styl 4 + wstawki z informacjami. */
    public int vizMode() { return sp.getInt("vizMode", VIZ_HYBRID); }
    public void setVizMode(int v) { sp.edit().putInt("vizMode", v).apply(); }

    /** Co ile sekund wstawka z informacjami (tryb 2). */
    public int infoEvery() { return sp.getInt("infoEvery2", 30); }
    public void setInfoEvery(int v) { sp.edit().putInt("infoEvery2", v).apply(); }

    /** Ile sekund trwa wstawka. */
    public int infoDuration() { return sp.getInt("infoDur2", 4); }
    public void setInfoDuration(int v) { sp.edit().putInt("infoDur2", v).apply(); }

    public boolean showHotShot() { return sp.getBoolean("hotshot", true); }
    public void setShowHotShot(boolean v) { sp.edit().putBoolean("hotshot", v).apply(); }

    public int videoStart() { return sp.getInt("videoStart", 0); }
    public void setVideoStart(int v) { sp.edit().putInt("videoStart", v).apply(); }

    public int videoLength() { return sp.getInt("videoLength", 5); }
    public void setVideoLength(int v) { sp.edit().putInt("videoLength", v).apply(); }

    /** Własny zegar (ładniejszy, z pogodą) zamiast wbudowanego w ekran. */
    public boolean ownClock() { return sp.getBoolean("ownClock", true); }
    public void setOwnClock(boolean v) { sp.edit().putBoolean("ownClock", v).apply(); }

    public int screenW() { return sp.getInt("sw", 32); }
    public int screenH() { return sp.getInt("sh", 32); }
    public void setScreenSize(int w, int h) { sp.edit().putInt("sw", w).putInt("sh", h).apply(); }

    /** Powiadomienia na ekranie (osobno od tablicy). */
    public boolean notifications() { return sp.getBoolean("notif", true); }
    public void setNotifications(boolean v) { sp.edit().putBoolean("notif", v).apply(); }

    /** Pusty zbiór = wszystkie aplikacje. */
    public Set<String> allowedApps() {
        return new HashSet<>(sp.getStringSet("apps", new HashSet<>()));
    }
    public void setAllowedApps(Set<String> apps) {
        sp.edit().putStringSet("apps", new HashSet<>(apps)).apply();
    }
}
