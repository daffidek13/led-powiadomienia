package pl.dawid.ledpowiadomienia;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Ekran aplikacji: podgląd wyświetlacza na górze, pięć zakładek na dole. */
@SuppressLint({"MissingPermission", "SetTextI18n"})
public class MainActivity extends Activity {

    // kolory
    private static final int BG = 0xFF0F1115, CARD = 0xFF1A1D24, CARD2 = 0xFF242833, TEXT = 0xFFE8EAED,
            MUTED = 0xFF9AA0A6, ACCENT = 0xFFFF6A2B, OK = 0xFF34C759, WARN = 0xFFFFB020, BAD = 0xFFFF5A5A;

    private static final int TAB_HOME = 0, TAB_NOTIF = 1, TAB_BOARD = 2, TAB_MUSIC = 3, TAB_MEDIA = 4;
    private static final String[][] TABS = {
            {"📺", "Ekran"}, {"🔔", "Powiad."}, {"🗓️", "Tablica"}, {"🎵", "Muzyka"}, {"🖼️", "Media"}};
    private static final int REQ_PHOTO = 10, REQ_VIDEO = 11;

    private Prefs prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private int tab = TAB_HOME;

    private LedPreviewView preview;
    private TextView previewLabel, chip;
    private FrameLayout content;
    private LinearLayout nav;
    private TextView logView;

