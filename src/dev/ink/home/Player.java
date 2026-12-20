package dev.ink.home;

import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.appwidget.AppWidgetHostView;
import android.content.Intent;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Build;
import android.view.*;
import android.widget.*;
import static android.media.MediaMetadata.*;
import static android.view.KeyEvent.*;
import static dev.ink.home.Ui.*;

/** Playback controls and metadata on the Widgets workspace. */
final class Player implements Sources.Listener {
    private final Home a;
    private final Ui u;
    private final Runnable changed;
    private final Sources sources;
    private final Cover cover;
    private MediaController controller;
    private String app, title, artist;
    private long actions;
    private boolean visible;

    Player(Home a, Runnable changed) {
        this.a = a;
        this.u = a.u;
        this.changed = changed;
        sources = new Sources(a, this);
        cover = new Cover(a);
    }

    void refresh() {
        reset();
        sources.start();
        if (!visible)
            changed.run();
    }

    void stop() {
        sources.stop();
        reset();
        changed.run();
    }

    private void reset() {
        visible = false;
        controller = null;
        app = title = artist = null;
        actions = 0;
        cover.clear();
    }

    private static String first(CharSequence... choices) {
        for (CharSequence choice : choices)
            if (choice != null) {
                String s = choice.toString().trim();
                if (!s.isEmpty())
                    return s;
            }
        return "";
    }

    @Override
    public void playing(MediaController source, PlaybackState state, MediaMetadata data) {
        if (!a.running)
            return;
        controller = source;
        visible = true;
        actions = state.getActions();
        app = a.appName(source.getPackageName());
        title = app;
        artist = "Playing";
        if (data != null)
            try {
                MediaDescription d = data.getDescription();
                title = first(data.getText(METADATA_KEY_DISPLAY_TITLE),
                        data.getText(METADATA_KEY_TITLE), d.getTitle(), app);
                artist = first(data.getText(METADATA_KEY_DISPLAY_SUBTITLE),
                        data.getText(METADATA_KEY_ARTIST), data.getText(METADATA_KEY_ALBUM_ARTIST),
                        d.getSubtitle(), app);
                if (artist.equals(title))
                    artist = title.equals(app) ? "Playing" : app;
            } catch (RuntimeException ignored) {
            }
        cover.load(data, changed);
        changed.run();
    }

    @Override
    public void anonymous(boolean audible) {
        reset();
        visible = audible;
        if (audible) {
            title = "Now playing";
            artist = "Media sources";
        }
        changed.run();
    }

    private void open() {
        if (!visible)
            return;
        if (controller == null) {
            settings();
            return;
        }
        // Only follow the session UI after an explicit tap on the artwork/title.
        try {
            PendingIntent pi = controller.getSessionActivity();
            if (pi != null && (Build.VERSION.SDK_INT < 31 || pi.isActivity())) {
                if (Build.VERSION.SDK_INT >= 34) {
                    ActivityOptions opts = ActivityOptions.makeBasic();
                    opts.setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                    pi.send(a, 0, null, null, null, null, opts.toBundle());
                } else
                    pi.send();
                return;
            }
        } catch (PendingIntent.CanceledException | RuntimeException ignored) {
        }
        openPackage(controller.getPackageName());
    }

    private void openPackage(String pkg) {
        if (pkg != null)
            try {
                Intent intent = a.getPackageManager().getLaunchIntentForPackage(pkg);
                if (intent != null && a.launch(intent))
                    return;
                if (Build.VERSION.SDK_INT >= 33) {
                    a.getPackageManager().getLaunchIntentSenderForPackage(pkg).sendIntent(
                            a, 0, null, null, null);
                    return;
                }
            } catch (Exception ignored) {
            }
        a.toast("Player unavailable");
    }

    private void command(int key) {
        if (!visible)
            return;
        if (controller == null) {
            sources.mediaKey(key);
            return;
        }
        try {
            MediaController.TransportControls controls = controller.getTransportControls();
            if (key == KEYCODE_MEDIA_PREVIOUS)
                controls.skipToPrevious();
            else if (key == KEYCODE_MEDIA_NEXT)
                controls.skipToNext();
            else
                controls.pause();
        } catch (RuntimeException e) {
            refresh();
        }
    }

    private ImageView thumbnail() {
        ImageView image = new ImageView(a);
        image.setBackground(u.shape(0xff292929, 0, 15));
        image.setClipToOutline(true);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (cover.image() != null) {
            image.setImageBitmap(cover.image());
        } else {
            image.setImageResource(R.drawable.ic_music);
            image.setColorFilter(WHITE);
            u.pad(image, 12, 12);
        }
        return image;
    }

