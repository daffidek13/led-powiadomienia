package pl.dawid.ledpowiadomienia;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Gorący Strzał z x-kom.pl. Strona jest wczytywana w ukrytej przeglądarce (WebView) w telefonie,
 * a dane wyciągane z widocznego tekstu sekcji „Gorący strzał”. Zmienia się o 10:00 i 22:00,
 * więc pobieramy ją tylko po tych godzinach.
 */
public final class HotShot {

    public String name;
    public double price, oldPrice;
    public int left = -1;
    public String imageUrl;
    public int[] thumb; // 32x32
    public long fetchedAt;

    public interface Callback { void done(HotShot h); }

    // ------------------------------------------------------------ harmonogram

    /** Ostatnia zmiana promocji (10:00 lub 22:00) przed chwilą obecną. */
    public static long lastChange(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int h = c.get(Calendar.HOUR_OF_DAY);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (h >= 22) c.set(Calendar.HOUR_OF_DAY, 22);
        else if (h >= 10) c.set(Calendar.HOUR_OF_DAY, 10);
        else {
            c.add(Calendar.DAY_OF_YEAR, -1);
            c.set(Calendar.HOUR_OF_DAY, 22);
        }
        return c.getTimeInMillis();
    }

    /** Godzina końca bieżącej promocji: "22:00" albo "10:00". */
    public static String endsAt(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int h = c.get(Calendar.HOUR_OF_DAY);
        return (h >= 10 && h < 22) ? "22:00" : "10:00";
    }

    /** Czy trzeba pobrać nowe dane (po 10:00 / 22:00, z 2-minutowym zapasem). */
    public static boolean stale(HotShot h, long now) {
        long change = lastChange(now) + 2 * 60_000L;
        if (now < change) return false;
        return h == null || h.fetchedAt < change;
    }

    public String displayText() {
        StringBuilder sb = new StringBuilder();
        sb.append(name).append(" – ").append(fmt(price)).append(" zł");
        if (oldPrice > price && oldPrice > 0) {
            int pct = (int) Math.round((oldPrice - price) * 100 / oldPrice);
            sb.append(" (−").append(pct).append("%, było ").append(fmt(oldPrice)).append(")");
        }
        if (left >= 0) sb.append(" • zostało ").append(left).append(" szt.");
        sb.append(" • do ").append(endsAt(System.currentTimeMillis()));
        return sb.toString();
    }

    private static String fmt(double v) {
        long r = Math.round(v);
        if (Math.abs(v - r) < 0.005) return String.format(Locale.US, "%,d", r).replace(',', ' ');
        return String.format(Locale.US, "%,.2f", v).replace(',', ' ').replace('.', ',');
    }

    // ------------------------------------------------------------ pobieranie

    /**
     * Krok 1 (strona główna): szukamy napisu dokładnie „Gorący strzał” (poza menu),
     * idziemy w górę do kontenera, który ma cenę i link do produktu.
     */
    private static final String JS_HOME =
            "(function(){"
            + "var re=/^\\s*gor[aą]cy\\s*strza[lł]\\s*$/i,pr=/\\d[\\d\\s\\u00a0]*,\\d{2}\\s*z[lł]/gi;"
            + "var w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT),n,heads=[];"
            + "while(n=w.nextNode()){if(re.test(n.nodeValue))heads.push(n.parentElement);}"
            + "var out=[];"
            + "heads.forEach(function(h){"
            + " if(h.closest('nav,header,footer,[role=navigation]'))return;"
            + " var e=h;for(var k=0;k<10&&e;k++){var t=e.innerText||'';var p=(t.match(pr)||[]).length;"
            + "  var a=e.querySelector('a[href*=\"/p/\"]');"
            + "  if(p>=1&&a){var img=e.querySelector('img');"
            + "   out.push({text:t.substring(0,800),href:a.href,alt:img?img.alt:null});break;}"
            + "  e=e.parentElement;}"
            + "});"
            + "return JSON.stringify({heads:heads.length,found:out,title:document.title});"
            + "})()";

