package pl.dawid.ledpowiadomienia;

import java.util.Calendar;
import java.util.Locale;

/** Pomocnicze operacje na obrazkach 0xRRGGBB (czysta Java). */
public final class Pixels {
    private Pixels() {}

    /** Skaluje (najbliższy sąsiad) i wyśrodkowuje obraz na czarnym tle o rozmiarze dw×dh. */
    public static int[] fit(int[] src, int sw, int sh, int dw, int dh) {
        if (sw == dw && sh == dh) return src;
        int[] out = new int[dw * dh];
        double scale = Math.min((double) dw / sw, (double) dh / sh);
        int tw = Math.max(1, (int) Math.round(sw * scale)), th = Math.max(1, (int) Math.round(sh * scale));
        int ox = (dw - tw) / 2, oy = (dh - th) / 2;
        for (int y = 0; y < th; y++) {
            int sy = Math.min(sh - 1, (int) (y / scale));
            for (int x = 0; x < tw; x++) {
                int sx = Math.min(sw - 1, (int) (x / scale));
                out[(oy + y) * dw + ox + x] = src[sy * sw + sx];
            }
        }
        return out;
    }

    /** Lekkie zaokrąglenie kolorów – mniejszy plik, bez widocznej różnicy na LED-ach. */
    public static int[] posterize(int[] px) {
        int[] out = new int[px.length];
        for (int i = 0; i < px.length; i++) out[i] = px[i] & 0xF8F8F8;
        return out;
    }

    /** Podgląd trybu rytmu: 11 słupków z komendy. */
    public static int[] rhythmPreview(byte[] cmd) {
        int[] px = new int[1024];
        for (int b = 0; b < 11; b++) {
            int lvl = cmd.length > 5 + b ? cmd[5 + b] : 0;
            int h = lvl * 2;
            int x0 = Math.round(b * 32f / 11), x1 = Math.round((b + 1) * 32f / 11) - 1;
            for (int x = x0; x < Math.max(x0 + 1, x1); x++)
                for (int k = 0; k < h && k < 32; k++) px[(31 - k) * 32 + x] = EdgeFrame.heat(k / 31f);
        }
        return px;
    }

    /** Podgląd początku przewijanego tekstu (pierwsze 32 px). */
    public static int[] textPreview(short[][] rows, int[] colors) {
        int[] px = new int[1024];
        for (int c = 0; c < 2 && c < rows.length; c++) {
            for (int y = 0; y < 32; y++) {
                int v = rows[c][y] & 0xFFFF;
                for (int x = 0; x < 16; x++) if ((v >> (15 - x) & 1) != 0) px[y * 32 + c * 16 + x] = colors[c];
            }
        }
        return px;
    }

    /** Przybliżony podgląd zegara ekranu. */
    public static int[] clockPreview() {
        Calendar c = Calendar.getInstance();
        String t = String.format(Locale.US, "%d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
        String d = String.format(Locale.US, "%d.%02d", c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1);
        int[] px = new int[1024];
        WeatherScreen.drawText(px, t, (32 - WeatherScreen.textWidth(t, 1)) / 2, 10, 1, 0xFFFFFF);
        WeatherScreen.drawText(px, d, (32 - WeatherScreen.textWidth(d, 1)) / 2, 18, 1, 0x707070);
        return px;
    }
}
