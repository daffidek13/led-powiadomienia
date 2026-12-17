package pl.dawid.ledpowiadomienia;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.Calendar;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Połączenie BLE z wyświetlaczem. Wszystkie operacje idą po kolei w jednym wątku,
 * bo Android pozwala na tylko jedną operację GATT naraz.
 */
@SuppressLint("MissingPermission")
@SuppressWarnings("deprecation")
public final class LedClient {

    private static final UUID WRITE = UUID.fromString(IPixelProtocol.WRITE_UUID);
    private static final UUID NOTIFY = UUID.fromString(IPixelProtocol.NOTIFY_UUID);
    private static final UUID CCCD = UUID.fromString(IPixelProtocol.CCCD_UUID);
    /** Po tylu sekundach bez pracy rozłączamy się, żeby oficjalna aplikacja też mogła się połączyć. */
    private static final int IDLE_DISCONNECT_S = 20;

    private static LedClient instance;

    public static synchronized LedClient get(Context ctx) {
        if (instance == null) instance = new LedClient(ctx.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Prefs prefs;
    private final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1);
    private ScheduledFuture<?> idleTask;

    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeChar;
    private volatile boolean connected;
    private volatile int mtu = 23;
    private volatile CountDownLatch connLatch, discLatch, mtuLatch, descLatch, writeLatch, notifyLatch;
    private volatile boolean lastOpOk;

    private LedClient(Context ctx) {
        this.ctx = ctx;
        this.prefs = new Prefs(ctx);
        this.screenW = prefs.screenW();
        this.screenH = prefs.screenH();
        // anulowany licznik bezczynności nie może zostawać w kolejce (sprawdzamy, czy kolejka jest pusta)
        worker.setRemoveOnCancelPolicy(true);
    }

    // ---------------------------------------------------------------- API

    /** Pokazuje powiadomienie: etykieta w kolorze aplikacji + treść na biało. */
    /** Do kiedy trwa wyświetlanie powiadomienia (tablica wtedy czeka). */
    private volatile long busyUntil;

    /** Czy trwa powiadomienie albo coś czeka w kolejce. */
    public boolean isBusy() {
        return System.currentTimeMillis() < busyUntil || !worker.getQueue().isEmpty();
    }

    public void showMessage(String label, int labelColor, String body) {
        if (worker.getQueue().size() > 4) {
            AppLog.i("Za dużo powiadomień w kolejce, pomijam: " + label);
            return;
        }
        busyUntil = System.currentTimeMillis() + prefs.duration() * 1000L + 5000;
        worker.execute(() -> {
            cancelIdle();
            try {
                busyUntil = System.currentTimeMillis() + prefs.duration() * 1000L + 5000;
                if (!sendText(label, labelColor, body)) return;
                AppLog.i("Wysłano: " + label + shorten(body));
                Thread.sleep(prefs.duration() * 1000L);
                List<byte[]> held = heldWindows;
                if (hold && held != null && worker.getQueue().isEmpty()) {
                    for (byte[] w : held) sendMessage(w, true); // wracamy do zdjęcia/animacji
                } else if (prefs.clockAfter() && !prefs.dashboard() && worker.getQueue().isEmpty()) {
                    sendMessage(clockCommand(), true);
                }
            } catch (InterruptedException ignored) {
            } catch (Exception e) {
                AppLog.i("Błąd: " + e);
                closeGatt();
            } finally {
                busyUntil = 0;
                scheduleIdle();
            }
        });
    }

    /** Przewijany tekst bez czekania (używa tablica). */
    public void showScrollText(String label, int labelColor, String body) {
        worker.execute(() -> {
            cancelIdle();
            try {
                sendText(label, labelColor, body);
            } catch (Exception e) {
                AppLog.i("Błąd: " + e);
                closeGatt();
            }
            scheduleIdle();
        });
    }

    /** Obrazek 32x32 (piksele 0xRRGGBB). */
    public void showImage(int[] rgb32x32) {
        worker.execute(() -> {
            cancelIdle();
            try {
                setPreview(rgb32x32, previewNext != null ? previewNext : "Obrazek");
                previewNext = null;
                if (ensureConnected()) {
                    for (byte[] w : IPixelProtocol.imageWindows(png(rgb32x32), 0)) sendMessage(w, true);
                }
            } catch (Exception e) {
                AppLog.i("Błąd obrazka: " + e);
                closeGatt();
            }
            scheduleIdle();
        });
    }

    private int rhythmCount;

    /** Klatka wizualizera – wysyłana bez czekania; gdy ekran jest zajęty, klatka przepada. */
    public void sendRhythm(byte[] cmd) {
        if (System.currentTimeMillis() < busyUntil || !worker.getQueue().isEmpty()) return;
        worker.execute(() -> {
            cancelIdle();
            try {
                if (ensureConnected()) writeChunk(cmd, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE, 1);
                if (++rhythmCount % 4 == 0) setPreview(Pixels.rhythmPreview(cmd), "Wizualizer (wbudowany styl)");
            } catch (Exception e) {
                AppLog.i("Błąd wizualizera: " + e);
                closeGatt();
            }
            scheduleIdle();
        });
    }

    private int framesSent;
    private long framesSince;

    /** Klatka wizualizera na ramce (obrazek). Gdy ekran jest zajęty – klatka przepada. */
    public void sendFrame(int[] rgb32x32) {
        if (System.currentTimeMillis() < busyUntil || !worker.getQueue().isEmpty()) return;
        worker.execute(() -> {
            cancelIdle();
            try {
                if (ensureConnected()) {
                    setPreview(rgb32x32, "Wizualizer");
                    for (byte[] w : IPixelProtocol.imageWindows(png(rgb32x32), 0)) sendMessage(w, true, 600);
                    framesSent++;
                    long now = System.currentTimeMillis();
                    if (framesSince == 0) framesSince = now;
                    if (now - framesSince >= 10_000) {
                        AppLog.i(String.format(java.util.Locale.US, "Ramka: %.1f klatek/s",
                                framesSent * 1000.0 / (now - framesSince)));
                        framesSent = 0;
                        framesSince = now;
                    }
                }
            } catch (Exception e) {
                AppLog.i("Błąd klatki: " + e);
                closeGatt();
            }
            scheduleIdle();
        });
    }

    // ---- zdjęcie / animacja "przypięte" do ekranu (tablica wtedy czeka)

    private volatile boolean hold;
    private volatile List<byte[]> heldWindows;

    public boolean mediaHold() { return hold; }

    public void releaseHold() {
        hold = false;
        heldWindows = null;
        fireState();
    }

    /** Etykieta podglądu dla najbliższego obrazka (np. "Pogoda"). */
    public volatile String previewNext;

    /** Zdjęcie 32x32 zostaje na ekranie, aż wrócisz do tablicy. */
    public void holdPhoto(int[] rgb, int w, int h) {
        setPreview(Pixels.fit(rgb, w, h, 32, 32), "Zdjęcie (przypięte)");
        holdWindows(IPixelProtocol.imageWindows(PngEncoder.encodeRgb(rgb, w, h), 0), "Zdjęcie");
    }

    /** Animowany GIF 32x32 – ekran odtwarza go w pętli, aż wrócisz do tablicy. */
    public void holdGif(byte[] gif, int[] firstFrame32) {
        setPreview(firstFrame32, "Animacja z filmu (przypięta)");
        holdWindows(IPixelProtocol.gifWindows(gif, 0), "Animacja");
    }

    private void holdWindows(List<byte[]> windows, String what) {
        hold = true;
        heldWindows = windows;
        worker.execute(() -> {
            cancelIdle();
            try {
                if (ensureConnected()) {
                    boolean ok = true;
                    for (byte[] w : windows) ok &= sendMessage(w, true);
                    AppLog.i(what + (ok ? " wysłane." : " wysłane, ale ekran nie potwierdził."));
                }
            } catch (Exception e) {
                AppLog.i("Błąd: " + e);
                closeGatt();
            }
            scheduleIdle();
        });
    }

    private boolean sendText(String label, int labelColor, String body) throws InterruptedException {
        TextRenderer.Chunks ch = TextRenderer.render(
                new String[]{label, body},
                new int[]{labelColor, 0xFFFFFF},
                prefs.textSize());
        List<byte[]> windows = IPixelProtocol.textWindows(ch.rows, ch.colors,
                IPixelProtocol.ANIM_SCROLL_LEFT, prefs.speed(), labelColor, 0);
        setPreview(Pixels.textPreview(ch.rows, ch.colors), "Tekst: " + label + body);
        if (!ensureConnected()) return false;
        boolean ok = true;
        for (byte[] w : windows) ok &= sendMessage(w, true);
        if (!ok) AppLog.i("Ekran nie potwierdził odbioru tekstu.");
        return true;
    }

    public void applyBrightness() {
        worker.execute(() -> {
            cancelIdle();
            try {
                if (ensureConnected()) {
                    sendMessage(IPixelProtocol.brightness(prefs.brightness()), true);
                    AppLog.i("Jasność: " + prefs.brightness() + "%");
                }
            } catch (InterruptedException ignored) {
            }
            scheduleIdle();
        });
    }

    public void showClock() {
        worker.execute(() -> {
            cancelIdle();
            setPreview(Pixels.clockPreview(), "Zegar");
            try {
                if (ensureConnected()) sendMessage(clockCommand(), true);
            } catch (InterruptedException ignored) {
            }
            scheduleIdle();
        });
    }

    public void disconnectNow() {
        worker.execute(this::closeGatt);
    }

    // ---------------------------------------------------------------- BLE

    private boolean hasConnectPermission() {
        return Build.VERSION.SDK_INT < 31 || ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean ensureConnected() throws InterruptedException {
        if (connected && gatt != null && writeChar != null) return true;
        closeGatt();

        String mac = prefs.mac();
        if (mac.isEmpty()) {
            AppLog.i("Nie wybrano wyświetlacza – użyj „Wyszukaj wyświetlacz”.");
            return false;
        }
        if (!hasConnectPermission()) {
            AppLog.i("Brak uprawnienia Bluetooth – nadaj je w aplikacji.");
            return false;
        }
        BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            AppLog.i("Bluetooth jest wyłączony.");
            return false;
        }

        for (int attempt = 1; attempt <= 2; attempt++) {
            AppLog.i("Łączenie z " + mac + (attempt > 1 ? " (ponownie)" : "") + "…");
            BluetoothDevice dev = adapter.getRemoteDevice(mac);
            connLatch = new CountDownLatch(1);
            gatt = dev.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE);
            if (gatt != null && connLatch.await(12, TimeUnit.SECONDS) && connected) {
                if (setupGatt()) {
                    AppLog.i("Połączono (MTU " + mtu + ").");
                    return true;
                }
            }
            closeGatt();
            Thread.sleep(800);
        }
        AppLog.i("Nie udało się połączyć. Zamknij aplikację iPixel Color i sprawdź, czy ekran jest włączony.");
        return false;
    }

