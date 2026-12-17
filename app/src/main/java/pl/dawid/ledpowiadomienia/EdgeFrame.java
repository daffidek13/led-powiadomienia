package pl.dawid.ledpowiadomienia;

/**
 * Klatka "wizualizera na ramce": słupki muzyki wzdłuż krawędzi, w środku godzina,
 * temperatura i data. Czysta Java – rysowane w telefonie i wysyłane jako obrazek.
 */
public final class EdgeFrame {
    private EdgeFrame() {}

    /**
     * @param levels 11 poziomów 0..15
     * @param time   np. "14:32"
     * @param temp   temperatura albo null
     * @param date   np. "17.12"
     */
    public static int[] render(int[] levels, String time, Double temp, String date) {
        int[] px = new int[32 * 32];

        // dół: 11 słupków, do 4 px wysokości; góra: lustrzane odbicie, słabsze
        for (int b = 0; b < 11; b++) {
            int x0 = Math.round(b * 32f / 11), x1 = Math.round((b + 1) * 32f / 11) - 1;
            int h = Math.round(levels[b] * 4f / 15);
            int color = hue(b / 11f);
            for (int x = x0; x < x1 || (x == x0 && x1 <= x0); x++) {
                for (int k = 0; k < h; k++) {
                    set(px, x, 31 - k, color);
                    if (k < h - 1) set(px, 31 - x, k, dim(color, 0.6f)); // góra (odwrócona kolejność)
                }
            }
        }

        // boki: bas po lewej, wysokie tony po prawej – rosną od dołu
        int bass = Math.max(levels[0], levels[1]);
        int treble = Math.max(levels[8], Math.max(levels[9], levels[10]));
        int lh = Math.round(bass * 24f / 15), rh = Math.round(treble * 24f / 15);
        for (int k = 0; k < lh; k++) {
            set(px, 0, 27 - k, hue(0.0f + k / 80f));
            if (bass >= 12) set(px, 1, 27 - k, dim(hue(k / 80f), 0.5f));
        }
        for (int k = 0; k < rh; k++) {
            set(px, 31, 27 - k, hue(0.75f - k / 80f));
            if (treble >= 12) set(px, 30, 27 - k, dim(hue(0.75f - k / 80f), 0.5f));
        }

        // środek
        if (time != null) {
            WeatherScreen.drawText(px, time, center(time), 8, 1, 0xFFFFFF);
        }
        if (temp != null) {
            long t = Math.round(temp);
            String s = t + "°";
            int c = t <= 0 ? 0x7FD8FF : (t >= 25 ? 0xFF7A00 : 0xFFC800);
            WeatherScreen.drawText(px, s, center(s), 15, 1, c);
        }
        if (date != null) {
            WeatherScreen.drawText(px, date, center(date), 21, 1, 0x707070);
        }
        return px;
    }

    private static int center(String s) {
        return (32 - WeatherScreen.textWidth(s, 1)) / 2;
    }

    /** Kolor z koła barw (0..1), pełne nasycenie. */
    static int hue(float h) {
        h = h - (float) Math.floor(h);
        float r = Math.abs(h * 6 - 3) - 1, g = 2 - Math.abs(h * 6 - 2), b = 2 - Math.abs(h * 6 - 4);
        return (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static int clamp(float v) {
        return Math.round(Math.max(0, Math.min(1, v)) * 255);
    }

    private static int dim(int c, float f) {
        int r = Math.round(((c >> 16) & 255) * f), g = Math.round(((c >> 8) & 255) * f), b = Math.round((c & 255) * f);
        return (r << 16) | (g << 8) | b;
    }

    private static void set(int[] px, int x, int y, int c) {
        if (x >= 0 && x < 32 && y >= 0 && y < 32) px[y * 32 + x] = c;
    }
}
