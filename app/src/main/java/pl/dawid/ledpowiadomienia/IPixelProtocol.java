package pl.dawid.ledpowiadomienia;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

/**
 * Protokół BLE wyświetlaczy "iPixel Color" (np. LED pixel scherm z Action).
 * Odtworzony na podstawie otwartej biblioteki pypixelcolor (github.com/lucagoc/pypixelcolor).
 * Czysta Java – bez zależności od Androida, żeby dało się to testować na PC.
 */
public final class IPixelProtocol {

    public static final String SERVICE_HINT = "0000fa00-0000-1000-8000-00805f9b34fb";
    public static final String WRITE_UUID = "0000fa02-0000-1000-8000-00805f9b34fb";
    public static final String NOTIFY_UUID = "0000fa03-0000-1000-8000-00805f9b34fb";
    public static final String CCCD_UUID = "00002902-0000-1000-8000-00805f9b34fb";

    public static final int ANIM_STATIC = 0;
    public static final int ANIM_SCROLL_LEFT = 1;

    /** Szerokość jednego kawałka tekstu przy wysokości 32 px. */
    public static final int CHUNK_W = 16;
    public static final int CHUNK_H = 32;
    /** Limit danych w jednym "oknie" transmisji. */
    public static final int WINDOW_SIZE = 12 * 1024;

    private IPixelProtocol() {}

    /** Pobranie informacji o urządzeniu; przy okazji ustawia godzinę. */
    public static byte[] deviceInfo(int hour, int minute, int second) {
        return new byte[]{8, 0, 1, (byte) 0x80, (byte) hour, (byte) minute, (byte) second, 0};
    }

    public static byte[] brightness(int level) {
        level = Math.max(0, Math.min(100, level));
        return new byte[]{5, 0, 4, (byte) 0x80, (byte) level};
    }

    public static byte[] power(boolean on) {
        return new byte[]{5, 0, 7, 1, (byte) (on ? 1 : 0)};
    }

    /** dayOfWeek: 1 = poniedziałek ... 7 = niedziela. */
    public static byte[] clockMode(int style, boolean format24, boolean showDate,
                                   int year, int month, int day, int dayOfWeek) {
        return new byte[]{11, 0, 6, 1,
                (byte) style, (byte) (format24 ? 1 : 0), (byte) (showDate ? 1 : 0),
                (byte) (year % 100), (byte) month, (byte) day, (byte) dayOfWeek};
    }

    /**
     * Koduje tekst przygotowany jako kawałki 16x32 px.
     *
     * @param rows   rows[i][y] = 16 bitów wiersza y kawałka i; bit 15 = lewy piksel (x=0)
     * @param colors kolor RGB (0xRRGGBB) każdego kawałka
     * @return gotowe wiadomości ("okna"), każdą trzeba wysłać w paczkach po (MTU-3) bajtów
     *         i po każdej poczekać na potwierdzenie z charakterystyki NOTIFY
     */
    public static List<byte[]> textWindows(short[][] rows, int[] colors, int animation,
                                           int speed, int defaultColor, int saveSlot) {
        int n = rows.length;
        if (n < 1 || n > 255) throw new IllegalArgumentException("Liczba kawałków 1..255, jest " + n);

        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        payload.write(n);
        // 13 bajtów właściwości
        payload.write(0x00);
        payload.write(0x01);
        payload.write(0x01);
        payload.write(animation & 0xFF);
        payload.write(Math.max(0, Math.min(100, speed)));
        payload.write(0); // tryb tęczy wyłączony
        writeRgb(payload, defaultColor);
        payload.write(0); // brak koloru tła
        payload.write(0);
        payload.write(0);
        payload.write(0);

        for (int i = 0; i < n; i++) {
            // opcode = (is_32 << 1) | is_wide  ->  wysokość 32, szerokość 16 = 0b10
            payload.write(0x02);
            writeRgb(payload, colors[i]);
            for (int y = 0; y < CHUNK_H; y++) {
                int v = rows[i][y] & 0xFFFF;
                payload.write(reverseBits((v >> 8) & 0xFF));
                payload.write(reverseBits(v & 0xFF));
            }
        }
        return frameWindows(payload.toByteArray(), 0x00, 0x01, 0x00, saveSlot);
    }

