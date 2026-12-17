package pl.dawid.ledpowiadomienia;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.List;

/** Rysuje tekst na bitmapie 32 px wysokości i tnie go na kawałki 16x32 dla wyświetlacza. */
public final class TextRenderer {

    public static final class Chunks {
        public final short[][] rows;
        public final int[] colors;
        Chunks(short[][] rows, int[] colors) {
            this.rows = rows;
            this.colors = colors;
        }
    }

    /** Maksymalna liczba kawałków, żeby wszystko zmieściło się w jednym oknie (12 KB). */
    private static final int MAX_CHUNKS = 170;

    private TextRenderer() {}

    /**
     * @param segments kolejne fragmenty tekstu
     * @param colors   kolor (0xRRGGBB) każdego fragmentu
     * @param textSize rozmiar czcionki w pikselach (np. 24)
     */
    public static Chunks render(String[] segments, int[] colors, int textSize) {
        List<short[]> rows = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();

        Paint paint = new Paint();
        paint.setAntiAlias(false);
        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setTextSize(textSize);
        Paint.FontMetrics fm = paint.getFontMetrics();
        // pionowe wyśrodkowanie w 32 px
        float baseline = (32 - (fm.descent - fm.ascent)) / 2f - fm.ascent;

        for (int s = 0; s < segments.length; s++) {
            String text = segments[s];
            if (text == null || text.isEmpty()) continue;
            int width = (int) Math.ceil(paint.measureText(text)) + 4;
            int padded = ((width + IPixelProtocol.CHUNK_W - 1) / IPixelProtocol.CHUNK_W) * IPixelProtocol.CHUNK_W;
            Bitmap bmp = Bitmap.createBitmap(padded, 32, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.drawColor(Color.BLACK);
            c.drawText(text, 0, baseline, paint);

            int[] px = new int[padded * 32];
            bmp.getPixels(px, 0, padded, 0, 0, padded, 32);
            bmp.recycle();

            for (int x0 = 0; x0 < padded; x0 += IPixelProtocol.CHUNK_W) {
                if (rows.size() >= MAX_CHUNKS) break;
                short[] chunk = new short[32];
                for (int y = 0; y < 32; y++) {
                    int v = 0;
                    for (int x = 0; x < IPixelProtocol.CHUNK_W; x++) {
                        int p = px[y * padded + x0 + x];
                        int lum = (Color.red(p) + Color.green(p) + Color.blue(p)) / 3;
                        if (lum > 110) v |= 1 << (15 - x);
                    }
                    chunk[y] = (short) v;
                }
                rows.add(chunk);
                cols.add(colors[s]);
            }
        }

        if (rows.isEmpty()) {
            rows.add(new short[32]);
            cols.add(0xFFFFFF);
        }
        short[][] r = rows.toArray(new short[0][]);
        int[] cc = new int[cols.size()];
        for (int i = 0; i < cc.length; i++) cc[i] = cols.get(i);
        return new Chunks(r, cc);
    }
}
