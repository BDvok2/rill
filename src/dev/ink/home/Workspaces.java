package dev.ink.home;

import android.content.*;
import android.content.pm.LauncherApps;
import android.os.*;
import android.widget.Toast;
import java.util.*;

/**
 * One ordered set of launch targets and an optional saved split per workspace.
 * Target IDs are the same profile-serial:component keys as Drawer pins, never task IDs.
 */
final class Workspaces {
    static final int COUNT = 9;
    private static final String ACTIVE = "workspace_active";
    private static final String APPS = "workspace_apps_";
    private static final String SPLIT = "workspace_pair_";
    static int generation;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("rill", Context.MODE_PRIVATE);
    }

    static int active(SharedPreferences p) {
        int n = p.getInt(ACTIVE, 1);
        return n >= 1 && n <= COUNT ? n : 1;
    }

    static List<String> apps(SharedPreferences p, int n) {
        String saved = p.getString(APPS + n, "");
        if (saved.isEmpty())
            return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(saved.split("\n")));
    }

    static String recent(SharedPreferences p) {
        List<String> list = apps(p, active(p));
        return list.isEmpty() ? null : list.get(0);
    }

    static String[] split(SharedPreferences p, int n) {
        String[] ids = p.getString(SPLIT + n, "").split("\n");
        return ids.length == 2 ? ids : null;
    }

    static void unpair(SharedPreferences p, int n) {
        p.edit().remove(SPLIT + n).apply();
    }

    private static void promote(List<String> list, String id) {
        list.remove(id);
        list.add(0, id);
    }

    static void forget(SharedPreferences p, int from, String id) {
        SharedPreferences.Editor edit = p.edit();
        List<String> list = apps(p, from);
        if (!list.remove(id))
            return;
        edit.putString(APPS + from, String.join("\n", list));
        String[] pair = split(p, from);
        if (pair != null && (pair[0].equals(id) || pair[1].equals(id)))
            edit.remove(SPLIT + from);
        edit.apply();
    }

    static void forgetPackage(SharedPreferences p, String prefix) {
        for (int n = 1; n <= COUNT; n++)
            for (String id : apps(p, n))
                if (id.startsWith(prefix))
                    forget(p, n, id);
    }

    private static ComponentName component(String id) {
        return ComponentName.unflattenFromString(id.substring(id.indexOf(':') + 1));
    }

    private static UserHandle profile(Context c, String id) {
        long serial = Long.parseLong(id.substring(0, id.indexOf(':')));
        return c.getSystemService(UserManager.class).getUserForSerialNumber(serial);
    }

    private static boolean local(Context c, String id) {
        return android.os.Process.myUserHandle().equals(profile(c, id));
    }

    static String label(Context c, String id) {
        ComponentName target = component(id);
        try {
            if (!local(c, id)) {
                UserHandle user = profile(c, id);
                if (user != null) {
                    for (android.content.pm.LauncherActivityInfo app :
                            c.getSystemService(LauncherApps.class)
                                    .getActivityList(target.getPackageName(), user))
                        if (target.equals(app.getComponentName()))
                            return app.getLabel() + " · Work";
                }
                return target.getPackageName() + " · Work";
            }
            return c.getPackageManager()
                    .getActivityInfo(target, 0)
                    .loadLabel(c.getPackageManager())
                    .toString();
        } catch (Exception unavailable) {
            return target.getPackageName();
        }
    }

    static boolean canPair(Context c, String first, String second) {
        return first != null && second != null && Build.VERSION.SDK_INT >= 32 && local(c, first)
                && local(c, second)
                && !component(first).getPackageName().equals(component(second).getPackageName());
    }

    static void launch(Context c, String id, boolean adjacent) {
        ComponentName target = component(id);
        if (!local(c, id)) {
            UserHandle user = profile(c, id);
            if (user == null || adjacent)
                throw new IllegalStateException();
            c.getSystemService(LauncherApps.class).startMainActivity(target, user, null, null);
            return;
        }
        // NEW_TASK reuses the app's task. Never clear it or force a new document.
        Intent i = Intent.makeMainActivity(target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (adjacent)
            i.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
        c.startActivity(i);
    }

    static void cancelPending() {
        generation++;
    }

    static void open(Context c, String id) {
        cancelPending();
        launch(c, id, false);
        SharedPreferences p = prefs(c);
        int n = active(p);
        List<String> list = apps(p, n);
        promote(list, id);
        p.edit().putString(APPS + n, String.join("\n", list)).apply();
    }

    static void pair(Context c, String first, String second) {
        if (!canPair(c, first, second))
            return;
        SharedPreferences p = prefs(c);
        int n = active(p);
        List<String> list = apps(p, n);
        promote(list, second);
        promote(list, first);
        p.edit().putString(APPS + n, String.join("\n", list))
                .putString(SPLIT + n, first + "\n" + second)
                .apply();
        restore(c, n);
    }

    static void activate(Context c, int n) {
        cancelPending();
        SharedPreferences p = prefs(c);
        p.edit().putInt(ACTIVE, n).apply();
        WorkspaceHandle.update();
    }

    static void restore(Context c, int n) {
        activate(c, n);
        SharedPreferences p = prefs(c);
        String[] pair = split(p, n);
        String first = recent(p);
        if (first == null) {
            if (!(c instanceof Home))
                home(c);
            return;
        }
        try {
            if (pair == null || !canPair(c, pair[0], pair[1])) {
                open(c, first);
                return;
            }
            c.startActivity(new Intent(c, SplitLaunch.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_MULTIPLE_TASK));
        } catch (RuntimeException unavailable) {
            Toast.makeText(c, "App unavailable", Toast.LENGTH_SHORT).show();
        }
    }

    private static void home(Context c) {
        c.startActivity(new Intent(c, Home.class)
                        .setAction(Intent.ACTION_MAIN)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }
}
