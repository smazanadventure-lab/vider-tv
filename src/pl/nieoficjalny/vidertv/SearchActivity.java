package pl.nieoficjalny.vidertv;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Wyniki wyszukiwania w siatce; kolejne strony doczytują się przy przewijaniu. */
public class SearchActivity extends Activity {
    private final List<Video> items = new ArrayList<>();
    private EditText field;
    private TextView status;
    private GridView grid;
    private String phrase = "";
    private int page;
    private int pages;
    private boolean loading;
    private int generation; // unieważnia odpowiedzi na poprzednie zapytanie

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convert, ViewGroup parent) {
            Card card = convert instanceof Card ? (Card) convert : new Card(SearchActivity.this, false);
            Video v = items.get(position);
            if (card.video != v) card.bind(v);
            return card;
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        int pad = Card.dp(this, 40);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Card.BG);
        root.setPadding(pad, Card.dp(this, 24), pad, 0);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        field = MainActivity.searchField(this);
        head.addView(field, new LinearLayout.LayoutParams(0, -2, 1));
        status = new TextView(this);
        status.setTextColor(Card.TEXT_DIM);
        Card.ts(status, 15);
        status.setPadding(Card.dp(this, 20), 0, 0, 0);
        head.addView(status);
        root.addView(head);

        grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(Card.dp(this, 20));
        grid.setVerticalSpacing(Card.dp(this, 20));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setClipToPadding(false);
        grid.setPadding(0, Card.dp(this, 20), 0, pad);
        grid.setVerticalScrollBarEnabled(false);
        grid.setSelector(Card.box(this, 0x22FF7A1A, Card.ACCENT, 8));
        grid.setDrawSelectorOnTop(true);
        grid.setCacheColorHint(0);
        grid.setBackground(new ColorDrawable(0));
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                PlayerActivity.play(SearchActivity.this, items.get(position));
            }
        });
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int state) {
            }

            @Override
            public void onScroll(AbsListView view, int first, int visible, int total) {
                if (total > 0 && first + visible >= total - 6) loadMore();
            }
        });
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        field.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int action, KeyEvent e) {
                if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE
                        || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && e.getAction() == KeyEvent.ACTION_DOWN)) {
                    String q = field.getText().toString().trim();
                    if (q.length() < 2) {
                        field.setError("Wpisz co najmniej 2 znaki");
                    } else {
                        MainActivity.hideKeyboard(field);
                        start(q);
                    }
                    return true;
                }
                return false;
            }
        });

        String q = getIntent().getStringExtra("q");
        if (q != null) {
            field.setText(q);
            start(q);
        }
    }

    private void start(String q) {
        generation++;
        phrase = q;
        page = -1;
        pages = 1;
        loading = false;
        items.clear();
        adapter.notifyDataSetChanged();
        loadMore();
    }

    private void loadMore() {
        if (loading || page + 1 >= pages) return;
        loading = true;
        final int gen = generation;
        final int next = page + 1;
        final String q = phrase;
        if (next == 0) status.setText("Szukam…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                Api.SearchResult result = null;
                String error = null;
                try {
                    result = Api.search(q, next);
                } catch (Exception e) {
                    error = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final Api.SearchResult r = result;
                final String err = error;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (gen != generation || isFinishing()) return;
                        loading = false;
                        if (r == null) {
                            pages = page + 1; // nie ponawiaj w kółko przy przewijaniu
                            status.setText("Błąd: " + err);
                            return;
                        }
                        page = next;
                        pages = Math.max(r.pages, next + 1);
                        if (r.videos.isEmpty()) pages = next + 1;
                        items.addAll(r.videos);
                        adapter.notifyDataSetChanged();
                        if (items.isEmpty()) {
                            status.setText("Brak wyników");
                            field.requestFocus();
                        } else {
                            status.setText("Wyników: " + Math.max(r.hits, items.size()));
                            if (next == 0) {
                                grid.requestFocus();
                                grid.setSelection(0);
                            }
                        }
                    }
                });
            }
        }).start();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_SEARCH) {
            field.requestFocus();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
