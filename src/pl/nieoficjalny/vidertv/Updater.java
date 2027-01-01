package pl.nieoficjalny.vidertv;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.ProgressDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Aktualizacje z wydań (Releases) repozytorium na GitHubie.
 * Aplikacja pyta GitHuba o najnowsze wydanie, porównuje numer wersji, pobiera plik APK
 * i przekazuje go systemowemu instalatorowi. Android sam pilnuje, żeby aktualizacja
 * była podpisana tym samym kluczem co zainstalowana aplikacja.
 */
final class Updater {
    /** Repozytorium w postaci "właściciel/nazwa". */
    static final String REPO = "smazanadventure-lab/vider-tv";

    private static final long AUTO_EVERY_MS = 12L * 60 * 60 * 1000;

    private Updater() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("updater", Context.MODE_PRIVATE);
    }

    static boolean autoEnabled(Context c) {
        return prefs(c).getBoolean("auto", true);
    }

    static void setAuto(Context c, boolean on) {
        prefs(c).edit().putBoolean("auto", on).apply();
    }

    static String currentVersion(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0";
        }
    }

    /** Porównuje wersje typu "1.2" / "v1.10.3"; wynik > 0, gdy a jest nowsza od b. */
    static int compare(String a, String b) {
        String[] x = a.replaceAll("[^0-9.]", "").split("\\.");
        String[] y = b.replaceAll("[^0-9.]", "").split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = part(x, i);
            int q = part(y, i);
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    private static int part(String[] v, int i) {
        try {
            return i < v.length && v[i].length() > 0 ? Integer.parseInt(v[i]) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Ciche sprawdzenie przy starcie: najwyżej raz na 12 godzin i tylko gdy opcja jest włączona. */
    static void autoCheck(Activity a) {
        if (!autoEnabled(a)) return;
        long now = System.currentTimeMillis();
        if (Math.abs(now - prefs(a).getLong("last", 0)) < AUTO_EVERY_MS) return;
        prefs(a).edit().putLong("last", now).apply();
        check(a, false);
    }

    /** @param manual true — użytkownik sam kliknął, więc pokazujemy też „masz najnowszą wersję” i błędy. */
    static void check(final Activity a, final boolean manual) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                String version = null;
                String apkUrl = null;
                String notes = "";
                String error = null;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(
                            "https://api.github.com/repos/" + REPO + "/releases/latest").openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(20000);
                    c.setRequestProperty("Accept", "application/vnd.github+json");
                    c.setRequestProperty("User-Agent", "vider-tv-updater");
                    try {
                        int code = c.getResponseCode();
                        if (code == 404) throw new Exception("Brak opublikowanych wydań");
                        if (code != 200) throw new Exception("GitHub odpowiedział kodem " + code);
                        InputStream in = c.getInputStream();
                        JSONObject rel;
                        try {
                            rel = new JSONObject(new String(Api.readAll(in), "UTF-8"));
                        } finally {
                            in.close();
                        }
                        version = rel.optString("tag_name");
                        notes = rel.optString("body");
                        JSONArray assets = rel.optJSONArray("assets");
                        for (int i = 0; assets != null && i < assets.length(); i++) {
                            JSONObject as = assets.getJSONObject(i);
                            if (as.optString("name").toLowerCase().endsWith(".apk")) {
                                apkUrl = as.optString("browser_download_url");
                                break;
                            }
                        }
                    } finally {
                        c.disconnect();
                    }
                } catch (Exception e) {
                    error = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final String v = version;
                final String url = apkUrl;
                final String body = notes;
                final String err = error;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (a.isFinishing()) return;
                        if (err != null) {
                            if (manual) toast(a, "Nie udało się sprawdzić aktualizacji: " + err);
                            return;
                        }
                        boolean newer = v != null && compare(v, currentVersion(a)) > 0
                                && url != null && url.startsWith("https://github.com/" + REPO + "/");
                        if (!newer) {
                            if (manual) toast(a, "Masz najnowszą wersję (" + currentVersion(a) + ")");
                            return;
                        }
                        if (!manual && v.equals(prefs(a).getString("skip", ""))) return;
                        offer(a, v, url, body);
                    }
                });
            }
        }).start();
    }

    private static void offer(final Activity a, final String version, final String url, String notes) {
        String text = "Dostępna jest nowa wersja " + version + " (masz " + currentVersion(a) + ").";
        if (notes != null && notes.trim().length() > 0) {
            String n = notes.trim();
            text += "\n\n" + (n.length() > 400 ? n.substring(0, 400) + "…" : n);
        }
        new AlertDialog.Builder(a)
                .setTitle("Aktualizacja")
                .setMessage(text)
                .setPositiveButton("Aktualizuj", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        download(a, url);
                    }
                })
                .setNegativeButton("Później", null)
                .setNeutralButton("Pomiń tę wersję", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        prefs(a).edit().putString("skip", version).apply();
                    }
                })
                .show();
    }

    @SuppressWarnings("deprecation")
    private static void download(final Activity a, final String url) {
        final ProgressDialog progress = new ProgressDialog(a);
        progress.setMessage("Pobieranie aktualizacji…");
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setMax(100);
        progress.setCancelable(false);
        progress.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String error = null;
                final File file = new File(a.getCacheDir(), "update.apk");
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(30000);
                    c.setRequestProperty("User-Agent", "vider-tv-updater");
                    try {
                        if (c.getResponseCode() != 200)
                            throw new Exception("kod " + c.getResponseCode());
                        final long total = c.getContentLength();
                        InputStream in = c.getInputStream();
                        OutputStream out = new FileOutputStream(file);
                        try {
                            byte[] buf = new byte[32 * 1024];
                            long done = 0;
                            int n;
                            while ((n = in.read(buf)) > 0) {
                                out.write(buf, 0, n);
                                done += n;
                                if (total > 0) progress.setProgress((int) (done * 100 / total));
                            }
                        } finally {
                            out.close();
                            in.close();
                        }
                    } finally {
                        c.disconnect();
                    }
                    install(a, file);
                } catch (Exception e) {
                    error = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final String err = error;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            progress.dismiss();
                        } catch (Exception ignored) {
                        }
                        if (err != null) toast(a, "Aktualizacja nie powiodła się: " + err);
                    }
                });
            }
        }).start();
    }

    /** Przekazuje plik systemowemu instalatorowi; system poprosi użytkownika o potwierdzenie. */
    private static void install(Context c, File apk) throws Exception {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        int id = installer.createSession(params);
        PackageInstaller.Session session = installer.openSession(id);
        try {
            OutputStream out = session.openWrite("update.apk", 0, apk.length());
            InputStream in = new FileInputStream(apk);
            try {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
            } finally {
                in.close();
                out.close();
            }
            Intent result = new Intent(c, Receiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            session.commit(PendingIntent.getBroadcast(c, id, result, flags).getIntentSender());
        } finally {
            session.close();
            apk.delete();
        }
    }

    private static void toast(Context c, String text) {
        Toast.makeText(c.getApplicationContext(), text, Toast.LENGTH_LONG).show();
    }

    /** Odbiera od systemu wynik instalacji albo prośbę o potwierdzenie przez użytkownika. */
    public static final class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent intent) {
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        c.startActivity(confirm);
                    } catch (Exception e) {
                        toast(c, "To urządzenie nie pozwala na instalację z aplikacji");
                    }
                }
            } else if (status != PackageInstaller.STATUS_SUCCESS) {
                String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                toast(c, "Instalacja aktualizacji nie powiodła się" + (msg == null ? "" : ": " + msg));
            }
        }
    }
}
