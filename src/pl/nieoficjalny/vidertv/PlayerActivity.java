package pl.nieoficjalny.vidertv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/**
 * Odtwarzacz pełnoekranowy sterowany pilotem.
 * OK / Play-Pause — pauza, lewo / prawo — przewijanie (dłuższe przytrzymanie przyspiesza),
 * góra / dół — pokaż pasek, Wstecz — wyjście z zapamiętaniem pozycji.
 */
public class PlayerActivity extends Activity implements SurfaceHolder.Callback {
    private static final int HIDE_AFTER_MS = 4000;

    static void play(Context c, Video v) {
        c.startActivity(new Intent(c, PlayerActivity.class).putExtra("video", v.toJson().toString()));
    }

    private final Handler handler = new Handler();
    private Video video;
    private FrameLayout root;
    private SurfaceView surface;
    private View overlay;
    private ProgressBar spinner;
    private TextView message;
    private TextView stateText;
    private TextView timeNow;
    private TextView timeAll;
    private SeekBar bar;

    private MediaPlayer player;
    private String streamUrl;
    private boolean resolving;
    private boolean surfaceReady;
    private boolean started;      // aktywność między onStart a onStop
    private boolean prepared;
    private boolean failed;
    private boolean userPaused;
    private boolean dragging;
    private long pendingSeek = -1; // cel przewijania, zanim trafi do odtwarzacza
    private long lastSaved;
    private int videoW;
    private int videoH;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        video = Video.fromJson(String.valueOf(getIntent().getStringExtra("video")));
        if (video == null) {
            finish();
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        buildUi();
        Store.addToHistory(this, video);
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        surface.getHolder().addCallback(this);

        spinner = new ProgressBar(this);
        root.addView(spinner, new FrameLayout.LayoutParams(Card.dp(this, 64), Card.dp(this, 64), Gravity.CENTER));

        message = new TextView(this);
        message.setTextColor(Color.WHITE);
        Card.ts(message, 18);
        message.setGravity(Gravity.CENTER);
        message.setPadding(Card.dp(this, 48), 0, Card.dp(this, 48), 0);
        message.setVisibility(View.GONE);
        root.addView(message, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));

