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
    static final int NONE = 0, APPS = 1, PREFS = 2, PICKER = 3, RESIZE = 4, SOURCES = 5;
    Ui u;
    SharedPreferences prefs;
    Widgets widgets;
    Player player;
    Drawer drawer;
    Desk desk;
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    final Handler main = new Handler(Looper.getMainLooper());
    private FrameLayout root, body, sheet;
    private LinearLayout base, rail;
    private WorkspaceBar selector;
    private View dim;
    private TextView time, date;
    private final View[] pages = new View[2];
    private final ScrollView[] scrolls = new ScrollView[2];
    private View searchBar;
    private Motion motion;
    int current, layer = NONE, side, contentWidth;
    boolean running;
    private boolean resumed, settingWallpaper;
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

    boolean option(String key, boolean def) {
        return prefs.getBoolean(key, def);
    }

    void toggle(String key, boolean def) {
        prefs.edit().putBoolean(key, !option(key, def)).apply();
    }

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

    String appName(String pkg) {
        try {
            return getPackageManager()
                    .getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0))
                    .toString();
        } catch (Exception ignored) {
            return pkg;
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
        current = state != null && state.getInt("workspace", 0) == 1 ? 1 : 0;
        drawer = new Drawer(this);
        desk = new Desk(this);
        widgets = new Widgets(this, this::widgetsChanged);
        player = new Player(this, desk::showPlayer);
        root = new FrameLayout(this);
        root.setBackgroundColor(BLACK);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        base = u.col();
        root.addView(base, FULL, FULL);
        FrameLayout bar = u.add(base, new FrameLayout(this), FULL, 56);
        selector = new WorkspaceBar(this);
        bar.addView(selector, new FrameLayout.LayoutParams(u.dp(104), u.dp(48), CENTER));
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
        pages[0] = homePage();
        body.addView(pages[0], FULL, FULL);
        buildWidgets();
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
        scrolls[0] = u.add(tray, u.scroll(content), FULL, 0, 1);
        scrolls[0].setFillViewport(true);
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

    private void buildWidgets() {
        if (pages[1] != null)
            body.removeView(pages[1]);
        desk.detach();
        LinearLayout content = u.col();
        content.setPadding(u.dp(side), 0, u.dp(side), u.dp(26));
        content.setOnLongClickListener(v -> {
            desk.settings();
            return true;
        });
        scrolls[1] = u.scroll(content);
        scrolls[1].setFillViewport(true);
        pages[1] = scrolls[1];
        desk.workspace(content);
        body.addView(pages[1], FULL, FULL);
    }

    void page(int n, boolean animate) {
        if (n < 0 || n > 1)
            return;
        if (n == current && animate) {
            scrolls[n].smoothScrollTo(0, 0);
            return;
        }
        motion.go(n, animate);
    }

    void renderPages(float displacement) {
        int width = body.getWidth();
        float distance = Math.min(1, Math.abs(displacement));
        selector.slide(current == 0 ? distance : 1 - distance);
        View from = pages[current], to = pages[1 - current];
        from.setVisibility(View.VISIBLE);
        from.setTranslationX(displacement * width);
        to.setVisibility(distance > 0 ? View.VISIBLE : View.INVISIBLE);
        to.setTranslationX((displacement + (displacement < 0 ? 1 : -1)) * width);
        from.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        to.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    void finishPage(int page) {
        boolean changed = page != current;
        current = page;
        renderPages(0);
        if (changed)
            syncMedia();
    }

    int pageWidth() {
        return Math.max(1, body.getWidth());
    }

    int height() {
        return Math.max(1, base.getHeight());
    }

    boolean onSearch(float x, float y) {
        Rect box = new Rect();
        return current == 0 && searchBar.getGlobalVisibleRect(box)
                && box.contains((int) x, (int) y);
    }

    boolean atBottom() {
        return !scrolls[current].canScrollVertically(1);
    }

    boolean canScroll(int direction) {
        return scrolls[current].canScrollVertically(direction);
    }

    boolean onWidget(float x, float y) {
        return current == 1 && desk.touchesWidget(x, y);
    }

    void feedback() {
        selector.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    void widgetsChanged() {
        if (layer == PICKER || layer == RESIZE)
            closeNow();
        int y = scrolls[1].getScrollY();
        buildWidgets();
        renderPages(0);
        desk.showPlayer();
        scrolls[1].post(() -> scrolls[1].scrollTo(0, y));
    }

    void showSettings() {
        desk.settings();
    }

    void pickPlayerWidget() {
        desk.pick(true);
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
        if (layer == SOURCES)
            desk.settings();
        else if (layer != NONE)
            closeOverlay();
        else if (current != 0)
            page(0, true);
        else
            scrolls[0].smoothScrollTo(0, 0);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        motion.cancel();
        closeNow();
        page(0, false);
        scrolls[0].scrollTo(0, 0);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("workspace", current);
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
        running = true;
        try {
            widgets.start();
        } catch (RuntimeException ignored) {
        }
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(receiver, f);
    }

    void syncMedia() {
        if (resumed && current == 1)
            player.refresh();
        else
            player.stop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        updateClock();
        syncMedia();
        if (layer == PREFS)
            desk.settings();
        else if (layer == SOURCES)
            player.settings();
    }

    @Override
    protected void onPause() {
        resumed = false;
        motion.cancel();
        super.onPause();
    }

    @Override
    protected void onStop() {
        running = false;
        player.stop();
        try {
            widgets.stop();
        } catch (RuntimeException ignored) {
        }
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

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        if (!widgets.result(req, result, data))
            super.onActivityResult(req, result, data);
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
