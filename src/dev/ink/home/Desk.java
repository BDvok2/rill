package dev.ink.home;

import android.appwidget.*;
import android.graphics.Rect;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static dev.ink.home.Ui.*;

final class Desk {
    private final Home a;
    private final Ui u;
    private LinearLayout player;
    private final List<View> hosted = new ArrayList<>();

    Desk(Home home) {
        a = home;
        u = a.u;
    }

    void detach() {
        player = null;
        hosted.clear();
    }

    boolean touchesWidget(float x, float y) {
        Rect area = new Rect();
        for (View v : hosted)
            if (v.getGlobalVisibleRect(area) && area.contains((int) x, (int) y))
                return true;
        return false;
    }

    private boolean owns(View v, float x, float y) {
        Rect area = new Rect();
        if (!v.getGlobalVisibleRect(area) || !area.contains((int) x, (int) y))
            return false;
        if (v instanceof SeekBar || v.canScrollHorizontally(1) || v.canScrollHorizontally(-1))
            return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++)
                if (owns(g.getChildAt(i), x, y))
                    return true;
        }
        return false;
    }

    boolean ownsHorizontal(float x, float y) {
        for (View v : hosted)
            if (owns(v, x, y))
                return true;
        return false;
    }

    void showPlayer() {
        if (player != null)
            a.player.bind(player);
    }

    void workspace(LinearLayout host) {
        LinearLayout top = u.heading(host, "Widgets", null);
        ImageView add = u.action(R.drawable.ic_plus, "Add widget", this::pick);
        add.setBackground(u.ripple(WHITE, 0, 24));
        add.setColorFilter(BLACK);
        u.add(top, add, 48, 48);
        u.gap(top, 8);
        ImageView settings = u.action(R.drawable.ic_settings, "Launcher settings", this::settings);
        settings.setBackground(u.ripple(TILE, 0, 24));
        u.add(top, settings, 48, 48);
        player = u.add(host, u.col(), FULL, FIT);
        player.setPadding(0, 0, 0, u.dp(16));
        u.gap(host, 6);
        List<Integer> ids = a.widgets.ids();
        if (ids.isEmpty()) {
            LinearLayout empty = u.add(host, u.col(), FULL, FIT);
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            empty.setBackground(u.ripple(SURFACE, 0, 32));
            u.pad(empty, 16, 28);
            ImageView graphic = u.icon(R.drawable.ic_widgets, 32, WHITE);
            graphic.setBackground(u.shape(HIGH, 0, 22));
            u.add(empty, u.pad(graphic, 16, 16), 64, 64);
            u.gap(empty, 18);
            u.add(empty, u.text("Add a widget", 19, WHITE, MEDIUM), FIT, FIT);
            u.gap(empty, 6);
            TextView help = u.body("Choose from installed apps");
            help.setGravity(Gravity.CENTER);
            u.add(empty, help, FULL, FIT);
            u.click(empty, this::pick);
        }
        for (int id : ids) {
            LinearLayout title = u.add(host, u.row(), FULL, 56);
            u.add(title, u.cap(a.widgets.label(id)), 0, FULL, 1);
            u.add(title, u.action(R.drawable.ic_settings, "Edit widget", () -> edit(id)), 46, 46);
            try {
                AppWidgetHostView widget = a.widgets.view(id, a.contentWidth);
                if (widget == null)
                    throw new IllegalStateException();
                if (widget.getParent() instanceof ViewGroup)
                    ((ViewGroup) widget.getParent()).removeView(widget);
                FrameLayout frame = u.add(host, new FrameLayout(a), FULL, a.widgets.height(id));
                frame.setBackground(u.shape(TILE, 0, 26));
                frame.setClipToOutline(true);
                frame.addView(widget, FULL, FULL);
                Ui.mono(frame);
                hosted.add(frame);
            } catch (RuntimeException e) {
                u.item(host, 0, "Widget unavailable", "Tap to remove", R.drawable.ic_close,
                        () -> a.widgets.remove(id));
            }
            u.gap(host, 16);
        }
    }

    private void edit(int id) {
        LinearLayout view = u.col();
        u.heading(view, "Edit widget", a::closeOverlay);
        u.section(view, a.widgets.label(id));
        LinearLayout r = u.add(view, u.row(), FULL, 58);
        int[] val = {a.widgets.height(id)};
        TextView value = u.text(a.getString(R.string.height_dp, val[0]), 17, WHITE, MONO);
        value.setGravity(Gravity.CENTER);
        u.add(r, u.action(R.drawable.ic_smaller, "Shorter", () -> {
            val[0] = Math.max(48, val[0] - 24);
            value.setText(a.getString(R.string.height_dp, val[0]));
        }), 46, 46);
        u.add(r, value, 0, FULL, 1);
        u.add(r, u.action(R.drawable.ic_plus, "Taller", () -> {
            val[0] = Math.min(800, val[0] + 24);
            value.setText(a.getString(R.string.height_dp, val[0]));
        }), 46, 46);
        u.gap(view, 14);
        u.add(view, u.button("Save height", () -> a.widgets.resize(id, val[0])), FULL, 50);
        u.gap(view, 20);
        u.line(view);
        u.item(view, R.drawable.ic_close, "Remove widget", null, 0, () -> a.widgets.remove(id));
        a.overlay(view, Home.RESIZE, true);
    }

    private void pick() {
        pick(false);
    }

    void pick(boolean media) {
        LinearLayout view = u.col();
        u.heading(view, media ? "Player widget" : "Add widget",
                media ? a.player::settings : a::closeOverlay);
        u.gap(view, 8);
        Map<String, List<AppWidgetProviderInfo>> groups =
                new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (AppWidgetProviderInfo p : a.widgets.providers()) {
            if ((p.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) == 0)
                continue;
            if (Build.VERSION.SDK_INT >= 28
                    && (p.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER)
                            != 0)
                continue;
            String app = a.appName(p.provider.getPackageName());
            groups.computeIfAbsent(app, k -> new ArrayList<>()).add(p);
        }
        if (groups.isEmpty())
            u.add(view, u.body("No installed apps offer widgets."), FULL, FIT);
        for (Map.Entry<String, List<AppWidgetProviderInfo>> g : groups.entrySet()) {
            u.section(view, g.getKey());
            for (AppWidgetProviderInfo p : g.getValue()) {
                CharSequence label = p.loadLabel(a.getPackageManager());
                int w = Math.round(p.minWidth / u.density), h = Math.round(p.minHeight / u.density);
                u.item(view, 0, label == null ? g.getKey() : label.toString(),
                        w + " × " + h + " dp", R.drawable.ic_plus, () -> {
                            a.closeNow();
                            a.widgets.add(p, media);
                        });
            }
            u.gap(view, 12);
        }
        a.overlay(view, Home.PICKER, true);
    }

    void settings() {
        LinearLayout view = u.col();
        u.heading(view, "Rill", a::closeOverlay);
        u.item(view, R.drawable.ic_home, "Default launcher",
                a.isHome() ? "Rill is your home app" : "Set Rill as your home app",
                R.drawable.ic_arrow, a::chooseHome);
        u.section(view, "Home screen");
        u.item(view, R.drawable.ic_pin, "Pinned apps", "Hold an app name to pin or unpin it",
                R.drawable.ic_right, () -> {
                    a.closeNow();
                    a.page(0, false);
                    a.openDrawer(false);
                });
        u.item(view, R.drawable.ic_wall, "Black Home wallpaper",
                "Prevent wallpaper flashes on return", R.drawable.ic_right, a::confirmWallpaper);
        u.section(view, "Widgets");
        u.item(view, R.drawable.ic_widgets, "Widgets", null, R.drawable.ic_right, () -> {
            a.closeNow();
            a.page(1, true);
        });
        u.item(view, R.drawable.ic_music, "Media sources", a.player.summary(), R.drawable.ic_right,
                a.player::settings);
        u.section(view, "Gestures");
        TextView hint = u.body("Swipe up for apps or tap the search bar to type. Hold a name to "
                               + "pin, move or unpin it. Swipe sideways to switch pages.");
        u.add(view, u.pad(hint, 12, 0), FULL, FIT);
        u.gap(view, 28);
        a.overlay(view, Home.PREFS, true);
    }
}
