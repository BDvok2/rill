package dev.ink.fixture;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.media.*;
import android.media.browse.MediaBrowser;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.service.media.MediaBrowserService;
import android.util.Log;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.util.*;

/** Emulator-only, with a media-browser and an unrelated session-only build. */
public final class Sample extends Activity {
    static final String[] titles = {"Night Drive", "Daybreak", "Shoreline"};
    static final String[] artists = {"Glass Harbor", "North Window", "Mira"};
    static MediaSession session;
    static Context app;
    static int n;
    static String mode = "album";
    static boolean active;
    static AudioTrack sound;

    static PendingIntent link(Context context) {
        return PendingIntent.getActivity(context, 9,
                new Intent(context, Track.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static Bitmap art(int i) {
        Bitmap b = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[] top = {0xff071322, 0xffe85937, 0xff4b1040};
        int[] mid = {0xff9582cf, 0xffecb856, 0xff1dc1b7};
        p.setShader(new LinearGradient(0, 0, 0, 300, top[i], mid[i], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 320, 320, p);
        p.setShader(null);
        p.setColor(0xfffff3d1);
        c.drawCircle(i == 0 ? 207 : 118, 113, i == 1 ? 82 : 55, p);
        for (int j = 0; j < 5; j++) {
            p.setColor(Color.rgb(86 - j * 19, 70 - j * 15, 136 - j * 31));
            Path path = new Path();
            path.moveTo(0, 320);
            for (int x = 0; x <= 320; x++)
                path.lineTo(x,
                        (float) (174 + j * 23 + 32 * Math.sin(x * .018 + j * .9 + i)
                                + 14 * Math.cos(x * .03 + j * .31)));
            path.lineTo(320, 320);
            path.close();
            c.drawPath(path, p);
        }
        return b;
    }

    static void init(Context context) {
        if (session != null)
            return;
        app = context.getApplicationContext();
        session = new MediaSession(app, "Rill QA");
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPause() {
                sync(false);
            }
            @Override
            public void onPlay() {
                sync(true);
            }
            @Override
            public void onSkipToNext() {
                n = (n + 1) % 3;
                sync(true);
            }
            @Override
            public void onSkipToPrevious() {
                n = (n + 2) % 3;
                sync(true);
            }
            @Override
            public void onStop() {
                sync(false);
                session.setActive(false);
            }
        });
        session.setActive(true);
        sync(false);
    }

    @SuppressWarnings("deprecation")
    static void tone(boolean playing) {
        // Active media stream on the disposable, muted emulator (not just fake metadata).
        if (sound == null) {
            sound = new AudioTrack(AudioManager.STREAM_MUSIC, 16000, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, 32000, AudioTrack.MODE_STATIC);
            short[] samples = new short[16000];
            for (int i = 0; i < samples.length; i++)
                samples[i] = (short) (Math.sin(i * Math.PI * .055) * 18);
            sound.write(samples, 0, samples.length);
            sound.setLoopPoints(0, samples.length, -1);
        }
        if (playing)
            sound.play();
        else if (sound.getPlayState() == AudioTrack.PLAYSTATE_PLAYING)
            sound.pause();
    }

    static void sync(boolean playing) {
        active = playing;
        tone(playing && !"remote".equals(mode));
        session.setActive(true);
        session.setSessionActivity("nopi".equals(mode) ? null : link(app));
        if ("expired".equals(mode))
            link(app).cancel();
        MediaMetadata.Builder m = new MediaMetadata.Builder();
        if ("display".equals(mode)) {
            m.putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, "Live Session");
            m.putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, "Room 14");
            m.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, art(n));
        } else if (!"empty".equals(mode)) {
            m.putString(MediaMetadata.METADATA_KEY_TITLE,
                    "long".equals(mode) ? "An unusually long episode title – 音楽, live in the "
                                            + "concert hall (extended edit)"
                                          : titles[n]);
            m.putString(MediaMetadata.METADATA_KEY_ARTIST, artists[n]);
            if ("uri".equals(mode))
                m.putString(MediaMetadata.METADATA_KEY_ART_URI,
                        "content://" + app.getPackageName() + ".covers/" + n);
            else if (!"noart".equals(mode))
                m.putBitmap(n == 0 ? MediaMetadata.METADATA_KEY_ALBUM_ART
                                   : MediaMetadata.METADATA_KEY_ART,
                        art(n));
        }
        session.setMetadata(m.build());
        session.setPlaybackState(new PlaybackState.Builder()
                        .setActions(PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY
                                | PlaybackState.ACTION_PLAY_PAUSE
                                | PlaybackState.ACTION_SKIP_TO_NEXT
                                | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                        .setState(
                                playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                                0, playing ? 1 : 0)
                        .build());
        Log.i("RillSample",
                app.getPackageName() + " " + titles[n] + (playing ? " playing" : " paused"));
        AppWidgetManager mgr = AppWidgetManager.getInstance(app);
        new Card().onUpdate(app, mgr, mgr.getAppWidgetIds(new ComponentName(app, Card.class)));
    }

    static TextView label(Context c, String msg) {
        TextView t = new TextView(c);
        t.setText(msg);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(24);
        return t;
    }

    void handle(Intent in) {
        init(this);
        if (in.hasExtra("mode")) {
            mode = in.getStringExtra("mode");
            n = in.getIntExtra("track", 0);
            if ("stop".equals(mode)) {
                sync(false);
                session.release();
                session = null;
            } else
                sync(!in.getBooleanExtra("paused", false));
        }
        setContentView(label(this, "Source app · " + titles[n]));
    }

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        handle(getIntent());
    }

    @Override
    public void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handle(i);
    }

    public static final class Track extends Activity {
        @Override
        public void onCreate(Bundle b) {
            super.onCreate(b);
            setContentView(label(this, "Now playing · " + titles[n]));
        }
    }

    public static final class Library extends MediaBrowserService {
        @Override
        public void onCreate() {
            super.onCreate();
            init(this);
            setSessionToken(session.getSessionToken());
        }

        @Override
        public BrowserRoot onGetRoot(String name, int uid, Bundle hints) {
            return new BrowserRoot("library", null);
        }

        @Override
        public void onLoadChildren(String parent, Result<List<MediaBrowser.MediaItem>> out) {
            out.sendResult(Collections.emptyList());
        }
    }

    public static final class Card extends AppWidgetProvider {
        @Override
        public void onUpdate(Context c, AppWidgetManager aw, int[] ids) {
            for (int id : ids) {
                RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.card);
                r.setImageViewBitmap(R.id.cover, art(n));
                r.setTextViewText(R.id.name, "Widget · " + titles[n]);
                r.setOnClickPendingIntent(R.id.box, link(c));
                aw.updateAppWidget(id, r);
            }
        }
    }

    public static final class Art extends ContentProvider {
        @Override
        public boolean onCreate() {
            return true;
        }

        @Override
        public String getType(Uri uri) {
            return "image/png";
        }

        @Override
        public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
            return null;
        }

        @Override
        public Uri insert(Uri uri, ContentValues values) {
            return null;
        }

        @Override
        public int update(Uri uri, ContentValues values, String s, String[] a) {
            return 0;
        }

        @Override
        public int delete(Uri uri, String s, String[] a) {
            return 0;
        }

        @Override
        public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            try {
                int i = Integer.parseInt(uri.getLastPathSegment());
                File f = new File(getContext().getCacheDir(), "test" + i + ".png");
                try (FileOutputStream out = new FileOutputStream(f)) {
                    art(i).compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
            } catch (Exception e) {
                throw new FileNotFoundException();
            }
        }
    }
}
