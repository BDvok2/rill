package dev.ink.home;

import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import static dev.ink.home.Ui.*;
import static android.view.Gravity.*;

public final class Home extends Activity {
    static final int NONE = 0, APPS = 1, PREFS = 2;
    Ui u;
    SharedPreferences prefs;
    Drawer drawer;
    Desk desk;
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    final Handler main = new Handler(Looper.getMainLooper());
    private FrameLayout root, body, sheet;
    private LinearLayout base, rail;
    private TextView selector;
    private View dim;
    private TextView time, date;
    private View homePage;
    private ScrollView scroll;
    private TextView preview;
    private Dialog panel;
    private View searchBar;
    private Motion motion;
    int layer = NONE, side, contentWidth;
    private boolean awaitingOverlay, settingWallpaper;
    private int keyboardInset;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                if (layer == APPS)
                    closeNow();
            } else
                updateClock();
        }
    };

    void toast(String label) {
        Toast.makeText(this, label, Toast.LENGTH_SHORT).show();
    }

    boolean launch(Intent intent) {
        try {
            startActivity(intent);
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    void openSettings(String action) {
        if (!launch(new Intent(action)) && !launch(new Intent(Settings.ACTION_SETTINGS)))
            toast("Settings unavailable");
    }

    void chooseHome() {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager rm = getSystemService(RoleManager.class);
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)
                    && !rm.isRoleHeld(RoleManager.ROLE_HOME)
                    && launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME)))
                return;
        }
        openSettings(Settings.ACTION_HOME_SETTINGS);
    }

    boolean isHome() {
        android.content.pm.ResolveInfo r = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null
                && getPackageName().equals(r.activityInfo.packageName);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // The launcher window itself is never transparent, including its first frame.
        Window w = getWindow();
        w.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
        w.setBackgroundDrawable(new ColorDrawable(BLACK));
        w.setNavigationBarColor(BLACK);
        w.setStatusBarColor(BLACK);
        u = new Ui(this);
        prefs = getSharedPreferences("rill", MODE_PRIVATE);
        int width = getResources().getConfiguration().screenWidthDp;
        side = Math.max(width >= 400 ? 24 : 18, (width - 580) / 2);
        contentWidth = width - side * 2;
        awaitingOverlay = state != null && state.getBoolean("awaitingOverlay");
        drawer = new Drawer(this);
        desk = new Desk(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(BLACK);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        base = u.col();
        root.addView(base, FULL, FULL);
        FrameLayout bar = u.add(base, new FrameLayout(this), FULL, 56);
        selector = WorkspaceBar.handle(u);
        selector.setOnClickListener(v -> showSpaces());
        bar.addView(selector, new FrameLayout.LayoutParams(u.dp(52), u.dp(30), CENTER));
        bar.setOnLongClickListener(v -> {
            desk.settings();
            return true;
        });
        body = u.add(base, new FrameLayout(this), FULL, 0, 1);
        dim = new View(this);
        dim.setBackgroundColor(BLACK);
        dim.setVisibility(View.GONE);
        root.addView(dim, FULL, FULL);
        dim.setOnClickListener(v -> closeOverlay());
        sheet = new FrameLayout(this);
        GradientDrawable surface = u.shape(SURFACE, 0, 0);
        float r = u.dp(32);
        surface.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(surface);
        sheet.setClipToOutline(true);
        sheet.setClickable(true);
        sheet.setVisibility(View.GONE);
        FrameLayout.LayoutParams panel = new FrameLayout.LayoutParams(FULL, FULL);
        panel.topMargin = u.dp(8);
        root.addView(sheet, panel);
        homePage = homePage();
        body.addView(homePage, FULL, FULL);
        preview = u.text("", 66, WHITE, NORMAL);
        preview.setGravity(CENTER);
        body.addView(preview, FULL, FULL);
        motion = new Motion(this);
        renderPages(0);
        setContentView(root);
        bars();
        drawer.load();
    }

    private void bars() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarContrastEnforced(false);
            w.setStatusBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowManager.LayoutParams p = w.getAttributes();
            p.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            w.setAttributes(p);
            root.setOnApplyWindowInsetsListener((v, in) -> {
                Insets safe = in.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                keyboardInset =
                        Math.max(0, in.getInsets(WindowInsets.Type.ime()).bottom - safe.bottom);
                if (sheet.getPaddingBottom() != keyboardInset)
                    sheet.setPadding(
                            sheet.getPaddingLeft(), 0, sheet.getPaddingRight(), keyboardInset);
                return WindowInsets.CONSUMED;
            });
        }
    }

    private void updateClock() {
        if (time == null)
            return;
        Date now = new Date();
        Locale locale = Locale.getDefault();
        time.setText(new SimpleDateFormat("HH:mm", locale).format(now));
        String pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd");
        date.setText(new SimpleDateFormat(pattern, locale).format(now));
    }

    private View homePage() {
        int width = getResources().getConfiguration().screenWidthDp;
        int height = getResources().getConfiguration().screenHeightDp;
        boolean wide = width >= 550 && width > height * 1.22;
        boolean small = !wide && height < 640;
        int inset = wide ? Math.max(22, (width - 990) / 2) : side;
        LinearLayout frame = wide ? u.row() : u.col();
        frame.setPadding(u.dp(inset), 0, u.dp(inset), u.dp(wide || small ? 10 : 18));
        LinearLayout content = u.col(), dial = content, tray = frame;
        if (wide) {
            dial = u.add(frame, u.col(), 0, FIT, .44f);
            u.gap(frame, 26);
            tray = u.add(frame, u.col(), 0, FULL, .56f);
            content.setGravity(CENTER_VERTICAL);
        } else
            u.add(content, new Space(this), 0, 8, .39f);
        scroll = u.add(tray, u.scroll(content), FULL, 0, 1);
        scroll.setFillViewport(true);
        frame.setOnLongClickListener(v -> {
            desk.settings();
            return true;
        });
        content.setOnLongClickListener(v -> {
            desk.settings();
            return true;
        });
        int size = Math.max(38,
                Math.min(wide ? 104
                                : small ? 84
                                        : 126,
                        Math.round((wide ? width * .36f : contentWidth) * .355f)));
        time = u.add(dial, u.text("", size, WHITE, NORMAL), FULL, FIT);
        time.setGravity(CENTER);
        time.setLetterSpacing(-.032f);
        time.setAutoSizeTextTypeUniformWithConfiguration(
                32, size, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
        time.setOnClickListener(v -> {
            if (!launch(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)))
                toast("No clock app available");
        });
        time.setOnLongClickListener(v -> {
            desk.settings();
            return true;
        });
        u.tactile(time, .975f);
        date = u.add(dial, u.text("", 18, SUB, MEDIUM), FULL, 36);
        date.setTextLocale(Locale.getDefault());
        date.setGravity(CENTER);
        date.setLetterSpacing(-.012f);
        date.setAutoSizeTextTypeUniformWithConfiguration(
                11, 18, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        date.setTranslationY(-u.dp(4));
        updateClock();
        if (!wide)
            u.add(content, new Space(this), 0, small ? 10 : 24, .61f);
        rail = u.add(content, u.col(), FULL, FIT);
        // Reserve space during initial app indexing. No layout jump on cold start.
        rail.setMinimumHeight(u.dp(48 * drawer.initialRows()));
        u.gap(tray, wide || small ? 10 : 20);
        LinearLayout search = u.add(tray, u.row(), FULL, 62);
        search.setBackground(u.ripple(TILE, 0, 32));
        search.setPadding(u.dp(20), 0, u.dp(7), 0);
        u.add(search, u.icon(R.drawable.ic_search, 24, TEXT), 24, 24);
        u.gap(search, 13);
        TextView hint = u.add(search, u.text("Search apps & web", 16, TEXT, NORMAL), 0, FULL, 1);
        hint.setAutoSizeTextTypeUniformWithConfiguration(
                12, 16, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        ImageView all = u.action(R.drawable.ic_grid, "All apps", () -> openDrawer(false));
        all.setColorFilter(TEXT);
        u.pad(all, 14, 14);
        u.add(search, all, 48, 48);
        u.click(search, () -> openDrawer(true));
        searchBar = search;
        return frame;
    }

    void renderPins() {
        drawer.pins(rail);
    }

    private int neighbor(int direction) {
        return 1 + Math.floorMod(Workspaces.active(prefs) - 1 - direction, Workspaces.COUNT);
    }

    void renderPages(float offset) {
        int width = body.getWidth();
        homePage.setTranslationX(offset * width);
        preview.setVisibility(offset == 0 ? View.INVISIBLE : View.VISIBLE);
        if (offset == 0)
            return;
        int direction = offset < 0 ? -1 : 1;
        String number = String.valueOf(neighbor(direction));
        if (!number.contentEquals(preview.getText()))
            preview.setText(number);
        preview.setTranslationX((offset - direction) * width);
    }

    void finishPage(int direction) {
        renderPages(0);
        if (direction != 0) {
            int n = neighbor(direction);
            Workspaces.restore(this, n);
            selector.setText(String.valueOf(Workspaces.active(prefs)));
            scroll.scrollTo(0, 0);
        }
    }

    void showSpaces() {
        if (panel != null)
            return;
        Workspaces.cancelPending();
        panel = WorkspaceBar.show(this, false);
        panel.setOnDismissListener(d -> {
            panel = null;
            selector.setText(String.valueOf(Workspaces.active(prefs)));
        });
    }

    void handleSettings() {
        boolean on = WorkspaceHandle.enabled(this);
        Ui.Menu menu = u.new Menu("Workspace handle");
        u.add(menu.entries,
                u.pad(u.body("A small number below the status bar opens all nine workspaces while "
                              + "you use other apps. This uses Android’s “Display over other apps” "
                              + "permission and runs a foreground service. Rill doesn’t read your "
                              + "screen."),
                        10, 0),
                FULL, FIT);
        u.gap(menu.entries, 18);
        u.add(menu.entries, u.button(on ? "Turn off" : "Enable handle", () -> {
            menu.dialog.dismiss();
            if (on || Settings.canDrawOverlays(this)) {
                WorkspaceHandle.enable(this, !on);
                if (layer == PREFS)
                    desk.settings();
            } else {
                awaitingOverlay = true;
                if (!launch(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            android.net.Uri.parse("package:" + getPackageName())))) {
                    awaitingOverlay = false;
                    toast("Overlay settings unavailable");
                }
            }
        }), FULL, 52);
        menu.show();
    }

    int pageWidth() {
        return Math.max(1, body.getWidth());
    }

    int height() {
        return Math.max(1, base.getHeight());
    }

    boolean onSearch(float x, float y) {
        Rect box = new Rect();
        return searchBar.getGlobalVisibleRect(box) && box.contains((int) x, (int) y);
    }

    boolean atBottom() {
        return !scroll.canScrollVertically(1);
    }

    boolean canScroll(int direction) {
        return scroll.canScrollVertically(direction);
    }

    void feedback() {
        selector.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    void openDrawer(boolean focus) {
        if (layer != NONE)
            return;
        drawer.open();
        motion.show(focus);
    }

    void overlay(View view, int kind, boolean scrolling) {
        boolean fresh = layer == NONE;
        if (layer == APPS && kind != APPS) {
            hideKeyboard();
            drawer.detach();
        }
        layer = kind;
        sheet.removeAllViews();
        sheet.setVisibility(View.VISIBLE);
        dim.setVisibility(View.VISIBLE);
        base.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        int x = u.dp(Math.max(14, side - 3));
        sheet.setPadding(x, 0, x, keyboardInset);
        View content = scrolling ? u.scroll(view) : view;
        sheet.addView(content, FULL, FULL);
        if (fresh)
            renderSheet(0);
        if (kind != APPS) {
            if (fresh)
                motion.show(false);
            else {
                renderSheet(1);
                content.setTranslationX(u.dp(24));
                content.animate().translationX(0).setDuration(235).setInterpolator(Ui.EASE).start();
            }
        }
    }

    void renderSheet(float progress) {
        sheet.setTranslationY((1 - progress) * height());
        dim.setAlpha(progress * .76f);
        base.setVisibility(progress >= 1 ? View.INVISIBLE : View.VISIBLE);
        base.setScaleX(1 - .045f * progress);
        base.setScaleY(1 - .045f * progress);
        base.setTranslationY(-u.dp(22) * progress);
    }

    void hideKeyboard() {
        getSystemService(InputMethodManager.class)
                .hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    void closeOverlay() {
        if (layer != NONE) {
            hideKeyboard();
            motion.hide();
        }
    }

    void closeNow() {
        motion.stopSheet();
        if (layer == NONE)
            return;
        if (layer == APPS) {
            hideKeyboard();
            drawer.detach();
        }
        layer = NONE;
        sheet.removeAllViews();
        sheet.setVisibility(View.GONE);
        dim.setVisibility(View.GONE);
        renderSheet(0);
        base.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    @Override
    public void onBackPressed() {
        if (layer != NONE)
            closeOverlay();
        else
            scroll.smoothScrollTo(0, 0);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        motion.cancel();
        closeNow();
        if (panel != null)
            panel.dismiss();
        scroll.scrollTo(0, 0);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("awaitingOverlay", awaitingOverlay);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (motion != null && motion.dispatch(e))
            return true;
        return super.dispatchTouchEvent(e);
    }

    void cancelTouch(MotionEvent event) {
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(receiver, f);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateClock();
        selector.setText(String.valueOf(Workspaces.active(prefs)));
        Workspaces.cancelPending();
        if (awaitingOverlay) {
            awaitingOverlay = false;
            WorkspaceHandle.requested(this, Settings.canDrawOverlays(this));
        }
        WorkspaceHandle.home(this, true);
        if (layer == PREFS)
            desk.settings();
    }

    @Override
    protected void onPause() {
        WorkspaceHandle.home(this, false);
        motion.cancel();
        super.onPause();
    }

    @Override
    protected void onStop() {
        if (panel != null)
            panel.dismiss();
        unregisterReceiver(receiver);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        motion.cancel();
        drawer.destroy();
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    void confirmWallpaper() {
        Ui.Menu m = u.new Menu("Black Home wallpaper");
        u.add(m.entries,
                u.pad(u.body("Android can show its wallpaper while you swipe home. This replaces "
                              + "your system Home wallpaper with solid black, including outside "
                              + "Rill. It won’t save the old image. You can choose another one in "
                              + "Android settings."),
                        10, 0),
                FULL, FIT);
        u.gap(m.entries, 20);
        u.add(m.entries, u.button("Set black Home wallpaper", () -> {
            m.dialog.dismiss();
            applyWallpaper();
        }), FULL, 54);
        u.gap(m.entries, 6);
        TextView cancel = u.add(m.entries, u.text("Cancel", 15, TEXT, MEDIUM), FULL, 48);
        cancel.setGravity(CENTER);
        u.click(cancel, m.dialog::dismiss);
        m.show();
    }

    private void applyWallpaper() {
        if (settingWallpaper)
            return;
        settingWallpaper = true;
        worker.execute(() -> {
            WallpaperManager wm = WallpaperManager.getInstance(getApplicationContext());
            boolean changed = false;
            try {
                if (wm.isWallpaperSupported() && wm.isSetWallpaperAllowed()) {
                    Bitmap b = Bitmap.createBitmap(512, 1024, Bitmap.Config.RGB_565);
                    b.eraseColor(BLACK);
                    try {
                        changed = wm.setBitmap(b, null, false, WallpaperManager.FLAG_SYSTEM) > 0;
                    } finally {
                        b.recycle();
                    }
                }
            } catch (Exception ignored) {
            }
            final boolean ok = changed;
            main.post(() -> {
                settingWallpaper = false;
                if (!isDestroyed())
                    toast(ok ? "Home wallpaper set to black" : "Wallpaper could not be changed");
            });
        });
    }
}
