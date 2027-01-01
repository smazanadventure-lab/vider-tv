package pl.nieoficjalny.vidertv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Kafelek filmu: miniatura 16:9, czas trwania, tytuł i autor. */
final class Card extends LinearLayout {
    static final int BG = 0xFF0F1318;
    static final int SURFACE = 0xFF1B222B;
    static final int ACCENT = 0xFFFF7A1A;
    static final int TEXT = 0xFFF2F4F7;
    static final int TEXT_DIM = 0xFF9AA4B1;

    /**
     * Skala interfejsu: dłuższy bok ekranu to zawsze 960 jednostek (jak telewizor 1080p),
     * niezależnie od gęstości zgłaszanej przez urządzenie — projektory często podają ją błędnie.
     */
    static float scale(Context c) {
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        return Math.max(Math.max(m.widthPixels, m.heightPixels) / 960f, m.density);
    }

    static int dp(Context c, float v) {
        return Math.round(v * scale(c));
    }

    /** Rozmiar tekstu w tych samych jednostkach co dp(). */
    static void ts(TextView t, float size) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * scale(t.getContext()));
    }

    static GradientDrawable box(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) d.setStroke(dp(c, 3), stroke);
        return d;
    }

    /** Miniatura trzymająca proporcje 16:9 niezależnie od szerokości. */
    private static final class Thumb extends ImageView {
        Thumb(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int w, int h) {
            int width = MeasureSpec.getSize(w);
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(width * 9 / 16, MeasureSpec.EXACTLY));
        }
    }

    private final ImageView image;
    private final TextView badge;
    private final TextView title;
    private final TextView sub;
    Video video;

    /** @param selfFocus true — kafelek sam przyjmuje fokus pilota (wiersze); false — robi to siatka. */
    Card(Context c, boolean selfFocus) {
        super(c);
        setOrientation(VERTICAL);
        int p = dp(c, 3);
        setPadding(p, p, p, p);
        setBackground(box(c, SURFACE, 0, 8));

        FrameLayout frame = new FrameLayout(c);
        image = new Thumb(c);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackgroundColor(0xFF242D38);
        frame.addView(image, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        badge = new TextView(c);
        badge.setTextColor(Color.WHITE);
        Card.ts(badge, 13);
        badge.setBackground(box(c, 0xCC000000, 0, 4));
        badge.setPadding(dp(c, 6), dp(c, 1), dp(c, 6), dp(c, 1));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        bl.setMargins(0, 0, dp(c, 6), dp(c, 6));
        frame.addView(badge, bl);
        addView(frame, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        title = new TextView(c);
        title.setTextColor(TEXT);
        Card.ts(title, 16);
        title.setLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(c, 8), dp(c, 6), dp(c, 8), 0);
        addView(title, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        sub = new TextView(c);
        sub.setTextColor(TEXT_DIM);
        Card.ts(sub, 13);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setPadding(dp(c, 8), dp(c, 2), dp(c, 8), dp(c, 8));
        addView(sub, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        if (selfFocus) {
            setFocusable(true);
            setClickable(true);
            setOnFocusChangeListener(new OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean has) {
                    setBackground(box(getContext(), has ? 0xFF2A3440 : SURFACE, has ? ACCENT : 0, 8));
                    animate().scaleX(has ? 1.07f : 1f).scaleY(has ? 1.07f : 1f).setDuration(120).start();
                }
            });
        }
    }

    void bind(Video v) {
        video = v;
        title.setText(v.title);
        sub.setText(v.author == null ? "" : v.author);
        if (v.duration == null || v.duration.length() == 0) {
            badge.setVisibility(GONE);
        } else {
            badge.setVisibility(VISIBLE);
            badge.setText(v.duration);
        }
        ImageLoader.get().load(image, v.thumb);
    }
}
