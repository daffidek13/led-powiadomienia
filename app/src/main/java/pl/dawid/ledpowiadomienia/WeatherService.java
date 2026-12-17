package pl.dawid.ledpowiadomienia;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Pogoda z Open-Meteo (darmowe, bez klucza). Wywoływać poza wątkiem UI. */
public final class WeatherService {

    public static final class Weather {
        public double temp, max, min;
        public int code, rainPct;
        public boolean day;
        public long fetchedAt;
    }

    public static final class Place {
        public String name;
        public double lat, lon;
    }

    private WeatherService() {}

    public static Weather fetch(double lat, double lon) throws Exception {
        String url = String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                        + "&current=temperature_2m,weather_code,is_day"
                        + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                        + "&timezone=auto&forecast_days=1", lat, lon);
        JSONObject j = new JSONObject(get(url));
        JSONObject cur = j.getJSONObject("current");
        JSONObject daily = j.getJSONObject("daily");
        Weather w = new Weather();
        w.temp = cur.getDouble("temperature_2m");
        w.code = cur.getInt("weather_code");
        w.day = cur.optInt("is_day", 1) == 1;
        w.max = daily.getJSONArray("temperature_2m_max").getDouble(0);
        w.min = daily.getJSONArray("temperature_2m_min").getDouble(0);
        JSONArray rain = daily.optJSONArray("precipitation_probability_max");
        w.rainPct = rain != null && !rain.isNull(0) ? rain.getInt(0) : -1;
        w.fetchedAt = System.currentTimeMillis();
        return w;
    }

    /** Wyszukuje miejscowość po nazwie. Zwraca null, gdy nic nie znaleziono. */
    public static Place geocode(String name) throws Exception {
        String url = "https://geocoding-api.open-meteo.com/v1/search?count=1&language=pl&name="
                + URLEncoder.encode(name.trim(), "UTF-8");
        JSONObject j = new JSONObject(get(url));
        JSONArray res = j.optJSONArray("results");
        if (res == null || res.length() == 0) return null;
        JSONObject r = res.getJSONObject(0);
        Place p = new Place();
        p.name = r.getString("name");
        p.lat = r.getDouble("latitude");
        p.lon = r.getDouble("longitude");
        return p;
    }

    /** Krótki opis po polsku do dziennika. */
    public static String describe(int code) {
        if (code == 0) return "bezchmurnie";
        if (code <= 2) return "częściowe zachmurzenie";
        if (code == 3) return "pochmurno";
        if (code == 45 || code == 48) return "mgła";
        if (code >= 95) return "burza";
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "śnieg";
        if (code >= 51) return "deszcz";
        return "?";
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(10000);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }
}
