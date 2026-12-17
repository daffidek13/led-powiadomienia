package pl.dawid.ledpowiadomienia;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.List;

/** Prosty koder animowanych GIF-ów (stała paleta 252 kolorów, pętla w nieskończoność). */
public final class GifEncoder {
    private GifEncoder() {}

    /**
     * @param frames     klatki, piksele 0xRRGGBB
     * @param delayCs    czas klatki w setnych sekundy
     */
    public static byte[] encode(List<int[]> frames, int w, int h, int delayCs) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeAscii(out, "GIF89a");
        le16(out, w);
        le16(out, h);
        out.write(0xF7); // globalna paleta 256 kolorów
        out.write(0);
        out.write(0);
        for (int i = 0; i < 256; i++) {
            int c = paletteColor(i);
            out.write((c >> 16) & 0xFF);
            out.write((c >> 8) & 0xFF);
            out.write(c & 0xFF);
        }
        // zapętlenie (NETSCAPE2.0)
        out.write(0x21);
        out.write(0xFF);
        out.write(11);
        writeAscii(out, "NETSCAPE2.0");
        out.write(3);
        out.write(1);
        le16(out, 0);
        out.write(0);

        byte[] idx = new byte[w * h];
        for (int[] f : frames) {
            out.write(0x21);
            out.write(0xF9);
            out.write(4);
            out.write(0x04); // zastąp klatkę
            le16(out, delayCs);
            out.write(0);
            out.write(0);

            out.write(0x2C);
            le16(out, 0);
            le16(out, 0);
            le16(out, w);
            le16(out, h);
            out.write(0);

            for (int i = 0; i < idx.length; i++) idx[i] = (byte) paletteIndex(f[i]);
            out.write(8);
            byte[] lzw = lzw(idx);
            for (int p = 0; p < lzw.length; p += 255) {
                int n = Math.min(255, lzw.length - p);
                out.write(n);
                out.write(lzw, p, n);
            }
            out.write(0);
        }
        out.write(0x3B);
        return out.toByteArray();
    }

    // paleta: 6 poziomów R × 7 G × 6 B
    static int paletteIndex(int rgb) {
        int r = ((rgb >> 16) & 0xFF) * 5 / 255;
        int g = ((rgb >> 8) & 0xFF) * 6 / 255;
        int b = (rgb & 0xFF) * 5 / 255;
        return r * 42 + g * 6 + b;
    }

    static int paletteColor(int i) {
        if (i >= 252) return 0;
        int r = i / 42, g = (i / 6) % 7, b = i % 6;
        return ((r * 255 / 5) << 16) | ((g * 255 / 6) << 8) | (b * 255 / 5);
    }

    /** Kompresja LZW wg specyfikacji GIF (min. rozmiar kodu 8). */
    static byte[] lzw(byte[] data) {
        final int clear = 256, eoi = 257;
        BitWriter bw = new BitWriter();
        HashMap<Integer, Integer> dict = new HashMap<>();
        int codeSize = 9;
        int next = 258;
        bw.write(clear, codeSize);
        int prefix = data[0] & 0xFF;
        for (int i = 1; i < data.length; i++) {
            int k = data[i] & 0xFF;
            int key = (prefix << 8) | k;
            Integer code = dict.get(key);
            if (code != null) {
                prefix = code;
                continue;
            }
            bw.write(prefix, codeSize);
            if (next < 4096) {
                dict.put(key, next++);
                if (next > (1 << codeSize) && codeSize < 12) codeSize++;
            } else {
                bw.write(clear, codeSize);
                dict.clear();
                next = 258;
                codeSize = 9;
            }
            prefix = k;
        }
        bw.write(prefix, codeSize);
        bw.write(eoi, codeSize);
        return bw.toBytes();
    }

    private static final class BitWriter {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private int acc, bits;

        void write(int code, int size) {
            acc |= code << bits;
            bits += size;
            while (bits >= 8) {
                out.write(acc & 0xFF);
                acc >>>= 8;
                bits -= 8;
            }
        }

        byte[] toBytes() {
            if (bits > 0) out.write(acc & 0xFF);
            acc = 0;
            bits = 0;
            return out.toByteArray();
        }
    }

    private static void le16(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
        o.write((v >> 8) & 0xFF);
    }

    private static void writeAscii(ByteArrayOutputStream o, String s) {
        for (int i = 0; i < s.length(); i++) o.write(s.charAt(i));
    }
}
