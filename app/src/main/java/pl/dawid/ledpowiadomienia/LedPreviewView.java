package pl.dawid.ledpowiadomienia;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Podgląd wyświetlacza 32x32 rysowany jako kropki LED. */
public class LedPreviewView extends View {
    private int[] px;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public LedPreviewView(Context c) {
        super(c);
    }

    public void setPixels(int[] px) {
        this.px = px;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int size = MeasureSpec.getSize(w);
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onDraw(Canvas c) {
        float cell = getWidth() / 32f;
        float r = cell * 0.38f;
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                int p = px != null && px.length >= 1024 ? px[y * 32 + x] & 0xFFFFFF : 0;
                paint.setColor(p == 0 ? 0xFF1C1F26 : (0xFF000000 | p));
                c.drawCircle(x * cell + cell / 2, y * cell + cell / 2, r, paint);
            }
        }
    }
}