    /** Krok 2 (strona produktu): nazwa i zdjęcie z metadanych strony. */
    private static final String JS_PRODUCT =
            "(function(){function m(p){var e=document.querySelector('meta[property=\"'+p+'\"]');return e?e.content:null;}"
            + "var h1=document.querySelector('h1');"
            + "return JSON.stringify({h1:h1?h1.innerText:null,ogTitle:m('og:title'),ogImage:m('og:image'),"
            + " price:m('product:price:amount')});})()";

    /** Musi być wywołane w wątku głównym. Wynik (albo null) trafia do callbacku w wątku głównym. */
    @SuppressLint("SetJavaScriptEnabled")
    public static void fetch(Context ctx, Callback cb) {
        final Handler main = new Handler(Looper.getMainLooper());
        final WebView wv = new WebView(ctx.getApplicationContext());
        final boolean[] finished = {false};
        final int[] step = {0};
        final HotShot[] result = {null};
        wv.getSettings().setJavaScriptEnabled(true);
        wv.getSettings().setDomStorageEnabled(true);

        final Runnable finish = () -> {
            if (finished[0]) return;
            finished[0] = true;
            wv.destroy();
            HotShot h = result[0];
            if (h == null) {
                cb.done(null);
                return;
            }
            new Thread(() -> {
                h.thumb = downloadThumb(h.imageUrl);
                main.post(() -> cb.done(h));
            }).start();
        };
        final Runnable timeout = () -> {
            if (!finished[0]) AppLog.i("Gorący Strzał: strona nie odpowiedziała na czas.");
            finish.run();
        };
        main.postDelayed(timeout, 60_000);

        wv.setWebViewClient(new WebViewClient() {
            int handledStep = -1;

            @Override
            public void onPageFinished(WebView view, String url) {
                if (finished[0] || handledStep == step[0]) return;
                handledStep = step[0];
                if (step[0] == 0) {
                    main.postDelayed(() -> view.evaluateJavascript(JS_HOME, value -> {
                        HotShot h = parseHome(value);
                        if (h == null) {
                            main.removeCallbacks(timeout);
                            finish.run();
                            return;
                        }
                        result[0] = h;
                        if (h.productUrl != null) {
                            step[0] = 1;
                            view.loadUrl(h.productUrl);
                        } else {
                            main.removeCallbacks(timeout);
                            finish.run();
                        }
                    }), 6000);
                } else {
                    main.postDelayed(() -> view.evaluateJavascript(JS_PRODUCT, value -> {
                        applyProduct(result[0], value);
                        main.removeCallbacks(timeout);
                        finish.run();
                    }), 3000);
                }
            }
        });
        wv.loadUrl("https://www.x-kom.pl/");
    }

    public String productUrl;

    static HotShot parseHome(String jsResult) {
        try {
            JSONObject j = unwrap(jsResult);
            org.json.JSONArray found = j.optJSONArray("found");
            if (found == null || found.length() == 0) {
                AppLog.i("Gorący Strzał: nie znalazłem sekcji (nagłówków: " + j.optInt("heads")
                        + ", strona: " + j.optString("title") + ").");
                return null;
            }
            JSONObject f = found.getJSONObject(0);
            String text = f.optString("text", "");
            AppLog.i("Gorący Strzał – tekst sekcji: " + shorten(text));
            HotShot h = parseText(text, f.optString("alt", ""));
            if (h == null) return null;
            String href = f.optString("href", "");
            h.productUrl = href.isEmpty() || href.equals("null") ? null : href;
            return h;
        } catch (Exception e) {
            AppLog.i("Gorący Strzał: błąd odczytu " + e.getMessage());
            return null;
        }
    }

    static void applyProduct(HotShot h, String jsResult) {
        if (h == null) return;
        try {
            JSONObject j = unwrap(jsResult);
            String name = j.optString("h1", "");
            if (name.isEmpty() || name.equals("null")) name = j.optString("ogTitle", "");
            if (!name.isEmpty() && !name.equals("null")) {
                name = name.replaceAll("\\s*[-|–]\\s*(Sklep )?x-kom.*$", "").trim();
                h.name = name.length() > 70 ? name.substring(0, 70) + "…" : name;
            }
            try {
                double p = Double.parseDouble(j.optString("price", "x").replace(',', '.'));
                if (p > 0 && (h.oldPrice == 0 || p < h.oldPrice)) h.price = p;
            } catch (NumberFormatException ignored) {
            }
            String img = j.optString("ogImage", "");
            if (!img.isEmpty() && !img.equals("null")) h.imageUrl = img;
            AppLog.i("Gorący Strzał: " + h.name + " – " + Math.round(h.price) + " zł");
        } catch (Exception e) {
            AppLog.i("Gorący Strzał: strona produktu nieczytelna (" + e.getMessage() + ")");
        }
    }

