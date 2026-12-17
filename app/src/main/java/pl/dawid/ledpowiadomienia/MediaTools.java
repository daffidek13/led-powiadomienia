package pl.dawid.ledpowiadomienia;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Zdjęcia i filmy z telefonu → 32x32 dla wyświetlacza. Wywoływać poza wątkiem UI. */
public final class MediaTools {
    private MediaTools() {}

    /** Maksymalny rozmiar GIF-a, który wysyłamy (ekran ma mało pamięci). */
    private static final int MAX_GIF_BYTES = 60 * 1024;

    public static int[] photo(Context ctx, Uri uri) throws Exception {
        Bitmap src;
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.Source s = ImageDecoder.createSource(ctx.getContentResolver(), uri);
            src = ImageDecoder.decodeBitmap(s, (decoder, info, source) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE); // obraca wg EXIF sam
                int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                int scale = Math.max(1, Math.min(w, h) / 256);
                decoder.setTargetSize(Math.max(1, w / scale), Math.max(1, h / scale));
            });
        } else {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 4;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                src = BitmapFactory.decodeStream(in, null, o);
            }
        }
        if (src == null) throw new IllegalStateException("nie udało się odczytać zdjęcia");
        int[] px = to32(src);
        src.recycle();
        return px;
    }

    public interface Progress { void on(String msg); }

    /** Wycinek filmu → animowany GIF 32x32. */
    public static byte[] videoGif(Context ctx, Uri uri, int startSec, int lengthSec, Progress p) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(ctx, uri);
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long durMs = d == null ? 0 : Long.parseLong(d);
            long startMs = Math.min(startSec * 1000L, Math.max(0, durMs - 1000));
            long endMs = Math.min(durMs, startMs + lengthSec * 1000L);

            int fps = 8;
            List<int[]> frames = new ArrayList<>();
            int total = (int) Math.max(1, (endMs - startMs) * fps / 1000);
            for (int i = 0; i < total; i++) {
                long tUs = (startMs + i * 1000L / fps) * 1000L;
                Bitmap b = Build.VERSION.SDK_INT >= 27
                        ? r.getScaledFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST, 96, 96)
                        : r.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST);
                if (b == null) continue;
                frames.add(to32(b));
                b.recycle();
                if (i % 8 == 0) p.on("Klatki: " + (i + 1) + "/" + total);
            }
            if (frames.isEmpty()) throw new IllegalStateException("nie udało się odczytać klatek");

            int delay = 100 / fps; // setne sekundy
            byte[] gif = GifEncoder.encode(frames, 32, 32, delay);
            // za duży? co druga klatka, dłużej każda
            while (gif.length > MAX_GIF_BYTES && frames.size() > 2) {
                List<int[]> half = new ArrayList<>();
                for (int i = 0; i < frames.size(); i += 2) half.add(frames.get(i));
                frames = half;
                delay *= 2;
                gif = GifEncoder.encode(frames, 32, 32, delay);
            }
            p.on("GIF: " + frames.size() + " klatek, " + gif.length / 1024 + " KB");
            return gif;
        } finally {
            r.release();
        }
    }

    /** Kadrowanie do kwadratu ze środka i zmniejszenie do 32x32. */
    static int[] to32(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        int side = Math.min(w, h);
        Bitmap sq = Bitmap.createBitmap(src, (w - side) / 2, (h - side) / 2, side, side);
        Bitmap small = Bitmap.createScaledBitmap(sq, 32, 32, true);
        int[] px = new int[32 * 32];
        small.getPixels(px, 0, 32, 0, 0, 32, 32);
        if (sq != src) sq.recycle();
        if (small != sq) small.recycle();
        for (int i = 0; i < px.length; i++) px[i] &= 0xFFFFFF;
        return px;
    }
}
