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

    /** Pusty zbiór = wszystkie aplikacje. */
    public Set<String> allowedApps() {
        return new HashSet<>(sp.getStringSet("apps", new HashSet<>()));
    }
    public void setAllowedApps(Set<String> apps) {
        sp.edit().putStringSet("apps", new HashSet<>(apps)).apply();
    }
}
