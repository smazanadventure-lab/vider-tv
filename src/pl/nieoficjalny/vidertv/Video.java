package pl.nieoficjalny.vidertv;

import org.json.JSONException;
import org.json.JSONObject;

/** Jeden film z serwisu. */
final class Video {
    /** Identyfikator z adresu strony filmu (/vid/+f<idUrl>). */
    String idUrl = "";
    /** Liczbowy identyfikator pliku, potrzebny do adresu strumienia; może być pusty. */
    String fileId = "";
    String title = "";
    String duration = "";
    String author = "";
    String thumb = "";

    JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("idUrl", idUrl);
            o.put("fileId", fileId);
            o.put("title", title);
            o.put("duration", duration);
            o.put("author", author);
            o.put("thumb", thumb);
        } catch (JSONException ignored) {
        }
        return o;
    }

    static Video fromJson(JSONObject o) {
        Video v = new Video();
        v.idUrl = o.optString("idUrl");
        v.fileId = o.optString("fileId");
        v.title = o.optString("title");
        v.duration = o.optString("duration");
        v.author = o.optString("author");
        v.thumb = o.optString("thumb");
        return v;
    }

    static Video fromJson(String s) {
        try {
            return fromJson(new JSONObject(s));
        } catch (JSONException e) {
            return null;
        }
    }
}