    /** Pokazuje zawartość zapisanego slotu (pusty slot = ekran przełącza zapisane po kolei). */
    public static byte[] showSlot(int n) {
        return new byte[]{7, 0, 8, (byte) 0x80, 1, 0, (byte) n};
    }

    /** Usuwa slot. */
    public static byte[] deleteSlot(int n) {
        return new byte[]{7, 0, 2, 1, 1, 0, (byte) n};
    }

    /** Animacja GIF w rozmiarze ekranu – ekran odtwarza ją sam, w pętli. */
    public static List<byte[]> gifWindows(byte[] gif, int saveSlot) {
        return frameWindows(gif, 0x03, 0x00, 0x02, saveSlot);
    }

    /**
     * Tryb rytmu (wizualizer): 11 słupków, poziom 0..15, styl 0..4.
     * Ekran nie odsyła potwierdzenia na tę komendę.
     */
    public static byte[] rhythm(int style, int[] levels) {
        byte[] b = new byte[16];
        b[0] = 16;
        b[1] = 0;
        b[2] = 1;
        b[3] = 2;
        b[4] = (byte) Math.max(0, Math.min(4, style));
        for (int i = 0; i < 11; i++) {
            int v = i < levels.length ? levels[i] : 0;
            b[5 + i] = (byte) Math.max(0, Math.min(15, v));
        }
        return b;
    }

    /** Obrazek PNG (RGB, w rozmiarze ekranu). */
    public static List<byte[]> imageWindows(byte[] png, int saveSlot) {
        return frameWindows(png, 0x02, 0x00, 0x00, saveSlot);
    }

    /** Dzieli dane na okna 12 KB z nagłówkiem, rozmiarem i CRC32. */
    static List<byte[]> frameWindows(byte[] data, int type0, int type1, int tailFlag, int saveSlot) {
        CRC32 crc = new CRC32();
        crc.update(data);
        long crcVal = crc.getValue();

        List<byte[]> windows = new ArrayList<>();
        int pos = 0;
        int index = 0;
        while (pos < data.length) {
            int end = Math.min(pos + WINDOW_SIZE, data.length);
            ByteArrayOutputStream frame = new ByteArrayOutputStream();
            frame.write(type0);
            frame.write(type1);
            frame.write(index == 0 ? 0x00 : 0x02);
            writeLe32(frame, data.length);
            writeLe32(frame, crcVal);
            frame.write(tailFlag);
            frame.write(saveSlot & 0xFF);
            frame.write(data, pos, end - pos);
            byte[] f = frame.toByteArray();

            int total = f.length + 2;
            byte[] msg = new byte[total];
            msg[0] = (byte) (total & 0xFF);
            msg[1] = (byte) ((total >> 8) & 0xFF);
            System.arraycopy(f, 0, msg, 2, f.length);
            windows.add(msg);

            pos = end;
            index++;
        }
        return windows;
    }

    /** Czy powiadomienie z urządzenia jest potwierdzeniem (ACK) okna. */
    public static boolean isAck(byte[] data) {
        return data != null && data.length >= 5 && data[0] == 0x05
                && (data[4] == 0 || data[4] == 1 || data[4] == 3);
    }

    private static void writeRgb(ByteArrayOutputStream out, int rgb) {
        out.write((rgb >> 16) & 0xFF);
        out.write((rgb >> 8) & 0xFF);
        out.write(rgb & 0xFF);
    }

    private static void writeLe32(ByteArrayOutputStream out, long v) {
        out.write((int) (v & 0xFF));
        out.write((int) ((v >> 8) & 0xFF));
        out.write((int) ((v >> 16) & 0xFF));
        out.write((int) ((v >> 24) & 0xFF));
    }

    static int reverseBits(int b) {
        int r = 0;
        for (int i = 0; i < 8; i++) {
            if (((b >> i) & 1) != 0) r |= 1 << (7 - i);
        }
        return r;
    }
}