        // pasek na dole ekranu
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad = Card.dp(this, 40);
        panel.setPadding(pad, Card.dp(this, 60), pad, Card.dp(this, 28));
        panel.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xE6000000, 0x00000000}));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        stateText = new TextView(this);
        stateText.setTextColor(Card.ACCENT);
        Card.ts(stateText, 22);
        stateText.setTypeface(Typeface.DEFAULT_BOLD);
        stateText.setPadding(0, 0, Card.dp(this, 14), 0);
        titleRow.addView(stateText);
        TextView title = new TextView(this);
        title.setText(video.title);
        title.setTextColor(Color.WHITE);
        Card.ts(title, 20);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        panel.addView(titleRow);

        LinearLayout barRow = new LinearLayout(this);
        barRow.setGravity(Gravity.CENTER_VERTICAL);
        barRow.setPadding(0, Card.dp(this, 10), 0, 0);
        timeNow = timeLabel();
        barRow.addView(timeNow);
        bar = new SeekBar(this);
        bar.setMax(1000);
        bar.setFocusable(false);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (fromUser && prepared) timeNow.setText(time(duration() * progress / 1000));
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
                dragging = true;
                handler.removeCallbacks(hideOverlay);
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                if (prepared) seekTo(duration() * s.getProgress() / 1000);
                showOverlay();
            }
        });
        barRow.addView(bar, new LinearLayout.LayoutParams(0, -2, 1));
        timeAll = timeLabel();
        barRow.addView(timeAll);
        panel.addView(barRow);

        overlay = panel;
        overlay.setVisibility(View.GONE);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        root.setOnClickListener(new View.OnClickListener() { // mysz / dotyk
            @Override
            public void onClick(View v) {
                if (failed) finish();
                else if (overlay.getVisibility() == View.VISIBLE) togglePause();
                else showOverlay();
            }
        });
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol || b - t != ob - ot) fitVideo();
            }
        });
        setContentView(root);
        hideSystemBars();
    }

    private TextView timeLabel() {
        TextView t = new TextView(this);
        t.setTextColor(Color.WHITE);
        Card.ts(t, 15);
        t.setText("0:00");
        t.setMinWidth(Card.dp(this, 64));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private void hideSystemBars() {
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && root != null) hideSystemBars();
    }

    // ------------------------------------------------------------ cykl życia

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        if (video == null) return;
        if (streamUrl == null) resolve();
        else openPlayer();
    }

    @Override
    protected void onStop() {
        super.onStop();
        started = false;
        savePosition();
        releasePlayer();
        handler.removeCallbacksAndMessages(null);
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        surfaceReady = true;
        openPlayer();
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        surfaceReady = false;
        savePosition();
        releasePlayer();
    }

    private void resolve() {
        if (resolving) return;
        resolving = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                String url = null;
                String error = null;
                try {
                    url = Api.streamUrl(video);
                } catch (Exception e) {
                    error = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final String u = url;
                final String err = error;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        resolving = false;
                        if (isFinishing()) return;
                        if (u == null) {
                            fail(err);
                            return;
                        }
                        streamUrl = u;
                        openPlayer();
                    }
                });
            }
        }).start();
    }

    private void openPlayer() {
        if (player != null || failed || !started || !surfaceReady || streamUrl == null) return;
        prepared = false;
        pendingSeek = -1;
        spinner.setVisibility(View.VISIBLE);
        MediaPlayer mp = new MediaPlayer();
        player = mp;
        try {
            Map<String, String> headers = new HashMap<>();
            headers.put("Referer", Api.REFERER);
            headers.put("User-Agent", Api.UA);
            mp.setDataSource(this, Uri.parse(streamUrl), headers);
            mp.setDisplay(surface.getHolder());
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            mp.setScreenOnWhilePlaying(true);
        } catch (Exception e) {
            fail("Nie udało się otworzyć strumienia");
            return;
        }
        mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override
            public void onPrepared(MediaPlayer m) {
                if (m != player) return;
                prepared = true;
                long resume = Store.position(PlayerActivity.this, video);
                long dur = duration();
                if (resume > 10000 && (dur <= 0 || resume < dur - 30000)) {
                    m.seekTo((int) resume);
                } else {
                    spinner.setVisibility(View.GONE);
                }
                timeAll.setText(time(dur));
                if (!userPaused) m.start();
                showOverlay();
                handler.removeCallbacks(tick);
                handler.post(tick);
            }
        });
        mp.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
            @Override
            public void onVideoSizeChanged(MediaPlayer m, int w, int h) {
                videoW = w;
                videoH = h;
                fitVideo();
            }
        });
        mp.setOnInfoListener(new MediaPlayer.OnInfoListener() {
            @Override
            public boolean onInfo(MediaPlayer m, int what, int extra) {
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) spinner.setVisibility(View.VISIBLE);
                else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END
                        || what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START)
                    spinner.setVisibility(View.GONE);
                return false;
            }
        });
        mp.setOnSeekCompleteListener(new MediaPlayer.OnSeekCompleteListener() {
            @Override
            public void onSeekComplete(MediaPlayer m) {
                if (m != player) return;
                pendingSeek = -1;
                spinner.setVisibility(View.GONE);
            }
        });
        mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override
            public void onCompletion(MediaPlayer m) {
                if (m != player || failed) return;
                Store.savePosition(PlayerActivity.this, video, 0);
                prepared = false; // nie zapisuj pozycji końcowej przy wyjściu
                finish();
            }
        });
        mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override
            public boolean onError(MediaPlayer m, int what, int extra) {
                if (m != player) return true;
                savePosition();
                fail("Nie udało się odtworzyć filmu (błąd " + what + "/" + extra + ").\n"
                        + "Plik może być w formacie nieobsługiwanym przez to urządzenie "
                        + "albo połączenie zostało przerwane.");
                return true;
            }
        });
        mp.prepareAsync();
    }

    private void releasePlayer() {
        prepared = false;
        if (player == null) return;
        MediaPlayer mp = player;
        player = null;
        try {
            mp.reset();
        } catch (Exception ignored) {
        }
        mp.release();
    }

    private void fail(String text) {
        failed = true;
        releasePlayer();
        spinner.setVisibility(View.GONE);
        overlay.setVisibility(View.GONE);
        message.setText(text + "\n\nNaciśnij OK lub Wstecz, aby wrócić.");
        message.setVisibility(View.VISIBLE);
    }

    private void fitVideo() {
        int w = root.getWidth();
        int h = root.getHeight();
        if (w == 0 || h == 0 || videoW == 0 || videoH == 0) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surface.getLayoutParams();
        int nw;
        int nh;
        if ((long) videoW * h > (long) w * videoH) {
            nw = w;
            nh = (int) ((long) w * videoH / videoW);
        } else {
            nh = h;
            nw = (int) ((long) h * videoW / videoH);
        }
        if (lp.width != nw || lp.height != nh) {
            lp.width = nw;
            lp.height = nh;
            surface.setLayoutParams(lp);
        }
    }

    // ------------------------------------------------------------ pozycja i pasek

    private long duration() {
        try {
            return prepared && player != null ? Math.max(0, player.getDuration()) : 0;
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    private long position() {
        if (pendingSeek >= 0) return pendingSeek;
        try {
            return prepared && player != null ? player.getCurrentPosition() : 0;
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    private void savePosition() {
        if (!prepared || player == null) return;
        long pos = position();
        long dur = duration();
        if (dur > 0 && pos > dur - 30000) pos = 0; // końcówka — następnym razem od początku
        Store.savePosition(this, video, pos);
    }

    static String time(long ms) {
        long s = ms / 1000;
        long h = s / 3600;
        long m = (s % 3600) / 60;
        long sec = s % 60;
        if (h > 0) return h + ":" + two(m) + ":" + two(sec);
        return m + ":" + two(sec);
    }

    private static String two(long n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!prepared || player == null) return;
            updateBar();
            long now = System.currentTimeMillis();
            if (now - lastSaved > 10000) {
                lastSaved = now;
                savePosition();
            }
            handler.postDelayed(this, 500);
        }
    };

    private void updateBar() {
        if (dragging) return;
        long pos = position();
        long dur = duration();
        timeNow.setText(time(pos));
        bar.setProgress(dur > 0 ? (int) (pos * 1000 / dur) : 0);
        boolean playing = false;
        try {
            playing = player != null && player.isPlaying();
        } catch (IllegalStateException ignored) {
        }
        stateText.setText(userPaused || !playing ? "❚❚" : "▶");
    }

    private final Runnable hideOverlay = new Runnable() {
        @Override
        public void run() {
            if (!userPaused && pendingSeek < 0) overlay.setVisibility(View.GONE);
        }
    };

    private void showOverlay() {
        if (failed) return;
        overlay.setVisibility(View.VISIBLE);
        if (prepared) updateBar();
        handler.removeCallbacks(hideOverlay);
        handler.postDelayed(hideOverlay, HIDE_AFTER_MS);
    }

    // ------------------------------------------------------------ sterowanie

    private void togglePause() {
        setPaused(!userPaused);
    }

    private void setPaused(boolean pause) {
        userPaused = pause;
        if (prepared && player != null) {
            try {
                if (pause) player.pause();
                else player.start();
            } catch (IllegalStateException ignored) {
            }
        }
        if (pause) savePosition();
        showOverlay();
    }

    private final Runnable applySeek = new Runnable() {
        @Override
        public void run() {
            if (!prepared || player == null || pendingSeek < 0) return;
            spinner.setVisibility(View.VISIBLE);
            try {
                player.seekTo((int) pendingSeek);
            } catch (IllegalStateException e) {
                pendingSeek = -1;
            }
        }
    };

    private void seekTo(long target) {
        if (!prepared) return;
        long dur = duration();
        if (dur <= 0) return;
        pendingSeek = Math.max(0, Math.min(target, dur - 2000));
        showOverlay();
        handler.removeCallbacks(applySeek);
        handler.postDelayed(applySeek, 500); // jedno przewinięcie po serii naciśnięć
    }

    private void seekBy(int direction, int repeat) {
        long step = 10000L * Math.min(1 + repeat / 4, 12); // przytrzymanie: do 2 min na krok
        seekTo(position() + direction * step);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (failed) {
            finish();
            return true;
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (event.getRepeatCount() == 0) togglePause();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                setPaused(false);
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                setPaused(true);
                return true;
            case KeyEvent.KEYCODE_MEDIA_STOP:
                finish();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                seekBy(-1, event.getRepeatCount());
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                seekBy(1, event.getRepeatCount());
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_INFO:
                showOverlay();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }
}
