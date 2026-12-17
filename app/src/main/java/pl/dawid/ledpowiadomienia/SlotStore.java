package pl.dawid.ledpowiadomienia;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

/**
 * Zapis tego, co aplikacja wgrała do pamięci ekranu (slotów). Ekran nie pozwala odczytać
 * swojej pamięci, więc podgląd i opis trzymamy w telefonie.
 */
public final class SlotStore {
    public static final int SLOTS = 10;

    public static final class Slot {
        public int[] preview; // 32x32
        public String label;
    }

    private final SharedPreferences sp;

    public SlotStore(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences("slots", Context.MODE_PRIVATE);
    }

    public Slot get(int n) {
        String label = sp.getString("l" + n, null);
        if (label == null) return null;
        Slot s = new Slot();
        s.label = label;
        String data = sp.getString("p" + n, null);
        if (data != null) {
            byte[] b = Base64.decode(data, Base64.NO_WRAP);
            s.preview = new int[1024];
            for (int i = 0; i < 1024 && i * 3 + 2 < b.length; i++) {
                s.preview[i] = ((b[i * 3] & 255) << 16) | ((b[i * 3 + 1] & 255) << 8) | (b[i * 3 + 2] & 255);
            }
        }
        return s;
    }

    public void put(int n, int[] preview32, String label) {
        SharedPreferences.Editor e = sp.edit().putString("l" + n, label);
        if (preview32 != null && preview32.length >= 1024) {
            byte[] b = new byte[1024 * 3];
            for (int i = 0; i < 1024; i++) {
                int p = preview32[i];
                b[i * 3] = (byte) (p >> 16);
                b[i * 3 + 1] = (byte) (p >> 8);
                b[i * 3 + 2] = (byte) p;
            }
            e.putString("p" + n, Base64.encodeToString(b, Base64.NO_WRAP));
        } else {
            e.remove("p" + n);
        }
        e.apply();
    }

    public void remove(int n) {
        sp.edit().remove("l" + n).remove("p" + n).apply();
    }
}
