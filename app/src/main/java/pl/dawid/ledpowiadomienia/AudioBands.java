package pl.dawid.ledpowiadomienia;

/**
 * Zamienia widmo dźwięku na 11 słupków 0..15 (skala logarytmiczna częstotliwości,
 * automatyczne wzmocnienie, płynne opadanie). Czysta Java.
 */
public final class AudioBands {
    public static final int BANDS = 11;
    private static final double F_MIN = 40, F_MAX = 16000;

    private final double[] smooth = new double[BANDS];
    private double peak = 1e-3;

    /**
     * @param mags       amplitudy kolejnych prążków FFT (od 0 Hz)
     * @param sampleRate częstotliwość próbkowania w Hz
     * @param fftSize    rozmiar FFT (liczba próbek)
     */
    public int[] levels(double[] mags, int sampleRate, int fftSize) {
        double binHz = (double) sampleRate / fftSize;
        double[] band = new double[BANDS];
        double frameMax = 0;
        for (int b = 0; b < BANDS; b++) {
            double f0 = F_MIN * Math.pow(F_MAX / F_MIN, (double) b / BANDS);
            double f1 = F_MIN * Math.pow(F_MAX / F_MIN, (double) (b + 1) / BANDS);
            int i0 = Math.max(1, (int) Math.floor(f0 / binHz));
            int i1 = Math.min(mags.length - 1, Math.max(i0, (int) Math.ceil(f1 / binHz)));
            double sum = 0;
            int n = 0;
            for (int i = i0; i <= i1; i++) {
                sum += mags[i];
                n++;
            }
            double v = n > 0 ? sum / n : 0;
            v *= 1 + b * 0.35; // wysokie tony są cichsze – lekko je podbijamy
            band[b] = v;
            frameMax = Math.max(frameMax, v);
        }
        // automatyczne wzmocnienie: szczyt szybko rośnie, powoli opada
        peak = Math.max(frameMax, peak * 0.995);
        peak = Math.max(peak, 1e-4);

        int[] out = new int[BANDS];
        for (int b = 0; b < BANDS; b++) {
            double norm = Math.sqrt(band[b] / peak); // pierwiastek = żywsze niskie poziomy
            norm = Math.min(1, norm);
            smooth[b] = norm > smooth[b] ? norm : smooth[b] * 0.8 + norm * 0.2;
            out[b] = (int) Math.round(smooth[b] * 15);
        }
        return out;
    }

    /** Amplitudy z danych FFT klasy android.media.audiofx.Visualizer (re/im jako bajty). */
    public static double[] fromVisualizerFft(byte[] fft) {
        int n = fft.length / 2;
        double[] m = new double[n];
        m[0] = Math.abs(fft[0]);
        for (int k = 1; k < n; k++) {
            double re = fft[2 * k], im = fft[2 * k + 1];
            m[k] = Math.hypot(re, im);
        }
        return m;
    }

    /** FFT dla próbek z mikrofonu (długość = potęga 2). Zwraca amplitudy n/2 prążków. */
    public static double[] fftMagnitudes(short[] samples, int n) {
        double[] re = new double[n], im = new double[n];
        for (int i = 0; i < n; i++) {
            double w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (n - 1)); // okno Hanna
            re[i] = (i < samples.length ? samples[i] : 0) / 32768.0 * w;
        }
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len;
            double wr = Math.cos(ang), wi = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double cr = 1, ci = 0;
                for (int k = 0; k < len / 2; k++) {
                    int a = i + k, b = i + k + len / 2;
                    double xr = re[b] * cr - im[b] * ci, xi = re[b] * ci + im[b] * cr;
                    re[b] = re[a] - xr; im[b] = im[a] - xi;
                    re[a] += xr; im[a] += xi;
                    double t = cr * wr - ci * wi;
                    ci = cr * wi + ci * wr;
                    cr = t;
                }
            }
        }
        double[] m = new double[n / 2];
        for (int k = 0; k < n / 2; k++) m[k] = Math.hypot(re[k], im[k]);
        return m;
    }
}