    // ================================================================== cykl życia

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        Window w = getWindow();
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(CARD);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        root.addView(buildHeader());

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));

        nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(CARD);
        nav.setPadding(0, dp(6), 0, dp(6));
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(11);
            t.setOnClickListener(v -> showTab(idx));
            nav.addView(t, new LinearLayout.LayoutParams(0, dp(52), 1));
        }
        root.addView(nav);
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        LedClient.get(this).setStateListener(() -> main.post(this::updateHeader));
        LedClient.get(this).setAppVisible(true);
        AppLog.setListener(all -> {
            if (logView != null) logView.setText(all);
        });
        restartDashboard();
        showTab(tab);
        updateHeader();
    }

    @Override
    protected void onPause() {
        super.onPause();
        LedClient.get(this).setStateListener(null);
        LedClient.get(this).setAppVisible(false);
        AppLog.setListener(null);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        restartDashboard();
        showTab(tab);
    }

    // ================================================================== nagłówek z podglądem

    private View buildHeader() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(dp(16), dp(14), dp(16), dp(10));

        preview = new LedPreviewView(this);
        FrameLayout pf = new FrameLayout(this);
        pf.setBackground(round(0xFF000000, 14));
        pf.setPadding(dp(6), dp(6), dp(6), dp(6));
        pf.addView(preview, new FrameLayout.LayoutParams(dp(112), dp(112)));
        h.addView(pf);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(dp(14), 0, 0, 0);
        TextView title = text("LED Powiadomienia", 20, TEXT, true);
        right.addView(title);
        chip = text("", 12, TEXT, true);
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
        cl.topMargin = dp(6);
        right.addView(chip, cl);
        TextView now = text("Na ekranie teraz:", 12, MUTED, false);
        now.setPadding(0, dp(10), 0, 0);
        right.addView(now);
        previewLabel = text("—", 14, TEXT, false);
        previewLabel.setMaxLines(2);
        right.addView(previewLabel);
        h.addView(right, new LinearLayout.LayoutParams(0, -2, 1));
        return h;
    }

    private void updateHeader() {
        LedClient led = LedClient.get(this);
        String status;
        int color;
        if (prefs.mac().isEmpty()) {
            status = "Nie wybrano ekranu";
            color = WARN;
        } else if (!prefs.enabled()) {
            status = "Wyłączone";
            color = MUTED;
        } else if (led.isConnected()) {
            status = "● Połączono";
            color = OK;
        } else {
            status = "○ Rozłączono";
            color = MUTED;
        }
        chip.setText(status);
        chip.setTextColor(color == MUTED ? TEXT : 0xFF000000);
        chip.setBackground(round(color == MUTED ? CARD2 : color, 20));
        preview.setPixels(led.preview());
        previewLabel.setText(led.previewLabel());
    }

    // ================================================================== zakładki

    private void showTab(int idx) {
        tab = idx;
        for (int i = 0; i < nav.getChildCount(); i++) {
            TextView t = (TextView) nav.getChildAt(i);
            boolean sel = i == idx;
            t.setText(TABS[i][0] + "\n" + TABS[i][1]);
            t.setTextColor(sel ? ACCENT : MUTED);
            t.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        ScrollView sv = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(12), dp(4), dp(12), dp(24));
        sv.addView(page);
        logView = null;
        switch (idx) {
            case TAB_NOTIF: buildNotif(page); break;
            case TAB_BOARD: buildBoard(page); break;
            case TAB_MUSIC: buildMusic(page); break;
            case TAB_MEDIA: buildMedia(page); break;
            default: buildHome(page);
        }
        content.removeAllViews();
        content.addView(sv);
    }

    // ------------------------------------------------------------------ Ekran

    private void buildHome(LinearLayout page) {
        boolean bt = hasBtPermissions(), nl = notificationAccess(), dev = !prefs.mac().isEmpty();
        if (!bt || !nl || !dev) {
            LinearLayout c = card(page, "Pierwsze kroki", "Zrób te 3 rzeczy, a ekran zacznie działać.");
            step(c, bt, "1. Uprawnienie Bluetooth", "Nadaj", v -> requestBtPermissions());
            step(c, nl, "2. Dostęp do powiadomień", "Otwórz",
                    v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
            step(c, dev, "3. Wybór wyświetlacza", "Szukaj", v -> scan());
            hint(c, "Przed szukaniem zamknij aplikację iPixel Color – ekran przyjmuje tylko jedno połączenie.");
        }

        LinearLayout d = card(page, "Wyświetlacz", null);
        LedClient led = LedClient.get(this);
        info(d, dev ? prefs.deviceName() + "  ·  " + led.screenW() + "×" + led.screenH() + " px" : "Nie wybrano");
        if (dev) info(d, prefs.mac());
        switchRow(d, "Aplikacja steruje ekranem", "Główny włącznik – wyłącz, żeby użyć aplikacji iPixel Color.",
                prefs.enabled(), v -> {
                    prefs.setEnabled(v);
                    if (!v) LedClient.get(this).disconnectNow();
                    restartDashboard();
                    updateHeader();
                });
        slider(d, "Jasność", "%", 5, 100, prefs.brightness(), v -> {
            prefs.setBrightness(v);
            LedClient.get(this).applyBrightness();
        });
        buttons(d, new String[]{dev ? "Zmień ekran" : "Szukaj ekranu", "Rozłącz"},
                new View.OnClickListener[]{v -> scan(), v -> LedClient.get(this).disconnectNow()});

        LinearLayout q = card(page, "Pokaż teraz", null);
        buttons(q, new String[]{"🕒 Zegar", "⛅ Pogoda", "✉️ Test"}, new View.OnClickListener[]{
                v -> LedClient.get(this).showClock(true),
                v -> showWeatherNow(),
                v -> LedClient.get(this).showMessage("Test: ", 0xFFC107, "Zażółć gęślą jaźń – działa!")});

        LinearLayout l = card(page, "Dziennik", "Co aplikacja robiła ostatnio – przydaje się przy problemach.");
        logView = text(AppLog.text(), 11, MUTED, false);
        logView.setTypeface(Typeface.MONOSPACE);
        l.addView(logView);
    }

    private void step(LinearLayout c, boolean done, String label, String action, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(6));
        TextView t = text((done ? "✅  " : "⚠️  ") + label, 15, done ? MUTED : TEXT, false);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (!done) {
            Button b = button(action, true, l);
            row.addView(b, new LinearLayout.LayoutParams(-2, dp(40)));
        }
        c.addView(row);
    }

    // ------------------------------------------------------------------ Powiadomienia

    private void buildNotif(LinearLayout page) {
        LinearLayout c = card(page, "Powiadomienia z telefonu", "Przewijają się na ekranie, potem wraca to, co było.");
        switchRow(c, "Pokazuj powiadomienia", null, prefs.notifications(), prefs::setNotifications);
        switchRow(c, "Pokazuj treść", "Wyłączone = widać tylko aplikację i nadawcę.",
                prefs.showContent(), prefs::setShowContent);
        Set<String> apps = prefs.allowedApps();
        LinearLayout row = valueRow(c, "Z których aplikacji",
                apps.isEmpty() ? "Wszystkie" : "Wybrane: " + apps.size());
        row.setOnClickListener(v -> chooseApps());

        LinearLayout s = card(page, "Wygląd", null);
        slider(s, "Czas wyświetlania", " s", 3, 60, prefs.duration(), prefs::setDuration);
        slider(s, "Prędkość przewijania", "", 10, 100, prefs.speed(), prefs::setSpeed);
        slider(s, "Wielkość liter", " px", 14, 30, prefs.textSize(), prefs::setTextSize);
        buttons(s, new String[]{"Wyślij próbne powiadomienie"}, new View.OnClickListener[]{
                v -> LedClient.get(this).showMessage("WhatsApp: ", 0x25D366, "Ania – Będę za 10 minut 🙂")});
    }

    // ------------------------------------------------------------------ Tablica

    private void buildBoard(LinearLayout page) {
        LinearLayout c = card(page, "Tablica", "Gdy nic się nie dzieje, ekran sam zmienia widoki: zegar, pogoda, "
                + "najbliższe wydarzenie i Gorący Strzał.");
        switchRow(c, "Włącz tablicę", null, prefs.dashboard(), v -> {
            prefs.setDashboard(v);
            restartDashboard();
        });
        slider(c, "Zmiana widoku co", " s", 8, 60, prefs.cycleSeconds(), prefs::setCycleSeconds);
        switchRow(c, "Własny zegar z pogodą", "Odświeżany co minutę z telefonu. Wyłączone = wbudowany zegar "
                + "ekranu, który chodzi także bez telefonu.", prefs.ownClock(), v -> {
                    prefs.setOwnClock(v);
                    LedClient.get(this).showClock(true);
                });

        Dashboard d = Dashboard.get(this);
        LinearLayout w = card(page, "⛅ Pogoda", null);
        switchRow(w, "Pokazuj pogodę", null, prefs.showWeather(), prefs::setShowWeather);
        WeatherService.Weather we = d.weatherCached();
        info(w, we == null ? "Brak danych – " + prefs.city()
                : prefs.city() + ": " + Math.round(we.temp) + "°, " + WeatherService.describe(we.code)
                + "  (" + hm(we.fetchedAt) + ")");
        LinearLayout cityRow = new LinearLayout(this);
        cityRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText city = new EditText(this);
        city.setSingleLine(true);
        city.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        city.setText(prefs.city());
        city.setTextColor(TEXT);
        city.setHintTextColor(MUTED);
        city.setHint("Miasto");
        city.setBackgroundTintList(ColorStateList.valueOf(MUTED));
        cityRow.addView(city, new LinearLayout.LayoutParams(0, -2, 1));
        cityRow.addView(button("Ustaw", false, v -> setCity(city.getText().toString())),
                new LinearLayout.LayoutParams(-2, dp(42)));
        w.addView(cityRow);

        LinearLayout k = card(page, "🗓️ Kalendarz", null);
        boolean cal = CalendarReader.hasPermission(this);
        switchRow(k, "Pokazuj najbliższe wydarzenie", null, prefs.showCalendar(), prefs::setShowCalendar);
        if (!cal) {
            step(k, false, "Brak dostępu do kalendarza", "Nadaj",
                    v -> requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 2));
        } else {
            CalendarReader.Event ev = CalendarReader.next(this, 24);
            info(k, ev == null ? "Brak wydarzeń w ciągu 24 h" : CalendarReader.timeLabel(ev) + ev.title);
        }

        LinearLayout x = card(page, "🔥 Gorący Strzał x-kom", "Sprawdzany po 10:00 i 22:00.");
        switchRow(x, "Pokazuj Gorący Strzał", null, prefs.showHotShot(), prefs::setShowHotShot);
        HotShot hs = d.hotShot();
        info(x, hs == null ? "Jeszcze nie pobrano" : hs.displayText());
        buttons(x, new String[]{"Sprawdź teraz", hs != null && hs.thumb != null ? "Pokaż na ekranie" : null},
                new View.OnClickListener[]{
                        v -> {
                            d.fetchHotShotNow();
                            toast("Sprawdzam x-kom.pl… wynik pojawi się w dzienniku (zakładka Ekran).");
                        },
                        v -> {
                            HotShot h = d.hotShot();
                            if (h == null) return;
                            LedClient led = LedClient.get(this);
                            if (h.thumb != null) {
                                led.previewNext = "Gorący Strzał";
                                led.showImage(h.thumb, true);
                            }
                            led.showScrollText("Gorący strzał: ", 0xFF3D00, h.displayText());
                        }});
    }

    // ------------------------------------------------------------------ Muzyka

    private static final String[][] VIZ = {
            {"Pełny ekran", "Wbudowane style ekranu – najpłynniejsze, bez informacji."},
            {"Muzyka + informacje", "Godzina i pogoda na górze, słupki na dole. Rysowane w telefonie, "
                    + "więc animacja jest wolniejsza."},
            {"Rytm z przerwami na informacje", "Płynny styl 4 (góra/dół), a co jakiś czas na kilka sekund "
                    + "godzina z pogodą."}};

    private void buildMusic(LinearLayout page) {
        LinearLayout c = card(page, "Wizualizer muzyki", "Słupki w rytm muzyki z telefonu (Spotify, YouTube…) "
                + "albo z mikrofonu.");
        boolean on = VisualizerService.running;
        Button big = button(on ? "⏹  Zatrzymaj wizualizer" : "▶  Włącz wizualizer", !on, v -> {
            toggleVisualizer();
            main.postDelayed(() -> showTab(TAB_MUSIC), 600);
        });
        c.addView(big, new LinearLayout.LayoutParams(-1, dp(56)));
        switchRow(c, "Słuchaj mikrofonu", "Gdy muzyka gra z innego urządzenia, np. komputera.", prefs.vizMic(), v -> {
            prefs.setVizMic(v);
            restartVisualizerIfRunning();
        });

        LinearLayout m = card(page, "Wygląd", null);
        for (int i = 0; i < VIZ.length; i++) {
            final int mode = i;
            boolean sel = prefs.vizMode() == i;
            LinearLayout opt = new LinearLayout(this);
            opt.setOrientation(LinearLayout.VERTICAL);
            opt.setPadding(dp(12), dp(10), dp(12), dp(10));
            GradientDrawable g = round(sel ? 0x33FF6A2B : CARD2, 12);
            if (sel) g.setStroke(dp(2), ACCENT);
            opt.setBackground(g);
            opt.addView(text((sel ? "◉  " : "○  ") + VIZ[i][0], 15, TEXT, true));
            TextView dsc = text(VIZ[i][1], 12, MUTED, false);
            dsc.setPadding(dp(26), dp(2), 0, 0);
            opt.addView(dsc);
            opt.setOnClickListener(v -> {
                prefs.setVizMode(mode);
                showTab(TAB_MUSIC);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(8);
            m.addView(opt, lp);
        }
        if (prefs.vizMode() == Prefs.VIZ_FULL) {
            slider(m, "Styl ekranu", "", 1, 5, prefs.vizStyle() + 1, v -> prefs.setVizStyle(v - 1));
        } else if (prefs.vizMode() == Prefs.VIZ_HYBRID) {
            slider(m, "Informacje co", " s", 10, 120, prefs.infoEvery(), prefs::setInfoEvery);
            slider(m, "Na ile", " s", 2, 10, prefs.infoDuration(), prefs::setInfoDuration);
        }
    }

    // ------------------------------------------------------------------ Media

    private void buildMedia(LinearLayout page) {
        LedClient led = LedClient.get(this);
        if (led.mediaHold()) {
            LinearLayout h = card(page, "📌 Na ekranie jest przypięte zdjęcie lub animacja", "Tablica i wizualizer "
                    + "czekają. Powiadomienia nadal wskakują na chwilę.");
            Button b = button("Wróć do tablicy", true, v -> {
                backToDashboard();
                showTab(TAB_MEDIA);
            });
            h.addView(b, new LinearLayout.LayoutParams(-1, dp(48)));
        }
        LinearLayout p = card(page, "🖼️ Zdjęcie", "Wybierz zdjęcie – aplikacja wytnie środek i zmniejszy "
                + "do rozmiaru ekranu. Najlepiej wychodzą wyraźne, kolorowe motywy z bliska.");
        p.addView(button("Wybierz zdjęcie z galerii", true, v -> pick("image/*", REQ_PHOTO)),
                new LinearLayout.LayoutParams(-1, dp(48)));

        LinearLayout v = card(page, "🎬 Fragment filmu", "Kilka sekund filmu zamienione w animację, "
                + "którą ekran odtwarza w pętli.");
        slider(v, "Od sekundy", " s", 0, 300, prefs.videoStart(), prefs::setVideoStart);
        slider(v, "Długość", " s", 2, 10, prefs.videoLength(), prefs::setVideoLength);
        v.addView(button("Wybierz film", true, x -> pick("video/*", REQ_VIDEO)),
                new LinearLayout.LayoutParams(-1, dp(48)));

        LinearLayout m = card(page, "💾 Pamięć ekranu", "Ekran ma 10 miejsc na zapisane rzeczy – pokazuje je "
                + "od razu, bez wysyłania. Dotknij miejsca, żeby je pokazać, wgrać coś nowego albo usunąć.");
        SlotStore store = new SlotStore(this);
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int k = 0; k < 5; k++) {
                final int n = r * 5 + k + 1;
                SlotStore.Slot sl = store.get(n);
                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER_HORIZONTAL);
                tile.setPadding(dp(4), dp(6), dp(4), dp(6));
                tile.setBackground(round(CARD2, 10));
                LedPreviewView pv = new LedPreviewView(this);
                pv.setPixels(sl != null ? sl.preview : null);
                tile.addView(pv, new LinearLayout.LayoutParams(-1, -2));
                TextView lb = text(n + (sl != null ? "" : " · ?"), 11, sl != null ? TEXT : MUTED, true);
                lb.setGravity(Gravity.CENTER);
                tile.addView(lb);
                tile.setOnClickListener(x -> slotMenu(n));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                row.addView(tile, lp);
            }
            m.addView(row);
        }
        hint(m, "„?” = nie wiemy, co tam jest (np. wgrane aplikacją iPixel Color) – możesz to pokazać na ekranie. "
                + "Do pamięci zapisuję dopiero wtedy, gdy ekran poprawnie wyświetli daną rzecz.");
    }

    private int pendingSlot;

    private void slotMenu(int n) {
        SlotStore.Slot sl = new SlotStore(this).get(n);
        String[] items = {"Pokaż na ekranie", "Wgraj zdjęcie", "Wgraj fragment filmu", "Wgraj tekst", "Usuń"};
        new AlertDialog.Builder(this)
                .setTitle("Miejsce " + n + (sl != null ? ": " + sl.label : ""))
                .setItems(items, (d, which) -> {
                    LedClient led = LedClient.get(this);
                    switch (which) {
                        case 0:
                            led.showSlot(n);
                            showTab(TAB_MEDIA);
                            break;
                        case 1:
                            pendingSlot = n;
                            pick("image/*", REQ_PHOTO);
                            break;
                        case 2:
                            pendingSlot = n;
                            pick("video/*", REQ_VIDEO);
                            break;
                        case 3:
                            final EditText et = new EditText(this);
                            et.setHint("Tekst do przewijania");
                            new AlertDialog.Builder(this)
                                    .setTitle("Tekst w miejscu " + n)
                                    .setView(et)
                                    .setPositiveButton("Zapisz", (dd, ww) -> {
                                        String t = et.getText().toString().trim();
                                        if (t.isEmpty()) return;
                                        led.saveTextToSlot(n, t, 0xFFC107);
                                        showTab(TAB_MEDIA);
                                    })
                                    .setNegativeButton("Anuluj", null)
                                    .show();
                            break;
                        default:
                            new AlertDialog.Builder(this)
                                    .setTitle("Usunąć miejsce " + n + "?")
                                    .setPositiveButton("Usuń", (dd, ww) -> {
                                        led.deleteSlot(n);
                                        showTab(TAB_MEDIA);
                                    })
                                    .setNegativeButton("Anuluj", null)
                                    .show();
                    }
                })
                .show();
    }

    // ================================================================== akcje

    private void restartDashboard() {
        Dashboard d = Dashboard.get(this);
        if (prefs.dashboard() && prefs.enabled() && notificationAccess()) d.start();
        else d.stop();
    }

    private void showWeatherNow() {
        new Thread(() -> {
            try {
                WeatherService.Weather w = WeatherService.fetch(prefs.lat(), prefs.lon());
                AppLog.i("Pogoda " + prefs.city() + ": " + Math.round(w.temp) + "°, " + WeatherService.describe(w.code));
                LedClient led = LedClient.get(this);
                led.previewNext = "Pogoda";
                led.showImage(WeatherScreen.render(w.temp, w.max, w.min, w.code, w.day, w.rainPct), true);
            } catch (Exception e) {
                main.post(() -> toast("Nie udało się pobrać pogody: " + e.getMessage()));
            }
        }).start();
    }

    private void setCity(String name) {
        if (name.trim().isEmpty()) return;
        toast("Szukam: " + name);
        new Thread(() -> {
            try {
                WeatherService.Place p = WeatherService.geocode(name);
                main.post(() -> {
                    if (p == null) {
                        toast("Nie znaleziono takiej miejscowości");
                        return;
                    }
                    prefs.setPlace(p.name, p.lat, p.lon);
                    Dashboard.get(this).invalidateWeather();
                    toast("Pogoda dla: " + p.name);
                    showWeatherNow();
                    if (tab == TAB_BOARD) showTab(TAB_BOARD);
                });
            } catch (Exception e) {
                main.post(() -> toast("Błąd sieci: " + e.getMessage()));
            }
        }).start();
    }

    private void toggleVisualizer() {
        if (VisualizerService.running) {
            VisualizerService.stop(this);
            return;
        }
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.RECORD_AUDIO);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!need.isEmpty()) {
            toast("Zezwól na dostęp do dźwięku i kliknij jeszcze raz.");
            requestPermissions(need.toArray(new String[0]), 3);
            return;
        }
        LedClient.get(this).releaseHold();
        VisualizerService.start(this);
    }

    private void restartVisualizerIfRunning() {
        if (VisualizerService.running) {
            VisualizerService.stop(this);
            main.postDelayed(() -> VisualizerService.start(this), 800);
        }
    }

    private void backToDashboard() {
        LedClient.get(this).releaseHold();
        if (VisualizerService.running) VisualizerService.stop(this);
        else LedClient.get(this).showClock();
        restartDashboard();
    }

    private void pick(String mime, int req) {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType(mime);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(i, "Wybierz"), req);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (VisualizerService.running) VisualizerService.stop(this);
        final LedClient led = LedClient.get(this);
        final int w = led.screenW(), h = led.screenH();
        final int slot = pendingSlot;
        pendingSlot = 0;
        if (req == REQ_PHOTO) {
            toast(slot > 0 ? "Wgrywam zdjęcie do miejsca " + slot + "…" : "Wysyłam zdjęcie…");
            new Thread(() -> {
                try {
                    int[] px = MediaTools.photo(this, uri, w, h);
                    AppLog.i("Zdjęcie przygotowane (" + w + "×" + h + "), wysyłam…");
                    if (slot > 0) led.saveImageToSlot(slot, px, w, h, "Zdjęcie");
                    else led.holdPhoto(px, w, h);
                } catch (Throwable e) {
                    AppLog.i("Zdjęcie: " + e);
                    main.post(() -> toast("Nie udało się odczytać zdjęcia: " + e.getMessage()));
                }
            }).start();
        } else if (req == REQ_VIDEO) {
            toast("Przerabiam film na animację – to potrwa kilka sekund…");
            final int start = prefs.videoStart(), len = prefs.videoLength();
            new Thread(() -> {
                try {
                    MediaTools.Clip clip = MediaTools.videoGif(this, uri, start, len, w, h, AppLog::i);
                    if (slot > 0) led.saveGifToSlot(slot, clip.gif, clip.first32, "Animacja");
                    else led.holdGif(clip.gif, clip.first32);
                } catch (Throwable e) {
                    AppLog.i("Film: " + e);
                    main.post(() -> toast("Nie udało się przerobić filmu: " + e.getMessage()));
                }
            }).start();
        }
        main.postDelayed(() -> { if (tab == TAB_MEDIA) showTab(TAB_MEDIA); }, 1500);
    }

    // ------------------------------------------------------------------ uprawnienia

    private String[] btPermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            return new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT};
        }
        return new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
    }

    private boolean hasBtPermissions() {
        for (String p : btPermissions()) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    private void requestBtPermissions() {
        requestPermissions(btPermissions(), 1);
    }

    private boolean notificationAccess() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        ComponentName me = new ComponentName(this, NotifService.class);
        return flat != null && flat.contains(me.flattenToString());
    }

    // ------------------------------------------------------------------ szukanie ekranu

    private void scan() {
        if (!hasBtPermissions()) {
            requestBtPermissions();
            return;
        }
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            toast("Włącz Bluetooth");
            return;
        }
        BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            toast("Skaner Bluetooth niedostępny");
            return;
        }
        LedClient.get(this).disconnectNow();
        final Map<String, String> found = new LinkedHashMap<>();
        final ScanCallback cb = new ScanCallback() {
            @Override
            public void onScanResult(int type, ScanResult r) {
                String name = r.getScanRecord() != null ? r.getScanRecord().getDeviceName() : null;
                if (name == null) name = r.getDevice().getName();
                if (name != null && name.toUpperCase(Locale.ROOT).contains("LED")) {
                    found.put(r.getDevice().getAddress(), name);
                }
            }
        };
        toast("Szukam ekranu przez 6 sekund…");
        scanner.startScan(null, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb);
        main.postDelayed(() -> {
            try {
                scanner.stopScan(cb);
            } catch (Exception ignored) {
            }
            if (found.isEmpty()) {
                toast("Nie znaleziono ekranu. Czy jest włączony i odłączony od aplikacji iPixel Color?");
                return;
            }
            final List<String> macs = new ArrayList<>(found.keySet());
            String[] labels = new String[macs.size()];
            for (int i = 0; i < macs.size(); i++) labels[i] = found.get(macs.get(i)) + "\n" + macs.get(i);
            new AlertDialog.Builder(this)
                    .setTitle("Wybierz wyświetlacz")
                    .setItems(labels, (d, which) -> {
                        String mac = macs.get(which);
                        prefs.setDevice(mac, found.get(mac));
                        LedClient.get(this).showMessage("Połączono ", 0x00E676, "z telefonem :)");
                        restartDashboard();
                        showTab(TAB_HOME);
                    })
                    .show();
        }, 6000);
    }

    // ------------------------------------------------------------------ wybór aplikacji

    private void chooseApps() {
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
        List<String[]> sorted = new ArrayList<>();
        for (ResolveInfo ri : list) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            sorted.add(new String[]{ri.loadLabel(pm).toString(), pkg});
        }
        Collections.sort(sorted, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        final Map<String, String> apps = new LinkedHashMap<>();
        for (String[] s : sorted) apps.put(s[1], s[0]);

        final List<String> pkgs = new ArrayList<>(apps.keySet());
        final String[] labels = new String[pkgs.size()];
        final boolean[] checked = new boolean[pkgs.size()];
        final Set<String> allowed = prefs.allowedApps();
        for (int k = 0; k < pkgs.size(); k++) {
            labels[k] = apps.get(pkgs.get(k));
            checked[k] = allowed.contains(pkgs.get(k));
        }
        new AlertDialog.Builder(this)
                .setTitle("Z których aplikacji? (nic = wszystkie)")
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Zapisz", (d, w) -> {
                    allowed.clear();
                    for (int k = 0; k < pkgs.size(); k++) if (checked[k]) allowed.add(pkgs.get(k));
                    prefs.setAllowedApps(allowed);
                    showTab(TAB_NOTIF);
                })
                .setNegativeButton("Anuluj", null)
                .show();
    }

    // ================================================================== klocki interfejsu

    private interface IntSetter { void set(int v); }
    private interface BoolSetter { void set(boolean v); }

    private LinearLayout card(LinearLayout page, String title, String subtitle) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(CARD, 16));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.addView(text(title, 17, TEXT, true));
        if (subtitle != null) {
            TextView s = text(subtitle, 13, MUTED, false);
            s.setPadding(0, dp(4), 0, dp(4));
            c.addView(s);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        page.addView(c, lp);
        return c;
    }

    private void info(LinearLayout c, String s) {
        TextView t = text(s, 14, TEXT, false);
        t.setPadding(0, dp(4), 0, dp(4));
        c.addView(t);
    }

    private void hint(LinearLayout c, String s) {
        TextView t = text(s, 12, MUTED, false);
        t.setPadding(0, dp(6), 0, 0);
        c.addView(t);
    }

    private LinearLayout valueRow(LinearLayout c, String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));
        row.addView(text(label, 15, TEXT, false), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(text(value + "  ›", 14, ACCENT, true));
        c.addView(row);
        return row;
    }

    private void switchRow(LinearLayout c, String label, String desc, boolean value, BoolSetter setter) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(label, 15, TEXT, false));
        if (desc != null) texts.addView(text(desc, 12, MUTED, false));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(this);
        s.setChecked(value);
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{ACCENT, 0xFFBDBDBD}));
        s.setTrackTintList(new ColorStateList(states, new int[]{0x88FF6A2B, 0xFF4A4F5A}));
        s.setOnCheckedChangeListener((v, ch) -> setter.set(ch));
        row.addView(s);
        row.setOnClickListener(v -> s.toggle());
        c.addView(row);
    }

    private void slider(LinearLayout c, String label, String unit, int min, int max, int value, IntSetter setter) {
        final TextView tv = text(label + ":  " + value + unit, 14, TEXT, false);
        tv.setPadding(0, dp(10), 0, 0);
        c.addView(tv);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(Math.max(0, Math.min(max - min, value - min)));
        sb.setProgressTintList(ColorStateList.valueOf(ACCENT));
        sb.setThumbTintList(ColorStateList.valueOf(ACCENT));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                tv.setText(label + ":  " + (p + min) + unit);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {}

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                setter.set(s.getProgress() + min);
            }
        });
        c.addView(sb);
    }

    private void buttons(LinearLayout c, String[] labels, View.OnClickListener[] ls) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(8), 0, 0);
        boolean first = true;
        for (int i = 0; i < labels.length; i++) {
            if (labels[i] == null) continue;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
            if (!first) lp.leftMargin = dp(8);
            row.addView(button(labels[i], false, ls[i]), lp);
            first = false;
        }
        c.addView(row);
    }

    private Button button(String label, boolean primary, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(primary ? 0xFF000000 : TEXT);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(round(primary ? ACCENT : CARD2, 12));
        b.setStateListAnimator(null);
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setOnClickListener(l);
        return b;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private static String hm(long t) {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(t));
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
