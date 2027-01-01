package pl.nieoficjalny.vidertv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Historia oglądania i zapamiętane pozycje — tylko lokalnie, na urządzeniu. */
final class Store {
    private static final int MAX_HISTORY = 30;

    private Store() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("vider", Context.MODE_PRIVATE);
    }

    static List<Video> history(Context c) {
        List<Video> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("history", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Video.fromJson(a.getJSONObject(i)));
        } catch (JSONException ignored) {
        }
        return out;
    }

    static void addToHistory(Context c, Video v) {
        List<Video> list = history(c);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).idUrl.equals(v.idUrl)) list.remove(i);
        }
        list.add(0, v);
        SharedPreferences.Editor e = prefs(c).edit();
        while (list.size() > MAX_HISTORY) {
            e.remove("pos_" + list.remove(list.size() - 1).idUrl);
        }
        JSONArray a = new JSONArray();
        for (Video x : list) a.put(x.toJson());
        e.putString("history", a.toString()).apply();
    }

    static void clearHistory(Context c) {
        prefs(c).edit().clear().apply();
    }

    static long position(Context c, Video v) {
        return prefs(c).getLong("pos_" + v.idUrl, 0);
    }

    static void savePosition(Context c, Video v, long ms) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (ms <= 0) e.remove("pos_" + v.idUrl);
        else e.putLong("pos_" + v.idUrl, ms);
        e.apply();
    }
}