    private boolean setupGatt() throws InterruptedException {
        discLatch = new CountDownLatch(1);
        if (!gatt.discoverServices() || !discLatch.await(10, TimeUnit.SECONDS)) return false;

        BluetoothGattCharacteristic notifyChar = null;
        writeChar = null;
        for (BluetoothGattService s : gatt.getServices()) {
            BluetoothGattCharacteristic w = s.getCharacteristic(WRITE);
            BluetoothGattCharacteristic n = s.getCharacteristic(NOTIFY);
            if (w != null) writeChar = w;
            if (n != null) notifyChar = n;
        }
        if (writeChar == null) {
            AppLog.i("To urządzenie nie wygląda na ekran iPixel (brak charakterystyki fa02).");
            return false;
        }

        mtuLatch = new CountDownLatch(1);
        if (gatt.requestMtu(247)) mtuLatch.await(5, TimeUnit.SECONDS);

        if (notifyChar != null) {
            gatt.setCharacteristicNotification(notifyChar, true);
            BluetoothGattDescriptor d = notifyChar.getDescriptor(CCCD);
            if (d != null) {
                descLatch = new CountDownLatch(1);
                boolean started;
                if (Build.VERSION.SDK_INT >= 33) {
                    started = gatt.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                            == BluetoothGatt.GATT_SUCCESS;
                } else {
                    d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    started = gatt.writeDescriptor(d);
                }
                if (started) descLatch.await(5, TimeUnit.SECONDS);
            }
        }

        // Przywitanie: odczyt informacji o urządzeniu + ustawienie godziny.
        Calendar c = Calendar.getInstance();
        sendMessage(IPixelProtocol.deviceInfo(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE),
                c.get(Calendar.SECOND)), true);
        sendMessage(IPixelProtocol.brightness(prefs.brightness()), true);
        return true;
    }

    /** Wysyła jedną wiadomość w paczkach po (MTU-3) bajtów i opcjonalnie czeka na odpowiedź ekranu. */
    private boolean sendMessage(byte[] msg, boolean waitAck) {
        return sendMessage(msg, waitAck, 6000);
    }

    private boolean sendMessage(byte[] msg, boolean waitAck, long ackTimeoutMs) {
        if (gatt == null || writeChar == null) return false;
        try {
            notifyLatch = new CountDownLatch(1);
            int chunk = Math.max(20, Math.min(244, mtu - 3));
            for (int pos = 0; pos < msg.length; pos += chunk) {
                int len = Math.min(chunk, msg.length - pos);
                byte[] part = new byte[len];
                System.arraycopy(msg, pos, part, 0, len);
                if (!writeChunk(part)) {
                    AppLog.i("Zapis BLE nie powiódł się.");
                    connected = false;
                    return false;
                }
            }
            if (waitAck) return notifyLatch.await(ackTimeoutMs, TimeUnit.MILLISECONDS);
            return true;
        } catch (InterruptedException e) {
            return false;
        }
    }

    private boolean writeChunk(byte[] part) throws InterruptedException {
        return writeChunk(part, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT, 3);
    }

    private boolean writeChunk(byte[] part, int writeType, int maxTries) throws InterruptedException {
        for (int tries = 0; tries < maxTries; tries++) {
            writeLatch = new CountDownLatch(1);
            lastOpOk = false;
            boolean started;
            if (Build.VERSION.SDK_INT >= 33) {
                started = gatt.writeCharacteristic(writeChar, part, writeType) == BluetoothGatt.GATT_SUCCESS;
            } else {
                writeChar.setWriteType(writeType);
                writeChar.setValue(part);
                started = gatt.writeCharacteristic(writeChar);
            }
            if (started && writeLatch.await(3, TimeUnit.SECONDS) && lastOpOk) return true;
            Thread.sleep(50);
        }
        return false;
    }

    private void closeGatt() {
        boolean was = connected;
        connected = false;
        if (was) fireState();
        writeChar = null;
        if (gatt != null) {
            try {
                gatt.disconnect();
                gatt.close();
            } catch (Exception ignored) {
            }
            gatt = null;
        }
    }

    private void cancelIdle() {
        if (idleTask != null) idleTask.cancel(false);
    }

    private void scheduleIdle() {
        cancelIdle();
        if ((prefs.dashboard() && prefs.enabled()) || VisualizerService.running || hold) return; // zostajemy połączeni
        idleTask = worker.schedule(() -> {
            if (gatt != null) {
                closeGatt();
                AppLog.i("Rozłączono (bezczynność).");
            }
        }, IDLE_DISCONNECT_S, TimeUnit.SECONDS);
    }

    private static byte[] clockCommand() {
        Calendar c = Calendar.getInstance();
        int dow = c.get(Calendar.DAY_OF_WEEK); // 1 = niedziela
        int dowMon = dow == Calendar.SUNDAY ? 7 : dow - 1;
        return IPixelProtocol.clockMode(1, true, true, c.get(Calendar.YEAR),
                c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH), dowMon);
    }

    private static String shorten(String s) {
        if (s == null) return "";
        return s.length() > 40 ? s.substring(0, 40) + "…" : s;
    }

    private static void countDown(CountDownLatch l) {
        if (l != null) l.countDown();
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                connected = true;
                countDown(connLatch);
                fireState();
            } else {
                connected = false;
                fireState();
                countDown(connLatch);
                countDown(discLatch);
                countDown(mtuLatch);
                countDown(descLatch);
                countDown(writeLatch);
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            countDown(discLatch);
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int newMtu, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = newMtu;
            countDown(mtuLatch);
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            countDown(descLatch);
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            lastOpOk = status == BluetoothGatt.GATT_SUCCESS;
            countDown(writeLatch);
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            // Android 12 i starsze
            if (Build.VERSION.SDK_INT < 33) handleNotify(c.getValue());
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            // Android 13+
            handleNotify(value);
        }
    };

    private void handleNotify(byte[] value) {
        if (value == null || value.length == 0) return;
        // odpowiedź na "informacje o urządzeniu": bajt 4 = typ ekranu (128..147)
        if (value.length >= 5 && (value[4] & 0xFF) >= 128 && (value[4] & 0xFF) <= 147 && value[0] != 0x05) {
            int[] wh = sizeForType(value[4] & 0xFF);
            if (wh[0] != screenW || wh[1] != screenH) {
                screenW = wh[0];
                screenH = wh[1];
                prefs.setScreenSize(screenW, screenH);
            }
            AppLog.i("Ekran zgłasza rozmiar " + screenW + "×" + screenH + ".");
        }
        // Każda odpowiedź ekranu kończy oczekiwanie (ACK okna albo odpowiedź na komendę).
        countDown(notifyLatch);
    }

    private volatile int screenW = 32, screenH = 32;

    public int screenW() { return screenW; }
    public int screenH() { return screenH; }

    private static int[] sizeForType(int t) {
        int[] typeForByte = {0, 2, 4, 3, 1, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19};
        int led = typeForByte[t - 128];
        int[][] bySize = {{64, 64}, {96, 16}, {32, 32}, {64, 16}, {32, 16}, {64, 20}, {128, 32}, {144, 16},
                {192, 16}, {48, 24}, {64, 32}, {96, 32}, {128, 32}, {96, 32}, {160, 32}, {192, 32},
                {256, 32}, {320, 32}, {384, 32}, {448, 32}};
        return bySize[led];
    }

    /** Dopasowuje obraz 32x32 do rzeczywistego rozmiaru ekranu (wyśrodkowany, bez zniekształceń). */
    public int[] fit(int[] px32) {
        return Pixels.fit(px32, 32, 32, screenW, screenH);
    }

    private byte[] png(int[] px32) {
        return PngEncoder.encodeRgb(fit(px32), screenW, screenH);
    }

    // ------------------------------------------------------------ podgląd i stan dla aplikacji

    public interface StateListener { void onState(); }

    private volatile int[] previewPx;
    private volatile String previewLabel = "—";
    private volatile StateListener stateListener;

    public void setStateListener(StateListener l) { stateListener = l; }
    public int[] preview() { return previewPx; }
    public String previewLabel() { return previewLabel; }
    public boolean isConnected() { return connected && writeChar != null; }

    void setPreview(int[] px, String label) {
        previewPx = px;
        previewLabel = label;
        fireState();
    }

    void fireState() {
        StateListener l = stateListener;
        if (l != null) l.onState();
    }
}
