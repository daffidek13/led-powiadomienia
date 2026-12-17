package pl.dawid.ledpowiadomienia;

/**
 * Ekran "muzyka + informacje": u góry godzina, w środku ikonka pogody i temperatura,
 * na dole 11 słupków muzyki (zielony → żółty → czerwony) z opadającymi szczytami.
 * Bez słupków służy też jako karta informacyjna. Czysta Java.
 */
public final class EdgeFrame {
    private EdgeFrame() {}

    public static final int BAR_MAX = 7;

    /**
     * @param levels  11 poziomów 0..15 albo null (karta bez muzyki)
     * @param peaks   wysokości szczytów 0..BAR_MAX albo null
     * @param time    np. "14:32"
     * @param w       pogoda albo null
     * @param date    np. "17.12" (pokazywana, gdy nie ma pogody lub słupków)
     */
    public static int[] render(int[] levels, int[] peaks, String time, WeatherService.Weather w, String date) {
        int[] px = new int[32 * 32];

        if (time != null) WeatherScreen.drawText(px, time, center(time), 2, 1, 0xFFFFFF);

        if (w != null) {
            int[] icon = new int[32 * 32];
            WeatherScreen.drawIcon(icon, w.code, w.day);
            // ikonka 16x16 przesunięta w dół, pod godzinę
            for (int y = 0; y < 16; y++)
                for (int x = 0; x < 16; x++) {
                    int c = icon[y * 32 + x];
                    if (c != 0) set(px, x + 1, y + 8, c);
                }
            long t = Math.round(w.temp);
            String s = t + "°";
            int c = t <= 0 ? 0x7FD8FF : (t >= 25 ? 0xFF7A00 : 0xFFC800);
            WeatherScreen.drawText(px, s, 18 + (13 - WeatherScreen.textWidth(s, 1)) / 2, 12, 1, c);
            if (levels == null && date != null) {
                WeatherScreen.drawText(px, date, center(date), 25, 1, 0x707070);
            }
        } else if (date != null) {
            WeatherScreen.drawText(px, date, center(date), levels == null ? 12 : 12, 1, 0x707070);
        }

        if (levels != null) {
            for (int b = 0; b < 11; b++) {
                int x = b * 3;
                int h = Math.round(levels[b] * BAR_MAX / 15f);
                for (int k = 0; k < h; k++) {
                    int c = heat(k / (float) (BAR_MAX - 1));
                    set(px, x, 31 - k, c);
                    set(px, x + 1, 31 - k, c);
                }
                if (peaks != null && peaks[b] > 0) {
                    int y = 31 - Math.min(BAR_MAX, peaks[b]);
                    set(px, x, y, 0xC8C8C8);
                    set(px, x + 1, y, 0xC8C8C8);
                }
            }
        }
        return px;
    }

    private static int center(String s) {
        return (32 - WeatherScreen.textWidth(s, 1)) / 2;
    }

    /** 0 = zielony, 0.5 = żółty, 1 = czerwony. */
    public static int heat(float t) {
        t = Math.max(0, Math.min(1, t));
        int r = t < 0.5f ? Math.round(510 * t) : 255;
        int g = t < 0.5f ? 220 : Math.round(220 * (1 - t) * 2);
        return (Math.min(255, r) << 16) | (Math.max(0, g) << 8) | 40;
    }

    private static void set(int[] px, int x, int y, int c) {
        if (x >= 0 && x < 32 && y >= 0 && y < 32) px[y * 32 + x] = c;
    }
}
