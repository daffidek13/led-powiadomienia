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

    private static final int CLOCK = 0, WEATHER = 1, CALENDAR = 2, HOT_TEXT = 3, HOT_IMG = 4;
    private static final long WEATHER_MAX_AGE = 30 * 60_000L;

    private static Dashboard instance;
    private static volatile long pausedUntil;

    /** Po kliknięciu użytkownika tablica czeka minutę, żeby nie nadpisać jego wyboru. */
    public static void pauseAfterUserAction() {
        pausedUntil = System.currentTimeMillis() + 60_000L;
    }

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
    private volatile HotShot hotShot;
    private long hotTriedAt;
    private boolean hotLoading;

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
            if (led.isBusy() || VisualizerService.running || led.mediaHold()
                    || System.currentTimeMillis() < pausedUntil) {
                main.postDelayed(this, 3000);
                return;
            }
            maybeFetchHotShot();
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
            HotShot hs = prefs.showHotShot() ? hotShot : null;
            if (hs != null && hs.thumb != null) screens.add(HOT_IMG);
            if (hs != null) screens.add(HOT_TEXT);

            int idx = screens.indexOf(last);
            int next = screens.get((idx + 1) % screens.size());
            last = next;

            LedClient led = LedClient.get(ctx);
            switch (next) {
                case WEATHER:
                    WeatherService.Weather w = weather;
                    led.previewNext = "Pogoda";
                    led.showImage(WeatherScreen.render(w.temp, w.max, w.min, w.code, w.day, w.rainPct));
                    break;
                case HOT_IMG:
                    led.previewNext = "Gorący Strzał";
                    led.showImage(hs.thumb);
                    break;
                case HOT_TEXT:
                    led.showScrollText("Gorący strzał: ", 0xFF3D00, hs.displayText());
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

    /** Aktualna temperatura (dla wizualizera na ramce) albo null. */
    public Double currentTemp() {
        WeatherService.Weather w = weather;
        if (w == null || System.currentTimeMillis() - w.fetchedAt > 2 * WEATHER_MAX_AGE) {
            bg.execute(this::refreshWeatherIfNeeded);
            return w == null ? null : w.temp;
        }
        return w.temp;
    }

    /** Gorący Strzał: pobieramy tylko po zmianie o 10:00 i 22:00 (wątek główny – WebView). */
    private void maybeFetchHotShot() {
        if (!prefs.showHotShot() || hotLoading) return;
        long now = System.currentTimeMillis();
        if (!HotShot.stale(hotShot, now)) return;
        if (now - hotTriedAt < 10 * 60_000L) return; // po błędzie próbujemy co 10 min
        fetchHotShotNow();
    }

    /** Wymusza pobranie (przycisk w aplikacji). Wywoływać w wątku głównym. */
    public void fetchHotShotNow() {
        if (hotLoading) return;
        hotLoading = true;
        hotTriedAt = System.currentTimeMillis();
        AppLog.i("Sprawdzam Gorący Strzał na x-kom.pl…");
        HotShot.fetch(ctx, h -> {
            hotLoading = false;
            if (h == null) return;
            // promocja z poprzedniej tury może jeszcze wisieć tuż po 10:00/22:00
            HotShot old = hotShot;
            if (old != null && old.name.equals(h.name) && h.fetchedAt - HotShot.lastChange(h.fetchedAt) < 15 * 60_000L) {
                hotTriedAt = System.currentTimeMillis() - 5 * 60_000L; // spróbuj ponownie za ~5 min
            }
            hotShot = h;
        });
    }

    /** Ostatnia pobrana pogoda (bez odświeżania). */
    public WeatherService.Weather weatherCached() {
        return weather;
    }

    public WeatherService.Weather weather() {
        currentTemp(); // przy okazji odświeży, jeśli trzeba
        return weather;
    }

    public HotShot hotShot() {
        return hotShot;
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
