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
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@SuppressLint({"MissingPermission", "SetTextI18n"})
public class MainActivity extends Activity {

    private Prefs prefs;
    private TextView status, device, log;
    private EditText city;
    private Button vizButton, vizModeButton;
    private static final String[] VIZ_MODES = {
            "Pełny ekran (płynny, wybrany styl)",
            "Ramka rysowana w telefonie (info cały czas, wolniejsza)",
            "Rytm góra/dół + wstawki z informacjami (płynny)"};
    private static final int REQ_PHOTO = 10, REQ_VIDEO = 11;
    private LinearLayout root;
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);

        ScrollView sv = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        sv.addView(root);
        setContentView(sv);

        TextView title = new TextView(this);
        title.setText("LED Powiadomienia");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        status = new TextView(this);
        status.setPadding(0, dp(8), 0, dp(8));
        root.addView(status);

        button("1. Nadaj uprawnienia Bluetooth", v -> requestBtPermissions());
        button("2. Włącz dostęp do powiadomień", v ->
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        button("3. Wyszukaj wyświetlacz", v -> scan());

        device = new TextView(this);
        device.setPadding(0, dp(4), 0, dp(12));
        root.addView(device);

        toggle("Wysyłaj na ekran (główny włącznik)", prefs.enabled(), v -> {
            prefs.setEnabled(v);
            restartDashboard();
        });
        toggle("Pokazuj treść wiadomości", prefs.showContent(), prefs::setShowContent);
        toggle("Po powiadomieniu wróć do zegara", prefs.clockAfter(), prefs::setClockAfter);

        slider("Jasność", "%", 5, 100, prefs.brightness(), v -> {
            prefs.setBrightness(v);
            LedClient.get(this).applyBrightness();
        });
        slider("Czas wyświetlania", " s", 3, 60, prefs.duration(), prefs::setDuration);
        slider("Prędkość przewijania", "", 10, 100, prefs.speed(), prefs::setSpeed);
        slider("Wielkość tekstu", " px", 14, 30, prefs.textSize(), prefs::setTextSize);

        button("Wybierz aplikacje", v -> chooseApps());

        header("Tablica: zegar · pogoda · kalendarz");
        toggle("Włącz tablicę", prefs.dashboard(), v -> {
            prefs.setDashboard(v);
            restartDashboard();
        });
        toggle("Pokazuj pogodę", prefs.showWeather(), prefs::setShowWeather);
        toggle("Pokazuj najbliższe wydarzenie", prefs.showCalendar(), prefs::setShowCalendar);
        slider("Zmiana ekranu co", " s", 8, 60, prefs.cycleSeconds(), prefs::setCycleSeconds);
        button("Uprawnienie do kalendarza", v ->
                requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 2));

        city = new EditText(this);
        city.setSingleLine(true);
        city.setHint("Miasto, np. Częstochowa");
        city.setText(prefs.city());
        root.addView(city);
        button("Ustaw miasto dla pogody", v -> setCity(city.getText().toString()));
        button("Pokaż pogodę teraz", v -> showWeatherNow());
        toggle("Pokazuj Gorący Strzał x-kom (sprawdza o 10:00 i 22:00)", prefs.showHotShot(), prefs::setShowHotShot);
        button("Sprawdź Gorący Strzał teraz", v -> Dashboard.get(this).fetchHotShotNow());

        header("Muzyka, zdjęcia i filmy");
        vizButton = button("", v -> toggleVisualizer());
        toggle("Wizualizer słucha mikrofonu (zamiast muzyki z telefonu)", prefs.vizMic(), v -> {
            prefs.setVizMic(v);
            if (VisualizerService.running) {
                VisualizerService.stop(this);
                main.postDelayed(() -> VisualizerService.start(this), 800);
            }
        });
        vizModeButton = button("", v -> chooseVizMode());
        updateVizModeButton();
        slider("Wstawka z informacjami co", " s", 10, 120, prefs.infoEvery(), prefs::setInfoEvery);
        slider("Długość wstawki", " s", 2, 10, prefs.infoDuration(), prefs::setInfoDuration);
        slider("Styl (tylko tryb pełnoekranowy)", "", 1, 5, prefs.vizStyle() + 1, v -> prefs.setVizStyle(v - 1));
        button("Wyślij zdjęcie z galerii", v -> pick("image/*", REQ_PHOTO));
        slider("Film: początek od", " s", 0, 300, prefs.videoStart(), prefs::setVideoStart);
        slider("Film: długość klipu", " s", 2, 10, prefs.videoLength(), prefs::setVideoLength);
        button("Wyślij fragment filmu", v -> pick("video/*", REQ_VIDEO));
        button("Wróć do tablicy", v -> backToDashboard());
        button("Wyślij test", v -> LedClient.get(this).showMessage("Test: ",
                0xFFC107, "Zażółć gęślą jaźń – działa!"));
        button("Pokaż zegar", v -> LedClient.get(this).showClock());

        TextView logTitle = new TextView(this);
        logTitle.setText("Dziennik");
        logTitle.setTypeface(Typeface.DEFAULT_BOLD);
        logTitle.setPadding(0, dp(16), 0, dp(4));
        root.addView(logTitle);

        log = new TextView(this);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextSize(12);
        root.addView(log);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        restartDashboard();
        updateVizButton();
        AppLog.setListener(all -> log.setText(all));
        log.setText(AppLog.text());
    }

    @Override
    protected void onPause() {
        super.onPause();
        AppLog.setListener(null);
    }

    private void refresh() {
        boolean bt = hasBtPermissions();
        boolean nl = notificationAccess();
        boolean cal = CalendarReader.hasPermission(this);
        status.setText((bt ? "✅" : "❌") + " Bluetooth\n" + (nl ? "✅" : "❌") + " Dostęp do powiadomień\n"
                + (cal ? "✅" : "➖") + " Kalendarz (opcjonalnie)");
        String mac = prefs.mac();
        device.setText(mac.isEmpty() ? "Wyświetlacz: nie wybrano"
                : "Wyświetlacz: " + prefs.deviceName() + " (" + mac + ")");
    }

    // ------------------------------------------------------------ uprawnienia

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

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        refresh();
        restartDashboard();
    }

    private boolean notificationAccess() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        ComponentName me = new ComponentName(this, NotifService.class);
        return flat != null && flat.contains(me.flattenToString());
    }

    // ------------------------------------------------------------ skanowanie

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
            toast("Skaner BLE niedostępny");
            return;
        }
        LedClient.get(this).disconnectNow();
        final Map<String, String> found = new LinkedHashMap<>();
        final ScanCallback cb = new ScanCallback() {
            @Override
            public void onScanResult(int type, ScanResult r) {
                String name = r.getScanRecord() != null ? r.getScanRecord().getDeviceName() : null;
                if (name == null) name = r.getDevice().getName();
                if (name != null && name.toUpperCase().contains("LED")) {
                    found.put(r.getDevice().getAddress(), name);
                }
            }
        };
        toast("Szukam przez 6 sekund… (zamknij aplikację iPixel Color)");
        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        scanner.startScan(null, settings, cb);
        main.postDelayed(() -> {
            try {
                scanner.stopScan(cb);
            } catch (Exception ignored) {
            }
            if (found.isEmpty()) {
                toast("Nie znaleziono ekranu. Sprawdź, czy jest włączony i odłączony od innej aplikacji.");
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
                        refresh();
                        LedClient.get(this).showMessage("Połączono ", 0x00E676, "z telefonem :)");
                    })
                    .show();
        }, 6000);
    }

    // ------------------------------------------------------------ wybór aplikacji

    private void chooseApps() {
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
        final Map<String, String> apps = new LinkedHashMap<>();
        List<String[]> sorted = new ArrayList<>();
        for (ResolveInfo ri : list) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            sorted.add(new String[]{ri.loadLabel(pm).toString(), pkg});
        }
        Collections.sort(sorted, (a, b) -> a[0].compareToIgnoreCase(b[0]));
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
                    toast(allowed.isEmpty() ? "Wszystkie aplikacje" : "Wybrano: " + allowed.size());
                })
                .setNegativeButton("Anuluj", null)
                .show();
    }

    // ------------------------------------------------------------ tablica

    private void restartDashboard() {
        Dashboard d = Dashboard.get(this);
        if (prefs.dashboard() && prefs.enabled() && notificationAccess()) d.start();
        else d.stop();
    }

    private void setCity(String name) {
        if (name.trim().isEmpty()) return;
        toast("Szukam: " + name);
        new Thread(() -> {
            try {
                WeatherService.Place p = WeatherService.geocode(name);
                main.post(() -> {
                    if (p == null) {
                        toast("Nie znaleziono miejscowości");
                        return;
                    }
                    prefs.setPlace(p.name, p.lat, p.lon);
                    city.setText(p.name);
                    Dashboard.get(this).invalidateWeather();
                    toast("Pogoda dla: " + p.name);
                    showWeatherNow();
                });
            } catch (Exception e) {
                main.post(() -> toast("Błąd sieci: " + e.getMessage()));
            }
        }).start();
    }

    private void showWeatherNow() {
        new Thread(() -> {
            try {
                WeatherService.Weather w = WeatherService.fetch(prefs.lat(), prefs.lon());
                AppLog.i("Pogoda " + prefs.city() + ": " + Math.round(w.temp) + "°, "
                        + WeatherService.describe(w.code));
                LedClient.get(this).showImage(
                        WeatherScreen.render(w.temp, w.max, w.min, w.code, w.day, w.rainPct));
            } catch (Exception e) {
                AppLog.i("Nie udało się pobrać pogody: " + e.getMessage());
            }
        }).start();
    }

    // ------------------------------------------------------------ multimedia

    private void updateVizButton() {
        if (vizButton != null) {
            vizButton.setText(VisualizerService.running ? "⏹ Wyłącz wizualizer muzyki" : "🎵 Włącz wizualizer muzyki");
        }
    }

    private void toggleVisualizer() {
        if (VisualizerService.running) {
            VisualizerService.stop(this);
            main.postDelayed(this::updateVizButton, 500);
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
            toast("Wizualizer potrzebuje dostępu do dźwięku – zezwól i kliknij jeszcze raz.");
            requestPermissions(need.toArray(new String[0]), 3);
            return;
        }
        LedClient.get(this).releaseHold();
        VisualizerService.start(this);
        main.postDelayed(this::updateVizButton, 500);
    }

    private void updateVizModeButton() {
        vizModeButton.setText("Tryb wizualizera: " + VIZ_MODES[prefs.vizMode()]);
    }

    private void chooseVizMode() {
        new AlertDialog.Builder(this)
                .setTitle("Tryb wizualizera")
                .setSingleChoiceItems(VIZ_MODES, prefs.vizMode(), (d, which) -> {
                    prefs.setVizMode(which);
                    updateVizModeButton();
                    d.dismiss();
                })
                .show();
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
        final android.net.Uri uri = data.getData();
        if (VisualizerService.running) VisualizerService.stop(this);
        if (req == REQ_PHOTO) {
            new Thread(() -> {
                try {
                    LedClient.get(this).holdPhoto(MediaTools.photo(this, uri));
                } catch (Exception e) {
                    AppLog.i("Zdjęcie: " + e.getMessage());
                }
            }).start();
        } else if (req == REQ_VIDEO) {
            toast("Przerabiam film na animację…");
            final int start = prefs.videoStart(), len = prefs.videoLength();
            new Thread(() -> {
                try {
                    byte[] gif = MediaTools.videoGif(this, uri, start, len, AppLog::i);
                    LedClient.get(this).holdGif(gif);
                } catch (Exception e) {
                    AppLog.i("Film: " + e.getMessage());
                }
            }).start();
        }
    }

    private void backToDashboard() {
        LedClient.get(this).releaseHold();
        if (VisualizerService.running) VisualizerService.stop(this);
        else LedClient.get(this).showClock();
        main.postDelayed(this::updateVizButton, 500);
        restartDashboard();
    }

    // ------------------------------------------------------------ UI pomocnicze

    private void header(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(18);
        t.setPadding(0, dp(20), 0, dp(4));
        root.addView(t);
    }

    private interface IntSetter { void set(int v); }
    private interface BoolSetter { void set(boolean v); }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        root.addView(b);
        return b;
    }

    private void toggle(String text, boolean value, BoolSetter setter) {
        Switch s = new Switch(this);
        s.setText(text);
        s.setChecked(value);
        s.setPadding(0, dp(8), 0, dp(8));
        s.setOnCheckedChangeListener((v, c) -> setter.set(c));
        root.addView(s);
    }

    private void slider(String label, String unit, int min, int max, int value, IntSetter setter) {
        final TextView tv = new TextView(this);
        tv.setPadding(0, dp(10), 0, 0);
        tv.setText(label + ": " + value + unit);
        root.addView(tv);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(value - min);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                tv.setText(label + ": " + (p + min) + unit);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {}

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                setter.set(s.getProgress() + min);
            }
        });
        root.addView(sb);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
