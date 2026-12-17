package pl.dawid.ledpowiadomienia;

/**
 * Rysuje ekran pogody 32x32 piksel po pikselu (czysta Java, bez Androida).
 * Góra: ikonka + max/min dnia, dół: aktualna temperatura dużymi cyframi.
 */
public final class WeatherScreen {
    private WeatherScreen() {}

    public static final int W = 32, H = 32;

    private static final int YELLOW = 0xFFC800, ORANGE = 0xFF7A00, WHITE = 0xFFFFFF,
            GRAY = 0x8C8C8C, DARK = 0x505050, BLUE = 0x2E7BFF, CYAN = 0x7FD8FF, MOON = 0xFFE9A0;

    // ---------------------------------------------------------------- czcionka 3x5

    private static final String GLYPHS = "0123456789-°% :.";
    private static final String[][] FONT = {
            {"###", "#.#", "#.#", "#.#", "###"}, // 0
            {".#.", "##.", ".#.", ".#.", "###"}, // 1
            {"###", "..#", "###", "#..", "###"}, // 2
            {"###", "..#", "###", "..#", "###"}, // 3
            {"#.#", "#.#", "###", "..#", "..#"}, // 4
            {"###", "#..", "###", "..#", "###"}, // 5
            {"###", "#..", "###", "#.#", "###"}, // 6
            {"###", "..#", ".#.", ".#.", ".#."}, // 7
            {"###", "#.#", "###", "#.#", "###"}, // 8
            {"###", "#.#", "###", "..#", "###"}, // 9
            {"...", "...", "###", "...", "..."}, // -
            {"##.", "##.", "...", "...", "..."}, // °
            {"#.#", "..#", ".#.", "#..", "#.#"}, // %
            {"...", "...", "...", "...", "..."}, // spacja
            {"...", "#..", "...", "#..", "..."}, // :
            {"...", "...", "...", "...", "#.."}, // .
    };

