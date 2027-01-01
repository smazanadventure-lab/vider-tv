package pl.nieoficjalny.vidertv;

import android.text.Html;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Dostęp do publicznych stron serwisu vider.info. Wszystkie metody blokują — wołać poza wątkiem UI. */
final class Api {
    static final String BASE = "https://vider.info";
    static final String REFERER = BASE + "/";
    static final String UA = "Mozilla/5.0 (Linux; Android 10; TV) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    static final class Section {
        String title;
        final List<Video> videos = new ArrayList<>();
    }

    static final class SearchResult {
        final List<Video> videos = new ArrayList<>();
        int pages;
        int hits;
    }

    private Api() {
    }

    // ---------------------------------------------------------------- HTTP

    private static HttpURLConnection open(String url, String referer) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Referer", referer);
        c.setRequestProperty("Accept-Language", "pl,en;q=0.8");
        return c;
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(32 * 1024);
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private static String body(HttpURLConnection c) throws IOException {
        try {
            int code = c.getResponseCode();
            if (code >= 400) throw new IOException("Serwer odpowiedział kodem " + code);
            InputStream in = c.getInputStream();
            try {
                return new String(readAll(in), "UTF-8");
            } finally {
                in.close();
            }
        } finally {
            c.disconnect();
        }
    }

    static String get(String url) throws IOException {
        return body(open(url, REFERER));
    }

    private static String postJson(String url, String referer, String json) throws IOException {
        HttpURLConnection c = open(url, referer);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("X-Requested-With", "XMLHttpRequest");
        OutputStream out = c.getOutputStream();
        try {
            out.write(json.getBytes("UTF-8"));
        } finally {
            out.close();
        }
        return body(c);
    }

    // ---------------------------------------------------------------- strona główna

    private static final Pattern SECTION = Pattern.compile("<h(\\d)[^>]*>\\s*(Najnowsze[^<]*)</h\\1>");
    private static final Pattern ITEM = Pattern.compile(
            "<a href=\"/vid/\\+f([0-9a-z]+)\">(.*?)</a>\\s*"
                    + "(?:<span class=\"txt_xsm\">.*?<a href=\"[^\"]*\">([^<]*)</a>)?",
            Pattern.DOTALL);
    private static final Pattern IMG = Pattern.compile("<img src=\"([^\"]+)\"");
    private static final Pattern DURATION = Pattern.compile("fa-clock-o\"></i>\\s*([0-9:]+)");
    private static final Pattern TITLE = Pattern.compile("class=\"txt_md\">([^<]*)<");

    static String text(String html) {
        if (html == null) return "";
        return Html.fromHtml(html).toString().trim();
    }

    static List<Section> home() throws IOException {
        String h = get(BASE + "/");
        List<Section> out = new ArrayList<>();
        Matcher m = SECTION.matcher(h);
        List<int[]> marks = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        while (m.find()) {
            marks.add(new int[]{m.start(), m.end()});
            titles.add(text(m.group(2)));
        }
        for (int i = 0; i < marks.size(); i++) {
            int from = marks.get(i)[1];
            int to = i + 1 < marks.size() ? marks.get(i + 1)[0] : h.length();
            Section s = new Section();
            s.title = titles.get(i);
            Matcher it = ITEM.matcher(h.substring(from, to));
            while (it.find()) {
                String inner = it.group(2);
                Matcher t = TITLE.matcher(inner);
                if (!t.find()) continue;
                Video v = new Video();
                v.idUrl = it.group(1);
                v.title = text(t.group(1));
                Matcher im = IMG.matcher(inner);
                if (im.find()) v.thumb = im.group(1);
                Matcher d = DURATION.matcher(inner);
                if (d.find()) v.duration = d.group(1);
                if (it.group(3) != null) v.author = text(it.group(3));
                s.videos.add(v);
            }
            if (!s.videos.isEmpty()) out.add(s);
        }
        if (out.isEmpty()) throw new IOException("Nie udało się odczytać strony głównej serwisu");
        return out;
    }

    // ---------------------------------------------------------------- wyszukiwarka

    static SearchResult search(String phrase, int page) throws IOException {
        SearchResult r = new SearchResult();
        try {
            JSONObject req = new JSONObject();
            req.put("search_page", page);
            req.put("search_phrase", phrase);
            req.put("search_type", "all");
            req.put("search_saved", 0);
            req.put("pages", 0);
            req.put("limit", 0);
            String referer = BASE + "/search/all/" + URLEncoder.encode(phrase, "UTF-8");
            JSONObject resp = new JSONObject(postJson(BASE + "/search/get", referer, req.toString()))
                    .getJSONObject("response");
            r.pages = resp.optInt("pages");
            JSONObject files = resp.optJSONObject("data_files");
            JSONObject users = resp.optJSONObject("logins_translated");
            if (files == null) return r;
            r.hits = files.optInt("hits");
            JSONArray data = files.optJSONArray("data");
            if (data == null) return r;
            for (int i = 0; i < data.length(); i++) {
                JSONObject f = data.getJSONObject(i);
                if (!"f".equals(f.optString("type", "f"))) continue;
                Video v = new Video();
                v.fileId = f.optString("id");
                v.idUrl = f.optString("id_url");
                if (v.idUrl.length() == 0) continue;
                v.title = f.optString("name");
                v.duration = f.optString("duration");
                v.thumb = "https://img.vider.info/i/" + v.idUrl + "/7/2/thumb.png";
                if (users != null) {
                    JSONObject u = users.optJSONObject(f.optString("user_id"));
                    if (u != null) v.author = u.optString("display", u.optString("login", ""));
                }
                r.videos.add(v);
            }
        } catch (org.json.JSONException e) {
            throw new IOException("Nieoczekiwana odpowiedź wyszukiwarki");
        }
        return r;
    }

    // ---------------------------------------------------------------- strumień

    private static final Pattern FILE_ID = Pattern.compile("stream\\.vider\\.info/video/(\\d+)/v\\.mp4");

    /** Adres strumienia MP4 gotowy dla odtwarzacza (po przejściu przekierowań). */
    static String streamUrl(Video v) throws IOException {
        if (v.fileId == null || v.fileId.length() == 0) {
            Matcher m = FILE_ID.matcher(get(BASE + "/vid/+f" + v.idUrl));
            if (!m.find()) throw new IOException("Film niedostępny (usunięty albo prywatny)");
            v.fileId = m.group(1);
        }
        String url = "https://stream.vider.info/video/" + v.fileId + "/v.mp4?uid=0";
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection c = open(url, REFERER);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Range", "bytes=0-0");
            try {
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) throw new IOException("Błędne przekierowanie strumienia");
                    url = new URL(new URL(url), loc).toString();
                    continue;
                }
                if (code >= 400) throw new IOException("Strumień niedostępny (kod " + code + ")");
                return url;
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("Zbyt wiele przekierowań strumienia");
    }
}
