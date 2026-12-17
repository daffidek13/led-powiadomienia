package pl.dawid.ledpowiadomienia;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.Visualizer;
import android.os.Build;
import android.os.IBinder;

/**
 * Wizualizer muzyki: liczy 11 pasm z dźwięku i wysyła je na ekran w trybie rytmu.
 * Źródło: muzyka grana w telefonie (Visualizer) albo mikrofon.
 */
@SuppressLint("MissingPermission")
public class VisualizerService extends Service {

    public static final String ACTION_STOP = "stop";
    private static final String CHANNEL = "viz";
    private static final long MIN_FRAME_MS = 50; // do 20 klatek na sekundę

    public static volatile boolean running;

    private Visualizer viz;
    private Thread micThread;
    private volatile boolean micRun;
    private final AudioBands bands = new AudioBands();
    private long lastSend;

    public static void start(Context ctx) {
        Intent i = new Intent(ctx, VisualizerService.class);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    public static void stop(Context ctx) {
        ctx.startService(new Intent(ctx, VisualizerService.class).setAction(ACTION_STOP));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        goForeground();
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (running) return START_NOT_STICKY;
        running = true;

        Prefs prefs = new Prefs(this);
        if (prefs.vizMic() || !startPlayback()) startMic();
        return START_NOT_STICKY;
    }

    private void goForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Wizualizer",
                    NotificationManager.IMPORTANCE_LOW));
        }
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, VisualizerService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 2,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        Notification n = b.setContentTitle("Wizualizer muzyki działa")
                .setContentText("Dotknij, żeby otworzyć aplikację")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Zatrzymaj", stop).build())
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(7, n);
        }
    }

    /** Dźwięk odtwarzany w telefonie (Spotify, YouTube…). */
    private boolean startPlayback() {
        try {
            viz = new Visualizer(0);
            viz.setEnabled(false);
            int[] range = Visualizer.getCaptureSizeRange();
            viz.setCaptureSize(Math.max(range[0], Math.min(1024, range[1])));
            int rate = Math.min(Visualizer.getMaxCaptureRate(), 20000);
            viz.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override
                public void onWaveFormDataCapture(Visualizer v, byte[] w, int sr) {}

                @Override
                public void onFftDataCapture(Visualizer v, byte[] fft, int samplingRateMilliHz) {
                    double[] m = AudioBands.fromVisualizerFft(fft);
                    push(bands.levels(m, samplingRateMilliHz / 1000, fft.length));
                }
            }, rate, false, true);
            viz.setEnabled(true);
            AppLog.i("Wizualizer: muzyka z telefonu.");
            return true;
        } catch (Throwable t) {
            AppLog.i("Muzyka z telefonu niedostępna (" + t.getMessage() + ") – używam mikrofonu.");
            if (viz != null) viz.release();
            viz = null;
            return false;
        }
    }

    private void startMic() {
        micRun = true;
        micThread = new Thread(() -> {
            int rate = 44100, n = 1024;
            int buf = Math.max(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT), n * 4);
            AudioRecord rec = null;
            try {
                rec = new AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, buf);
                rec.startRecording();
                AppLog.i("Wizualizer: mikrofon.");
                short[] s = new short[n];
                while (micRun) {
                    int got = 0;
                    while (got < n && micRun) {
                        int r = rec.read(s, got, n - got);
                        if (r <= 0) break;
                        got += r;
                    }
                    push(bands.levels(AudioBands.fftMagnitudes(s, n), rate, n));
                }
            } catch (Throwable t) {
                AppLog.i("Mikrofon niedostępny: " + t.getMessage());
            } finally {
                if (rec != null) {
                    try { rec.stop(); } catch (Throwable ignored) {}
                    rec.release();
                }
            }
        });
        micThread.start();
    }

    private int[] peakLevels = new int[AudioBands.BANDS];

    private void push(int[] levels) {
        Prefs prefs = new Prefs(this);
        long now = System.currentTimeMillis();
        if (prefs.vizEdge()) {
            // zapamiętujemy szczyty między klatkami, żeby żaden "bit" nie umknął
            for (int i = 0; i < levels.length; i++) peakLevels[i] = Math.max(peakLevels[i], levels[i]);
            if (now - lastSend < 100) return;
            lastSend = now;
            int[] l = peakLevels;
            peakLevels = new int[AudioBands.BANDS];
            java.util.Calendar c = java.util.Calendar.getInstance();
            String time = String.format(java.util.Locale.US, "%d:%02d",
                    c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE));
            String date = String.format(java.util.Locale.US, "%d.%02d",
                    c.get(java.util.Calendar.DAY_OF_MONTH), c.get(java.util.Calendar.MONTH) + 1);
            Double temp = prefs.showWeather() ? Dashboard.get(this).currentTemp() : null;
            LedClient.get(this).sendFrame(EdgeFrame.render(l, time, temp, date));
            return;
        }
        if (now - lastSend < MIN_FRAME_MS) return;
        lastSend = now;
        LedClient.get(this).sendRhythm(IPixelProtocol.rhythm(prefs.vizStyle(), levels));
    }

    @Override
    public void onDestroy() {
        running = false;
        micRun = false;
        if (viz != null) {
            try { viz.setEnabled(false); } catch (Throwable ignored) {}
            viz.release();
            viz = null;
        }
        AppLog.i("Wizualizer zatrzymany.");
        LedClient.get(this).showClock();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