    /** Szerokość tekstu w pikselach dla danej skali. */
    public static int textWidth(String s, int scale) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) w += glyphWidth(s.charAt(i)) * scale + scale;
        return Math.max(0, w - scale);
    }

    private static int glyphWidth(char c) {
        if (c == '°') return 2;
        if (c == ':' || c == '.') return 1;
        return 3;
    }

    public static void drawText(int[] px, String s, int x, int y, int scale, int color) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int gi = GLYPHS.indexOf(c);
            if (gi < 0) gi = GLYPHS.indexOf(' ');
            String[] g = FONT[gi];
            int gw = glyphWidth(c);
            for (int gy = 0; gy < 5; gy++)
                for (int gx = 0; gx < gw; gx++)
                    if (g[gy].charAt(gx) == '#') fill(px, x + gx * scale, y + gy * scale, scale, scale, color);
            x += gw * scale + scale;
        }
    }

    // ---------------------------------------------------------------- ikonki

    private static final String[] SUN = {
            "................",
            ".......#........",
            "..#....#....#...",
            "...#.......#....",
            "......###.......",
            ".....#####......",
            "....#######.....",
            ".##.#######.##..",
            "....#######.....",
            ".....#####......",
            "......###.......",
            "...#.......#....",
            "..#....#....#...",
            ".......#........",
    };

    private static final String[] SMALL_SUN = {
            "..#..#..",
            "#..##..#",
            "..####..",
            ".######.",
            ".######.",
            "..####..",
            "#..##..#",
            "..#..#..",
    };

    private static final String[] MOON_ICON = {
            "................",
            "......####......",
            "....###.........",
            "...###..........",
            "..###...........",
            "..###...........",
            "..###...........",
            "..####..........",
            "..#####.........",
            "...######...##..",
            "....#########...",
            "......#####.....",
    };

    private static final String[] CLOUD = {
            "......####.....",
            ".....######....",
            "..##########...",
            ".############..",
            "###############",
            "###############",
            ".#############.",
    };

    /** Kod pogody WMO (Open-Meteo) → rysunek ikony 16x16 w lewym górnym rogu. */
    public static void drawIcon(int[] px, int code, boolean day) {
        if (code == 0) {
            if (day) drawPattern(px, SUN, 0, 1, YELLOW);
            else drawPattern(px, MOON_ICON, 1, 2, MOON);
        } else if (code == 1 || code == 2) {
            if (day) drawPattern(px, SMALL_SUN, 7, 1, YELLOW);
            else drawPattern(px, new String[]{"..###", ".##..", ".##..", "..###"}, 9, 2, MOON);
            drawPattern(px, CLOUD, 0, 6, WHITE);
            shade(px, 0, 12, 16, GRAY);
        } else if (code == 3) {
            drawPattern(px, CLOUD, 1, 1, GRAY);
            drawPattern(px, CLOUD, 0, 5, WHITE);
            shade(px, 0, 11, 16, GRAY);
        } else if (code == 45 || code == 48) {
            for (int r = 0; r < 5; r++) {
                int y = 3 + r * 3;
                int off = (r % 2) * 2;
                fill(px, 1 + off, y, 12, 1, r % 2 == 0 ? WHITE : GRAY);
            }
        } else if (code >= 95) {
            drawPattern(px, CLOUD, 0, 1, DARK);
            drawPattern(px, new String[]{"..###", ".###.", "####.", "..##.", ".##..", ".#...", "#...."}, 6, 8, YELLOW);
        } else if ((code >= 71 && code <= 77) || code == 85 || code == 86) {
            drawPattern(px, CLOUD, 0, 1, GRAY);
            int[][] flakes = {{2, 10}, {7, 11}, {12, 10}, {4, 13}, {10, 14}, {1, 15}, {13, 15}};
            for (int[] f : flakes) set(px, f[0], f[1], WHITE);
        } else if (code >= 51) {
            drawPattern(px, CLOUD, 0, 1, GRAY);
            int drops = code >= 63 && code != 80 ? 5 : 3; // mocniejszy deszcz = więcej kropel
            for (int i = 0; i < drops; i++) {
                int x = 2 + i * (drops == 5 ? 3 : 4);
                fill(px, x, 10 + (i % 2), 1, 2, CYAN);
                fill(px, x - 1, 13 + (i % 2), 1, 2, BLUE);
            }
        } else {
            drawPattern(px, CLOUD, 0, 5, GRAY);
        }
    }

    // ---------------------------------------------------------------- ekran

    /**
     * @param temp    aktualna temperatura
     * @param max     maks. dzisiaj
     * @param min     min. dzisiaj
     * @param rainPct szansa opadów w %, -1 gdy brak
     */
    public static int[] render(double temp, double max, double min, int code, boolean day, int rainPct) {
        int[] px = new int[W * H];
        drawIcon(px, code, day);

        // prawa kolumna: max (pomarańczowy) i min (niebieski)
        String sMax = Math.round(max) + "°";
        String sMin = Math.round(min) + "°";
        drawText(px, sMax, 31 - textWidth(sMax, 1) + 1, 2, 1, ORANGE);
        drawText(px, sMin, 31 - textWidth(sMin, 1) + 1, 9, 1, CYAN);

        // duża aktualna temperatura
        long t = Math.round(temp);
        String sT = t + "°";
        int scale = textWidth(sT, 2) <= 32 ? 2 : 1;
        int x = (32 - textWidth(sT, scale)) / 2;
        int y = scale == 2 ? 19 : 22;
        drawText(px, sT, x, y, scale, t <= 0 ? CYAN : (t >= 25 ? ORANGE : WHITE));

        // pasek szansy opadów na samym dole
        if (rainPct > 0) {
            int len = Math.max(1, Math.round(rainPct * 32 / 100f));
            fill(px, 0, 31, len, 1, BLUE);
        }
        return px;
    }

    // ---------------------------------------------------------------- pomocnicze

    private static void drawPattern(int[] px, String[] pat, int ox, int oy, int color) {
        for (int y = 0; y < pat.length; y++)
            for (int x = 0; x < pat[y].length(); x++)
                if (pat[y].charAt(x) == '#') set(px, ox + x, oy + y, color);
    }

    /** Przyciemnia dolny wiersz chmury, żeby miała objętość. */
    private static void shade(int[] px, int x0, int y, int w, int color) {
        for (int x = x0; x < x0 + w; x++) if (get(px, x, y) == WHITE) set(px, x, y, color);
    }

    private static void fill(int[] px, int x, int y, int w, int h, int color) {
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) set(px, x + i, y + j, color);
    }

    private static void set(int[] px, int x, int y, int c) {
        if (x >= 0 && x < W && y >= 0 && y < H) px[y * W + x] = c;
    }

    private static int get(int[] px, int x, int y) {
        return (x >= 0 && x < W && y >= 0 && y < H) ? px[y * W + x] : 0;
    }
}