    private static JSONObject unwrap(String jsResult) throws Exception {
        // evaluateJavascript zwraca napis w cudzysłowie – najpierw go odpakowujemy
        Object o = new JSONTokener(jsResult).nextValue();
        return new JSONObject(o instanceof String ? (String) o : String.valueOf(o));
    }

    private static final Pattern PRICE = Pattern.compile("(\\d[\\d \\u00a0]*,\\d{2})\\s*z[lł]", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEFT = Pattern.compile("(?:pozosta\\w*|zosta\\w*)\\D{0,15}(\\d+)", Pattern.CASE_INSENSITIVE);

    static HotShot parseText(String text, String alt) {
        try {
            HotShot h = new HotShot();

            Matcher m = PRICE.matcher(text);
            java.util.List<Double> vals = new java.util.ArrayList<>();
            while (m.find()) {
                vals.add(Double.parseDouble(m.group(1).replaceAll("[ \\u00a0]", "").replace(',', '.')));
            }
            if (vals.isEmpty()) {
                AppLog.i("Gorący Strzał: nie znalazłem ceny. Tekst: " + shorten(text));
                return null;
            }
            double max = java.util.Collections.max(vals), min = java.util.Collections.min(vals);
            h.price = min;
            h.oldPrice = vals.size() > 1 ? max : 0;
            // jeśli wśród cen jest kwota oszczędności (stara = nowa + oszczędność), bierzemy właściwą nową cenę
            for (double x : vals)
                for (double y : vals)
                    if (x != y && x < max && y < max && Math.abs(x + y - max) < 1.0) h.price = Math.max(x, y);

            Matcher l = LEFT.matcher(text);
            if (l.find()) h.left = Integer.parseInt(l.group(1));

            if (alt != null && alt.length() >= 6 && !alt.equals("null")) {
                h.name = alt.trim();
            } else {
                String bestLine = "";
                for (String line : text.split("\\n")) {
                    String t = line.trim();
                    if (t.isEmpty() || t.matches(".*\\d,\\d{2}.*") || t.toLowerCase(Locale.ROOT).matches(".*(gor[aą]cy|zosta|pozosta|sprzeda|oferta|%|szt\\.|kup|dodaj).*")) continue;
                    if (t.length() > bestLine.length()) bestLine = t;
                }
                h.name = bestLine.isEmpty() ? "Gorący Strzał" : bestLine;
            }
            if (h.name.length() > 70) h.name = h.name.substring(0, 70) + "…";
            h.fetchedAt = System.currentTimeMillis();
            return h;
        } catch (Exception e) {
            AppLog.i("Gorący Strzał: błąd odczytu " + e.getMessage());
            return null;
        }
    }

    /** Miniaturka produktu 32x32; białe tło zamieniamy na czarne (na LED-ach wygląda lepiej). */
    static int[] downloadThumb(String url) {
        if (url == null) return null;
        if (url.startsWith("//")) url = "https:" + url;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            Bitmap b;
            try (InputStream in = c.getInputStream()) {
                b = BitmapFactory.decodeStream(in);
            } finally {
                c.disconnect();
            }
            if (b == null) return null;
            // kadr: produkt zwykle jest na środku białego kwadratu
            int[] px = MediaTools.to32(b);
            b.recycle();
            for (int i = 0; i < px.length; i++) {
                int p = px[i];
                int r = (p >> 16) & 255, g = (p >> 8) & 255, bl = p & 255;
                if (r > 225 && g > 225 && bl > 225) px[i] = 0;
            }
            return px;
        } catch (Exception e) {
            AppLog.i("Gorący Strzał: brak miniaturki (" + e.getMessage() + ")");
            return null;
        }
    }

    private static String shorten(String s) {
        s = s.replace('\n', ' ');
        return s.length() > 150 ? s.substring(0, 150) + "…" : s;
    }
}
