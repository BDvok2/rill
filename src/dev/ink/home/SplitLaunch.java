package dev.ink.home;

import android.app.*;
import android.content.SharedPreferences;
import android.os.*;
import android.widget.Toast;
import java.util.Arrays;

/** Android needs an Activity launch source (not a Service) to honor LAUNCH_ADJACENT. */
public final class SplitLaunch extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        SharedPreferences p = Workspaces.prefs(this);
        int n = Workspaces.active(p);
        String[] pair = Workspaces.split(p, n);
        if (saved != null || pair == null || !Workspaces.canPair(this, pair[0], pair[1])) {
            finishAndRemoveTask();
            return;
        }
        int request = Workspaces.generation;
        try {
            Workspaces.launch(this, pair[0], false);
        } catch (RuntimeException unavailable) {
            fail();
            return;
        }
        main.postDelayed(() -> {
            if (request == Workspaces.generation && Workspaces.active(p) == n
                    && Arrays.equals(Workspaces.split(p, n), pair)
                    && !getSystemService(KeyguardManager.class).isKeyguardLocked()) {
                try {
                    Workspaces.launch(this, pair[1], true);
                } catch (RuntimeException unavailable) {
                    fail();
                    return;
                }
            }
            finishAndRemoveTask();
        }, 550);
    }

    private void fail() {
        Toast.makeText(this, "Couldn’t open this pair", Toast.LENGTH_SHORT).show();
        finishAndRemoveTask();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