    private boolean widget(LinearLayout holder) {
        int id = a.widgets.mediaId();
        if (id < 0)
            return false;
        try {
            AppWidgetHostView v = a.widgets.view(id, a.contentWidth);
            if (v == null)
                return false;
            if (v.getParent() instanceof ViewGroup)
                ((ViewGroup) v.getParent()).removeView(v);
            FrameLayout frame = new FrameLayout(a);
            frame.setBackground(u.shape(TILE, 0, 24));
            frame.setClipToOutline(true);
            frame.addView(v, FULL, FULL);
            frame.setOnClickListener(
                    x -> openPackage(v.getAppWidgetInfo().provider.getPackageName()));
            Ui.mono(frame);
            u.add(holder, frame, FULL, a.widgets.height(id));
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    void bind(LinearLayout holder) {
        holder.removeAllViews();
        holder.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible)
            return;
        u.gap(holder, 12);
        if (controller == null && widget(holder))
            return;
        boolean prev = controller == null || (actions & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0;
        boolean next = controller == null || (actions & PlaybackState.ACTION_SKIP_TO_NEXT) != 0;
        boolean compact =
                a.contentWidth < 310 || a.getResources().getConfiguration().fontScale > 1.22f;
        boolean stacked = compact && (prev || next);
        LinearLayout card = u.add(holder, stacked ? u.col() : u.row(), FULL, FIT);
        card.setBackground(u.ripple(TILE, 0, 24));
        card.setPadding(u.dp(11), u.dp(11), u.dp(7), u.dp(11));
        card.setOnClickListener(v -> open());
        card.setOnLongClickListener(v -> {
            settings();
            return true;
        });
        card.setContentDescription(controller == null
                        ? "Choose media sources"
                        : "Open " + app + " · " + title + " · " + artist);
        LinearLayout info = u.row();
        if (stacked)
            u.add(card, info, FULL, FIT);
        else
            u.add(card, info, 0, FIT, 1);
        u.add(info, thumbnail(), 48, 48);
        u.gap(info, 12);
        LinearLayout labels = u.add(info, u.col(), 0, FIT, 1);
        TextView name = u.add(labels, u.text(title, 15, WHITE, MEDIUM), FULL, FIT);
        name.setSingleLine(false);
        name.setMaxLines(2);
        u.gap(labels, 3);
        u.add(labels, u.text(artist, 13, SUB, NORMAL), FULL, FIT);
        u.gap(info, 5);
        Ui.mono(info);
        LinearLayout buttons = u.row();
        if (stacked) {
            u.gap(card, 9);
            buttons.setGravity(Gravity.CENTER);
            u.add(card, buttons, FULL, 48);
        } else
            u.add(card, buttons, FIT, 48);
        int skip = stacked ? 60 : 42;
        if (prev)
            u.add(buttons,
                    u.action(R.drawable.ic_previous, "Previous",
                            () -> command(KEYCODE_MEDIA_PREVIOUS)),
                    skip, 48);
        ImageView pause =
                u.action(R.drawable.ic_pause, "Pause", () -> command(KEYCODE_MEDIA_PAUSE));
        pause.setBackground(u.ripple(WHITE, 0, 24));
        pause.setColorFilter(BLACK);
        u.add(buttons, pause, 44, 44);
        if (next)
            u.add(buttons, u.action(R.drawable.ic_next, "Next", () -> command(KEYCODE_MEDIA_NEXT)),
                    skip, 48);
    }

    String summary() {
        if (a.widgets.mediaId() >= 0)
            return "Player widget connected";
        return a.option("directMedia", true) ? "Compatible players" : "Basic controls";
    }

    void settings() {
        LinearLayout view = u.col();
        u.heading(view, "Media sources", a::showSettings);
        u.gap(view, 12);
        u.add(view,
                u.body("During playback, the card appears on Widgets only. Tap its title or "
                       + "artwork to open the player."),
                FULL, FIT);
        u.section(view, "Direct connection");
        boolean direct = a.option("directMedia", true);
        LinearLayout row = u.item(view, R.drawable.ic_music, "Compatible players", null, 0, () -> {
            a.toggle("directMedia", true);
            a.syncMedia();
            settings();
        });
        u.add(row, u.text(direct ? "ON" : "OFF", 13, direct ? WHITE : MUTED, MONO), FIT, FIT);
        u.add(view,
                u.body("Ask compatible players for track details while Widgets is open. Some apps "
                       + "share only playback controls."),
                FULL, FIT);
        u.section(view, "Player widget");
        int id = a.widgets.mediaId();
        if (id >= 0) {
            u.item(view, R.drawable.ic_widgets, a.widgets.label(id), "Change player widget",
                    R.drawable.ic_right, a::pickPlayerWidget);
            u.item(view, R.drawable.ic_close, "Remove player widget", null, 0, () -> {
                a.widgets.remove(id);
                settings();
            });
        } else {
            u.item(view, R.drawable.ic_widgets, "Choose a player widget",
                    "Use when track details are unavailable", R.drawable.ic_plus,
                    a::pickPlayerWidget);
        }
        u.gap(view, 22);
        a.overlay(view, Home.SOURCES, true);
    }
}
