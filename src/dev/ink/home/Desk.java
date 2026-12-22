package dev.ink.home;

import android.widget.*;
import static dev.ink.home.Ui.*;

final class Desk {
    private final Home a;
    private final Ui u;

    Desk(Home home) {
        a = home;
        u = a.u;
    }

    void settings() {
        LinearLayout view = u.col();
        u.heading(view, "Rill", a::closeOverlay);
        u.item(view, R.drawable.ic_home, "Default launcher",
                a.isHome() ? "Rill is your home app" : "Set Rill as your home app",
                R.drawable.ic_arrow, a::chooseHome);
        u.section(view, "Home screen");
        u.item(view, R.drawable.ic_grid, "Workspace handle",
                WorkspaceHandle.enabled(a) ? "On · Manage handle" : "Show above other apps",
                R.drawable.ic_right, a::handleSettings);
        u.item(view, R.drawable.ic_pin, "Pinned apps", "Hold an app name to pin or unpin it",
                R.drawable.ic_right, () -> {
                    a.closeNow();
                    a.openDrawer(false);
                });
        u.item(view, R.drawable.ic_wall, "Black Home wallpaper",
                "Prevent wallpaper flashes on return", R.drawable.ic_right, a::confirmWallpaper);
        u.section(view, "Gestures");
        TextView hint = u.body("Swipe up for apps or tap the search bar to type. Hold a name to "
                + "pin, move or unpin it. Swipe sideways for the next workspace.");
        u.add(view, u.pad(hint, 12, 0), FULL, FIT);
        u.gap(view, 28);
        a.overlay(view, Home.PREFS, true);
    }
}
