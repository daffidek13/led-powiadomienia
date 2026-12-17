package pl.dawid.ledpowiadomienia;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tryb tablicy: ekran sam przełącza się między zegarem, pogodą i najbliższym wydarzeniem.
 * Powiadomienia mają pierwszeństwo – tablica czeka, aż się wyświetlą.
 */
public final class Dashboard {

    private static final int CLOCK = 0, WEATHER = 1, CALENDAR = 2;
    private static final long WEATHER_MAX_AGE = 30 * 60_000L;

    private static Dashboard instance;

    public static synchronized Dashboard get(Context ctx) {
        if (instance == null) instance = new Dashboard(ctx.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Prefs prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private boolean running;
    private int last = -1;
    private volatile WeatherService.Weather weather;
    private volatile long weatherTriedAt;

    private Dashboard(Context ctx) {
        this.ctx = ctx;
        this.prefs = new Prefs(ctx);
    }

    public synchronized void start() {
        if (running || !prefs.dashboard()) return;
        running = true;
        AppLog.i("Tablica włączona.");
        main.post(tick);
    }

    public synchronized void stop() {
        running = false;
        main.removeCallbacks(tick);
    }

    /** Po zmianie miasta – pobierz pogodę od nowa. */
    public void invalidateWeather() {
        weather = null;
        weatherTriedAt = 0;
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            if (!prefs.dashboard() || !prefs.enabled()) {
                stop();
                return;
            }
            LedClient led = LedClient.get(ctx);
            if (led.isBusy() || VisualizerService.running || led.mediaHold()) {
                main.postDelayed(this, 3000);
                return;
            }
            bg.execute(Dashboard.this::showNext);
            main.postDelayed(this, prefs.cycleSeconds() * 1000L);
        }
    };

    private void showNext() {
        try {
            refreshWeatherIfNeeded();
            CalendarReader.Event ev = prefs.showCalendar() ? CalendarReader.next(ctx, 24) : null;

            List<Integer> screens = new ArrayList<>();
            screens.add(CLOCK);
            if (prefs.showWeather() && weather != null) screens.add(WEATHER);
            if (ev != null) screens.add(CALENDAR);

            int idx = screens.indexOf(last);
            int next = screens.get((idx + 1) % screens.size());
            last = next;

            LedClient led = LedClient.get(ctx);
            switch (next) {
                case WEATHER:
                    WeatherService.Weather w = weather;
                    led.showImage(WeatherScreen.render(w.temp, w.max, w.min, w.code, w.day, w.rainPct));
                    break;
                case CALENDAR:
                    led.showScrollText(CalendarReader.timeLabel(ev), 0xB388FF, ev.title);
                    break;
                default:
                    led.showClock();
            }
        } catch (Exception e) {
            AppLog.i("Tablica: " + e);
        }
    }

    private void refreshWeatherIfNeeded() {
        if (!prefs.showWeather()) return;
        long now = System.currentTimeMillis();
        WeatherService.Weather w = weather;
        if (w != null && now - w.fetchedAt < WEATHER_MAX_AGE) return;
        if (now - weatherTriedAt < 5 * 60_000L) return; // nie męczymy sieci po błędzie
        weatherTriedAt = now;
        try {
            weather = WeatherService.fetch(prefs.lat(), prefs.lon());
            AppLog.i("Pogoda " + prefs.city() + ": " + Math.round(weather.temp) + "°, "
                    + WeatherService.describe(weather.code));
        } catch (Exception e) {
            AppLog.i("Nie udało się pobrać pogody: " + e.getMessage());
        }
    }
}
