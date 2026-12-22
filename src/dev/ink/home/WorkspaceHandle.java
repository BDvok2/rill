package dev.ink.home;

import android.app.*;
import android.content.*;
import android.graphics.PixelFormat;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.lang.ref.WeakReference;
import static android.view.WindowManager.LayoutParams.*;
import static dev.ink.home.Ui.*;

/** User-started, visible foreground service. Only its small tab receives touches when collapsed. */
public final class WorkspaceHandle extends Service {
    private static final String ENABLED = "spaces_handle";
    private static final String CHANNEL = "workspace_handle";
    private static WeakReference<WorkspaceHandle> instance = new WeakReference<>(null);
    private static boolean atHome;
    private WindowManager wm;
    private TextView tab;
    private Dialog panel;
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                if (panel != null)
                    panel.dismiss();
                tab.setVisibility(View.GONE);
                Workspaces.cancelPending();
            } else
                refresh();
        }
    };

    static boolean enabled(Context c) {
        return Workspaces.prefs(c).getBoolean(ENABLED, false) && Settings.canDrawOverlays(c);
    }

    static void requested(Home a, boolean on) {
        Workspaces.prefs(a).edit().putBoolean(ENABLED, on).apply();
    }

    static void enable(Home a, boolean on) {
        requested(a, on);
        Intent i = new Intent(a, WorkspaceHandle.class);
        if (!on)
            a.stopService(i);
        else
            try {
                a.startForegroundService(i);
            } catch (RuntimeException e) {
                Workspaces.prefs(a).edit().putBoolean(ENABLED, false).apply();
                a.toast("Could not start the workspace handle");
            }
    }

    static void home(Home a, boolean visible) {
        atHome = visible;
        WorkspaceHandle service = instance.get();
        if (service != null) {
            if (visible && service.panel != null)
                service.panel.dismiss();
            service.refresh();
        } else if (visible && enabled(a))
            enable(a, true);
    }

    static void update() {
        WorkspaceHandle service = instance.get();
        if (service != null)
            service.refresh();
    }

    private void refresh() {
        if (tab == null)
            return;
        boolean hide = atHome || panel != null
                || getSystemService(KeyguardManager.class).isKeyguardLocked();
        tab.setVisibility(hide ? View.GONE : View.VISIBLE);
        int n = Workspaces.active(Workspaces.prefs(this));
        tab.setText(String.valueOf(n));
        tab.setContentDescription("Switch workspace " + n);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = new WeakReference<>(this);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Workspace handle", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, WorkspaceHandle.class).setAction("stop"),
                PendingIntent.FLAG_IMMUTABLE);
        startForeground(14,
                new Notification.Builder(this, CHANNEL)
                        .setSmallIcon(R.drawable.ic_grid)
                        .setContentTitle("Rill workspaces")
                        .setContentText("Tap the top-center tab to switch apps.")
                        .setContentIntent(open)
                        .setOngoing(true)
                        .addAction(new Notification.Action.Builder(null, "Turn off", stop).build())
                        .build());
        if (!enabled(this)) {
            stopSelf();
            return;
        }
        Ui u = new Ui(this);
        wm = getSystemService(WindowManager.class);
        tab = WorkspaceBar.handle(u);
        tab.setOnClickListener(v -> {
            if (panel != null || getSystemService(KeyguardManager.class).isKeyguardLocked())
                return;
            Workspaces.cancelPending();
            try {
                panel = WorkspaceBar.show(this, true);
                panel.setOnDismissListener(d -> {
                    panel = null;
                    refresh();
                });
                refresh();
            } catch (RuntimeException unavailable) {
                stopSelf();
            }
        });
        WindowManager.LayoutParams lp =
                new WindowManager.LayoutParams(u.dp(48), u.dp(28), TYPE_APPLICATION_OVERLAY,
                        FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = u.dp(3);
        lp.setTitle("Rill workspace handle");
        IntentFilter events = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        events.addAction(Intent.ACTION_USER_PRESENT);
        events.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screen, events);
        refresh();
        try {
            wm.addView(tab, lp);
        } catch (RuntimeException denied) {
            Workspaces.prefs(this).edit().putBoolean(ENABLED, false).apply();
            stopSelf();
        }
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        if (i != null && "stop".equals(i.getAction())) {
            Workspaces.prefs(this).edit().putBoolean(ENABLED, false).apply();
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public void onDestroy() {
        instance.clear();
        if (panel != null)
            panel.dismiss();
        if (tab != null) {
            unregisterReceiver(screen);
            if (tab.isAttachedToWindow())
                wm.removeViewImmediate(tab);
        }
        super.onDestroy();
    }
}
