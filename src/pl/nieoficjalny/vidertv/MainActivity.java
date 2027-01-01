package pl.nieoficjalny.vidertv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** Ekran główny: wyszukiwarka, „Ostatnio oglądane” i sekcje ze strony głównej serwisu. */
public class MainActivity extends Activity {
    private LinearLayout historyHolder;
    private LinearLayout sections;
    private LinearLayout statusBox;
    private EditText search;
    private boolean loaded;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        int pad = Card.dp(this, 40); // margines na overscan telewizora

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Card.BG);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, Card.dp(this, 24), 0, pad);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        scroll.addView(root, new ViewGroup.LayoutParams(-1, -2));

        // nagłówek
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(pad, 0, pad, Card.dp(this, 8));
        TextView logo = new TextView(this);
        logo.setText("VIDER TV");
        logo.setTextColor(Card.ACCENT);
        Card.ts(logo, 26);
        logo.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(logo);

        search = searchField(this);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -2, 1);
        sl.setMargins(Card.dp(this, 32), 0, Card.dp(this, 12), 0);
        head.addView(search, sl);
        search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int action, KeyEvent e) {
                if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE
                        || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && e.getAction() == KeyEvent.ACTION_DOWN)) {
                    doSearch();
                    return true;
                }
                return false;
            }
        });
        Button go = button(this, "Szukaj");
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doSearch();
            }
        });
        head.addView(go);
        root.addView(head);

        historyHolder = new LinearLayout(this);
        historyHolder.setOrientation(LinearLayout.VERTICAL);
        historyHolder.setClipChildren(false);
        root.addView(historyHolder, new LinearLayout.LayoutParams(-1, -2));

        sections = new LinearLayout(this);
        sections.setOrientation(LinearLayout.VERTICAL);
        sections.setClipChildren(false);
        root.addView(sections, new LinearLayout.LayoutParams(-1, -2));

        statusBox = new LinearLayout(this);
        statusBox.setOrientation(LinearLayout.VERTICAL);
        statusBox.setGravity(Gravity.CENTER);
        statusBox.setPadding(pad, pad, pad, pad);
        root.addView(statusBox, new LinearLayout.LayoutParams(-1, -2));

        final Button updates = button(this, "");
        updateLabel(updates);
        updates.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                updatesMenu(updates);
            }
        });
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-2, -2);
        ul.setMargins(pad, Card.dp(this, 24), pad, 0);
        root.addView(updates, ul);

        TextView note = new TextView(this);
        note.setText("Nieoficjalny odtwarzacz. Aplikacja nie jest powiązana z serwisem vider.info; "
                + "za treści odpowiadają użytkownicy serwisu.");
        note.setTextColor(0xFF5E6975);
        Card.ts(note, 11);
        note.setPadding(pad, Card.dp(this, 24), pad, 0);
        root.addView(note);

        setContentView(scroll);
        loadHome();
        Updater.autoCheck(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        showHistory();
    }

    // ------------------------------------------------------------ elementy wspólne

    static EditText searchField(Context c) {
        EditText e = new EditText(c);
        e.setHint("Szukaj filmów…");
        e.setSingleLine(true);
        Card.ts(e, 18);
        e.setTextColor(Card.TEXT);
        e.setHintTextColor(Card.TEXT_DIM);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setPadding(Card.dp(c, 16), Card.dp(c, 10), Card.dp(c, 16), Card.dp(c, 10));
        focusBox(e, 24);
        return e;
    }

    static Button button(Context c, String label) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        Card.ts(b, 16);
        b.setTextColor(Card.TEXT);
        b.setPadding(Card.dp(c, 22), Card.dp(c, 10), Card.dp(c, 22), Card.dp(c, 10));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setStateListAnimator(null);
        focusBox(b, 24);
        return b;
    }

    /** Tło z pomarańczową ramką, gdy element ma fokus pilota. */
    static void focusBox(final View v, final float radius) {
        v.setBackground(Card.box(v.getContext(), Card.SURFACE, 0, radius));
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean has) {
                v.setBackground(Card.box(v.getContext(), has ? 0xFF2A3440 : Card.SURFACE,
                        has ? Card.ACCENT : 0, radius));
            }
        });
    }

    static void hideKeyboard(View v) {
        InputMethodManager imm = (InputMethodManager) v.getContext().getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    private void doSearch() {
        String q = search.getText().toString().trim();
        if (q.length() < 2) {
            search.setError("Wpisz co najmniej 2 znaki");
            return;
        }
        hideKeyboard(search);
        startActivity(new Intent(this, SearchActivity.class).putExtra("q", q));
    }

    // ------------------------------------------------------------ wiersze

    private View row(String title, List<Video> videos, final boolean history) {
        int pad = Card.dp(this, 40);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipChildren(false);

        TextView h = new TextView(this);
        h.setText(title);
        h.setTextColor(Card.TEXT);
        Card.ts(h, 19);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(pad, Card.dp(this, 20), pad, Card.dp(this, 4));
        box.addView(h);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipChildren(false);
        hs.setClipToPadding(false);
        hs.setFocusable(false);
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setClipChildren(false);
        line.setClipToPadding(false);
        line.setPadding(pad - Card.dp(this, 8), Card.dp(this, 12), pad, Card.dp(this, 12));
        for (final Video v : videos) {
            Card card = new Card(this, true);
            card.bind(v);
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    PlayerActivity.play(MainActivity.this, v);
                }
            });
            if (history) {
                card.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View view) {
                        askClearHistory();
                        return true;
                    }
                });
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Card.dp(this, 264), -2);
            lp.setMargins(Card.dp(this, 8), 0, Card.dp(this, 8), 0);
            line.addView(card, lp);
        }
        hs.addView(line, new ViewGroup.LayoutParams(-2, -2));
        box.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        return box;
    }

    private void showHistory() {
        View focused = getCurrentFocus();
        boolean hadFocus = focused != null && isInside(focused, historyHolder);
        historyHolder.removeAllViews();
        List<Video> list = Store.history(this);
        if (list.isEmpty()) return;
        View r = row("Ostatnio oglądane", list, true);
        historyHolder.addView(r);
        if (hadFocus) r.requestFocus();
    }

    private static boolean isInside(View v, View parent) {
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) {
            if (p == parent) return true;
        }
        return false;
    }

    private void askClearHistory() {
        new AlertDialog.Builder(this)
                .setMessage("Wyczyścić historię oglądania i zapamiętane pozycje?")
                .setPositiveButton("Wyczyść", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Store.clearHistory(MainActivity.this);
                        showHistory();
                    }
                })
                .setNegativeButton("Anuluj", null)
                .show();
    }

    // ------------------------------------------------------------ aktualizacje

    private void updateLabel(Button b) {
        b.setText("Aktualizacje (wersja " + Updater.currentVersion(this) + ", automatyczne: "
                + (Updater.autoEnabled(this) ? "wł." : "wył.") + ")");
    }

    private void updatesMenu(final Button b) {
        final boolean auto = Updater.autoEnabled(this);
        String[] items = {"Sprawdź teraz",
                auto ? "Wyłącz automatyczne sprawdzanie" : "Włącz automatyczne sprawdzanie"};
        new AlertDialog.Builder(this)
                .setTitle("Aktualizacje")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            Updater.check(MainActivity.this, true);
                        } else {
                            Updater.setAuto(MainActivity.this, !auto);
                            updateLabel(b);
                        }
                    }
                })
                .show();
    }

    // ------------------------------------------------------------ ładowanie

    private void loadHome() {
        statusBox.removeAllViews();
        statusBox.addView(new ProgressBar(this));
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<Api.Section> result = null;
                String error = null;
                try {
                    result = Api.home();
                } catch (Exception e) {
                    error = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final List<Api.Section> r = result;
                final String err = error;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) return;
                        statusBox.removeAllViews();
                        if (r == null) {
                            showError(err);
                            return;
                        }
                        loaded = true;
                        sections.removeAllViews();
                        for (Api.Section s : r) sections.addView(row(s.title, s.videos, false));
                        if (getCurrentFocus() == null || getCurrentFocus() == search) {
                            View first = historyHolder.getChildCount() > 0 ? historyHolder : sections;
                            first.requestFocus();
                        }
                    }
                });
            }
        }).start();
    }

    private void showError(String message) {
        TextView t = new TextView(this);
        t.setText("Nie udało się pobrać listy filmów.\n" + message);
        t.setTextColor(Card.TEXT);
        Card.ts(t, 16);
        t.setGravity(Gravity.CENTER);
        statusBox.addView(t);
        Button retry = button(this, "Spróbuj ponownie");
        retry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadHome();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Card.dp(this, 16);
        statusBox.addView(retry, lp);
        retry.requestFocus();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_SEARCH) {
            search.requestFocus();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU && loaded) {
            loadHome(); // odświeżenie list
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
