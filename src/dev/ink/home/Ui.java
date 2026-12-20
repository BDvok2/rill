package dev.ink.home;

import android.animation.*;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.*;
import static android.view.Gravity.*;
import static android.view.ViewGroup.LayoutParams.*;

/** Neutral Material surfaces. No dynamic wallpaper colors, even for native ripple states. */
final class Ui {
    static final int FULL = MATCH_PARENT, FIT = WRAP_CONTENT;
    static final int BLACK = Color.BLACK, WHITE = Color.WHITE, TEXT = 0xfff4f4f4, SUB = 0xffbebebe,
                     MUTED = 0xff989898, EDGE = 0xff363636, TILE = 0xff202020, SURFACE = 0xff121212,
                     HIGH = 0xff2c2c2c;
    static final Typeface NORMAL = Typeface.create("sans-serif", Typeface.NORMAL),
                          MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL),
                          MONO = Typeface.MONOSPACE;
    static final PathInterpolator EASE = new PathInterpolator(.18f, .82f, .2f, 1f);
    final Home a;
    final float density;

    Ui(Home a) {
        this.a = a;
        density = a.getResources().getDisplayMetrics().density;
    }

    int dp(float n) {
        return Math.round(n * density);
    }

    int dim(int n) {
        return n < 0 ? n : dp(n);
    }

    LinearLayout row() {
        LinearLayout v = new LinearLayout(a);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(CENTER_VERTICAL);
        v.setBaselineAligned(false);
        return v;
    }

    LinearLayout col() {
        LinearLayout v = new LinearLayout(a);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    ScrollView scroll(View content) {
        ScrollView scroll = new ScrollView(a);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content, new FrameLayout.LayoutParams(FULL, FIT));
        return scroll;
    }

    <T extends View> T pad(T v, float h, float y) {
        v.setPadding(dp(h), dp(y), dp(h), dp(y));
        return v;
    }

    <T extends View> T add(LinearLayout parent, T child, int w, int h) {
        return add(parent, child, w, h, 0);
    }

    <T extends View> T add(LinearLayout parent, T child, int w, int h, float wt) {
        parent.addView(child, new LinearLayout.LayoutParams(dim(w), dim(h), wt));
        return child;
    }

    void gap(LinearLayout v, int n) {
        add(v, new Space(a), n, n);
    }

    void fill(LinearLayout v) {
        add(v, new Space(a), 0, 0, 1);
    }

    void line(LinearLayout v) {
        View l = new View(a);
        l.setBackgroundColor(EDGE);
        v.addView(l, FULL, Math.max(dp(.5f), 1));
    }

    TextView text(CharSequence s, float size, int color, Typeface face) {
        TextView t = new TextView(a);
        t.setTypeface(face);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(color);
        t.setText(s);
        t.setIncludeFontPadding(false);
        t.setGravity(START | CENTER_VERTICAL);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** No background, ripple, outline or separate action control on app names. */
    TextView plain(String s, float size) {
        TextView v = text(s, size, TEXT, NORMAL);
        v.setDefaultFocusHighlightEnabled(false);
        v.setTextColor(new ColorStateList(
                new int[][] {{android.R.attr.state_pressed}, {android.R.attr.state_focused},
                        {android.R.attr.state_selected}, new int[0]},
                new int[] {MUTED, SUB, SUB, TEXT}));
        return v;
    }

    TextView body(String s) {
        TextView t = text(s, 14, SUB, NORMAL);
        t.setSingleLine(false);
        t.setLineSpacing(dp(3), 1f);
        return t;
    }

    TextView cap(String s) {
        TextView t = text(s, 13, SUB, MEDIUM);
        t.setLetterSpacing(.012f);
        return t;
    }

    GradientDrawable shape(int bg, int stroke, int r) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setCornerRadius(dp(r));
        if (stroke != 0)
            d.setStroke(Math.max(1, dp(.7f)), stroke);
        return d;
    }

    Drawable ripple(int color, int stroke, int r) {
        int ink = color == WHITE ? 0x30000000 : 0x29ffffff;
        return new RippleDrawable(
                ColorStateList.valueOf(ink), shape(color, stroke, r), shape(WHITE, 0, r));
    }

    private Animator scale(float amount, int duration) {
        ObjectAnimator motion = ObjectAnimator.ofPropertyValuesHolder((Object) null,
                PropertyValuesHolder.ofFloat(View.SCALE_X, amount),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, amount));
        motion.setDuration(duration);
        motion.setInterpolator(EASE);
        return motion;
    }

    void tactile(View v, float amount) {
        StateListAnimator animator = new StateListAnimator();
        animator.addState(new int[] {android.R.attr.state_pressed}, scale(amount, 100));
        animator.addState(new int[0], scale(1, 230));
        v.setStateListAnimator(animator);
    }

    <T extends View> T click(T v, Runnable action) {
        if (v.getBackground() == null)
            v.setBackground(ripple(0, 0, 24));
        tactile(v, .96f);
        v.setOnClickListener(x -> action.run());
        return v;
    }

    TextView button(String label, Runnable action) {
        TextView t = pad(text(label, 15, BLACK, MEDIUM), 18, 0);
        t.setGravity(CENTER);
        t.setBackground(ripple(WHITE, 0, 28));
        return click(t, action);
    }

    ImageView icon(int res, int size, int color) {
        ImageView v = new ImageView(a);
        v.setImageResource(res);
        v.setColorFilter(color);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setAdjustViewBounds(true);
        v.setMaxWidth(dp(size));
        v.setMaxHeight(dp(size));
        return v;
    }

    ImageView action(int res, String desc, Runnable onClick) {
        ImageView i = pad(icon(res, 22, WHITE), 12, 12);
        i.setContentDescription(desc);
        return click(i, onClick);
    }

    LinearLayout heading(LinearLayout host, String title, Runnable back) {
        LinearLayout top = add(host, row(), FULL, 72);
        if (back != null) {
            add(top, action(R.drawable.ic_back, "Back", back), 48, 48);
            gap(top, 4);
        }
        TextView t = text(title, 27, WHITE, MEDIUM);
        t.setLetterSpacing(-.035f);
        add(top, t, 0, FULL, 1);
        return top;
    }

    LinearLayout item(
            LinearLayout host, int res, String title, String summary, int trailing, Runnable run) {
        LinearLayout r = add(host, row(), FULL, FIT);
        pad(r, 16, 13);
        r.setMinimumHeight(dp(60));
        r.setBackground(ripple(TILE, 0, 21));
        if (res != 0) {
            add(r, icon(res, 22, TEXT), 22, 22);
            gap(r, 16);
        }
        LinearLayout labels = add(r, col(), 0, FIT, 1);
        TextView label = add(labels, text(title, 16, TEXT, MEDIUM), FULL, FIT);
        label.setSingleLine(false);
        label.setMaxLines(2);
        if (summary != null) {
            gap(labels, 4);
            TextView sub = body(summary);
            sub.setTextSize(13);
            add(labels, sub, FULL, FIT);
        }
        if (trailing != 0) {
            gap(r, 8);
            add(r, icon(trailing, 18, SUB), 18, 18);
        }
        if (run != null)
            click(r, run);
        gap(host, 6);
        return r;
    }

    void section(LinearLayout host, String title) {
        gap(host, 9);
        add(host, pad(cap(title), 12, 0), FULL, 39);
    }

    FrameLayout handle(LinearLayout host) {
        FrameLayout area = add(host, new FrameLayout(a), FULL, 32);
        View handle = new View(a);
        handle.setBackground(shape(0xff818181, 0, 2));
        area.addView(handle, new FrameLayout.LayoutParams(dp(34), dp(4), CENTER));
        return area;
    }

    /** A separate window keeps the drawer's query and scroll position intact. */
    final class Menu {
        final Dialog dialog = new Dialog(a, android.R.style.Theme_Material_Dialog_NoActionBar);
        final LinearLayout entries = col();

        Menu(String title) {
            entries.setPadding(dp(16), 0, dp(16), dp(20));
            entries.setBackground(shape(SURFACE, 0, 30));
            FrameLayout grip = handle(entries);
            grip.setContentDescription("Dismiss");
            grip.setOnClickListener(v -> dialog.dismiss());
            grip.setOnTouchListener(new View.OnTouchListener() {
                private float start;
                @Override
                public boolean onTouch(View v, MotionEvent e) {
                    int action = e.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        entries.animate().cancel();
                        start = e.getRawY();
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    float dy = e.getRawY() - start;
                    if (action == MotionEvent.ACTION_MOVE)
                        entries.setTranslationY(Math.max(0, dy));
                    if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
                        if (action == MotionEvent.ACTION_UP
                                && (dy > dp(46) || Math.abs(dy) < dp(6)))
                            v.performClick();
                        else
                            entries.animate()
                                    .translationY(0)
                                    .setDuration(220)
                                    .setInterpolator(EASE)
                                    .start();
                    }
                    return true;
                }
            });
            TextView label = add(entries, pad(text(title, 22, WHITE, MEDIUM), 10, 0), FULL, 48);
            label.setLetterSpacing(-.025f);
            gap(entries, 8);
        }

        void choice(String title, Runnable action) {
            TextView item = add(entries, pad(plain(title, 17), 10, 0), FULL, 54);
            item.setOnClickListener(v -> {
                dialog.dismiss();
                action.run();
            });
        }

        void show() {
            ScrollView scroll = scroll(entries);
            scroll.setPadding(dp(12), dp(12), dp(12), dp(12));
            dialog.setContentView(scroll);
            dialog.setCanceledOnTouchOutside(true);
            Window w = dialog.getWindow();
            if (w == null)
                return;
            w.setGravity(BOTTOM);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(.65f);
            w.setWindowAnimations(R.style.SheetAnimation);
            dialog.show();
            w.setLayout(Math.min(dp(560), a.getResources().getDisplayMetrics().widthPixels), FIT);
        }
    }

    static void mono(View view) {
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(0);
        Paint paint = new Paint();
        paint.setColorFilter(new ColorMatrixColorFilter(cm));
        view.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
    }
}
