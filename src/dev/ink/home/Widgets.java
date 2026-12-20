package dev.ink.home;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Owns the launcher's widget IDs and the bind/configuration transaction. */
final class Widgets {
    private static final int HOST_ID = 7312;
    private static final int BIND = 400, CONFIGURE = 401;
    private final Activity activity;
    private final Runnable changed;
    private final AppWidgetManager manager;
    private final AppWidgetHost host;
    private final SharedPreferences prefs;
    private final Map<Integer, AppWidgetHostView> views = new HashMap<>();

    Widgets(Activity activity, Runnable changed) {
        this.activity = activity;
        this.changed = changed;
        manager = AppWidgetManager.getInstance(activity);
        host = new AppWidgetHost(activity, HOST_ID);
        prefs = activity.getSharedPreferences("launcher_widgets", Activity.MODE_PRIVATE);
    }

    void start() {
        host.startListening();
    }

    void stop() {
        host.stopListening();
    }

    List<AppWidgetProviderInfo> providers() {
        return new ArrayList<>(manager.getInstalledProviders());
    }

    void add(AppWidgetProviderInfo provider, boolean media) {
        if (provider == null)
            return;
        int stale = prefs.getInt("pending", -1);
        if (stale != -1)
            discard(stale);
        int id;
        try {
            id = host.allocateAppWidgetId();
        } catch (RuntimeException e) {
            failed();
            return;
        }
        prefs.edit().putInt("pending", id).putBoolean("pendingMedia", media).apply();
        try {
            if (manager.bindAppWidgetIdIfAllowed(id, provider.provider)) {
                configureOrFinish(id);
            } else {
                Intent intent = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
                intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
                intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider);
                activity.startActivityForResult(intent, BIND);
            }
        } catch (RuntimeException e) {
            discard(id);
            failed();
        }
    }

    boolean result(int requestCode, int resultCode, Intent data) {
        if (requestCode != BIND && requestCode != CONFIGURE)
            return false;
        int id = prefs.getInt("pending", -1);
        if (id == -1)
            return true;
        int returned =
                data == null ? id : data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        if (resultCode != Activity.RESULT_OK || returned != id) {
            discard(id);
        } else if (requestCode == BIND) {
            configureOrFinish(id);
        } else {
            finish(id);
        }
        return true;
    }

    private void configureOrFinish(int id) {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        if (info == null) {
            discard(id);
            return;
        }
        if (info.configure == null) {
            finish(id);
            return;
        }
        try {
            host.startAppWidgetConfigureActivityForResult(activity, id, 0, CONFIGURE, null);
        } catch (RuntimeException e) {
            discard(id);
            failed();
        }
    }

    private void finish(int id) {
        if (manager.getAppWidgetInfo(id) == null) {
            discard(id);
            return;
        }
        SharedPreferences.Editor edit = prefs.edit().remove("pending").remove("pendingMedia");
        if (prefs.getBoolean("pendingMedia", false)) {
            int old = mediaId();
            edit.putInt("media", id).apply();
            if (old >= 0 && old != id)
                release(old);
        } else {
            List<Integer> all = ids();
            if (!all.contains(id))
                all.add(id);
            save(all, edit);
        }
        changed.run();
    }

    private void failed() {
        android.widget.Toast
                .makeText(activity, "Widget could not be added", android.widget.Toast.LENGTH_SHORT)
                .show();
    }

    private void discard(int id) {
        release(id);
        prefs.edit().remove("pending").remove("pendingMedia").apply();
        changed.run();
    }

    List<Integer> ids() {
        List<Integer> result = new ArrayList<>();
        String stored = prefs.getString("ids", "");
        for (String item : stored.split(",")) {
            try {
                int id = Integer.parseInt(item);
                if (!result.contains(id))
                    result.add(id);
            } catch (NumberFormatException ignored) {
            }
        }
        return result;
    }

    private void save(List<Integer> ids, SharedPreferences.Editor editor) {
        StringBuilder value = new StringBuilder();
        for (int id : ids) {
            if (value.length() != 0)
                value.append(',');
            value.append(id);
        }
        editor.putString("ids", value.toString()).apply();
    }

    AppWidgetHostView view(int id, int widthDp) {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        if (info == null || (id != mediaId() && !ids().contains(id)))
            return null;
        AppWidgetHostView view = views.get(id);
        if (view == null) {
            view = host.createView(activity, id, info);

            views.put(id, view);
        }
        view.updateAppWidgetSize(null, widthDp, height(id), widthDp, height(id));
        return view;
    }

    String label(int id) {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        if (info == null)
            return "Widget";
        CharSequence label = info.loadLabel(activity.getPackageManager());
        return label == null ? "Widget" : label.toString();
    }

    int height(int id) {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        int defaultHeight = info == null
                ? 120
                : Math.max(48,
                          (int) Math.ceil(info.minHeight
                                  / activity.getResources().getDisplayMetrics().density));
        return prefs.getInt("height_" + id, Math.min(800, defaultHeight + 16));
    }

    void resize(int id, int heightDp) {
        if (!ids().contains(id))
            return;
        prefs.edit().putInt("height_" + id, Math.max(48, Math.min(800, heightDp))).apply();
        changed.run();
    }

    int mediaId() {
        return prefs.getInt("media", -1);
    }

    private void release(int id) {
        views.remove(id);
        try {
            host.deleteAppWidgetId(id);
        } catch (RuntimeException ignored) {
        }
    }

    void remove(int id) {
        if (id < 0)
            return;
        if (id == mediaId()) {
            prefs.edit().remove("media").apply();
        } else {
            List<Integer> all = ids();
            if (!all.remove(Integer.valueOf(id)))
                return;
            save(all, prefs.edit().remove("height_" + id));
        }
        release(id);
        changed.run();
    }
}
