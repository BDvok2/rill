package dev.ink.home;

import android.animation.*;
import android.view.*;

/**
 * One owner per pointer stream. Cancel the original child at touch slop,
 * not at the much larger distance that commits a page change. Even a drag
 * that springs back must not click the app underneath the finger.
 */
final class Motion {
    private static final int WAIT = 0, PAGE = 1, TRAY = 2, CHILD = 3, BLOCK = 4;
    private final Home a;
    private final int slop, fling, maxSpeed;
    private int owner = CHILD, origin;
    private float x0, y0, anchor, pageOffset, shown;
    private boolean downAtTop, overWidget, overSearch, closing;
    private VelocityTracker velocity;
    private ValueAnimator pageMotion, sheetMotion;

    Motion(Home a) {
        this.a = a;
        ViewConfiguration config = ViewConfiguration.get(a);
        slop = config.getScaledTouchSlop();
        fling = Math.max(a.u.dp(470), config.getScaledMinimumFlingVelocity());
        maxSpeed = config.getScaledMaximumFlingVelocity();
    }

    private static float clamp(float v, float low, float high) {
        return Math.min(high, Math.max(low, v));
    }

    private void stop(ValueAnimator animation) {
        if (animation == null)
            return;
        animation.removeAllUpdateListeners();
        animation.removeAllListeners();
        animation.cancel();
    }

    private void slide(float value) {
        pageOffset = clamp(value, -1, 1);
        a.renderPages(pageOffset);
    }

    private void pull(float value) {
        shown = clamp(value, 0, 1);
        a.renderSheet(shown);
    }

    private void place(int page) {
        pageMotion = null;
        pageOffset = 0;
        a.finishPage(page);
    }

    void go(int page, boolean animate) {
        stop(pageMotion);
        if (!animate) {
            place(page);
            return;
        }
        settlePage(page == a.current ? 0 : page > a.current ? -1 : 1, 0);
    }

    private void settlePage(int direction, float speed) {
        stop(pageMotion);
        int target = direction == 0 ? a.current : 1 - a.current;
        float left = Math.abs(direction - pageOffset);
        if (left < .002f || !ValueAnimator.areAnimatorsEnabled()) {
            place(target);
            return;
        }
        ValueAnimator animator = pageMotion = ValueAnimator.ofFloat(pageOffset, direction);
        animator.setDuration(duration(left, speed, a.pageWidth()));
        animator.setInterpolator(Ui.EASE);
        animator.addUpdateListener(v -> slide((float) v.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                place(target);
            }
        });
        animator.start();
    }

    private long duration(float left, float speed, int range) {
        float time = 165 + 170 * left;
        if (Math.abs(speed) > fling)
            time = Math.min(time, 120 + 1150 * left * range / Math.abs(speed));
        return Math.round(clamp(time, 140, 340));
    }

    void show(boolean focus) {
        settleSheet(true, focus, 0);
    }

    void hide() {
        settleSheet(false, false, 0);
    }

    void stopSheet() {
        stop(sheetMotion);
        sheetMotion = null;
        shown = 0;
        closing = false;
    }

    private void completeSheet(boolean open, boolean focus) {
        sheetMotion = null;
        closing = false;
        if (!open) {
            a.closeNow();
            return;
        }
        pull(1);
        if (a.layer == Home.APPS && focus)
            a.drawer.focus();
    }

    private void settleSheet(boolean open, boolean focus, float speed) {
        stop(sheetMotion);
        closing = !open;
        float end = open ? 1 : 0, left = Math.abs(end - shown);
        if (left < .002f || !ValueAnimator.areAnimatorsEnabled()) {
            completeSheet(open, focus);
            return;
        }
        ValueAnimator animator = sheetMotion = ValueAnimator.ofFloat(shown, end);
        animator.setDuration(duration(left, speed, a.height()));
        animator.setInterpolator(Ui.EASE);
        animator.addUpdateListener(v -> pull((float) v.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator v) {
                completeSheet(open, focus);
            }
        });
        animator.start();
    }

    private void recycle() {
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    void cancel() {
        recycle();
        owner = CHILD;
        if (pageMotion != null || pageOffset != 0) {
            stop(pageMotion);
            place(Math.abs(pageOffset) > .5f ? 1 - a.current : a.current);
        }
        if (sheetMotion != null || a.layer != Home.NONE && shown < 1) {
            stop(sheetMotion);
            completeSheet(!closing && shown >= .5f, false);
        }
    }

    private void claim(int next, MotionEvent e) {
        a.cancelTouch(e);
        owner = next;
    }

    private void begin(MotionEvent e) {
        recycle();
        velocity = VelocityTracker.obtain();
        velocity.addMovement(e);
        x0 = e.getX();
        y0 = e.getY();
        origin = a.layer;
        owner = WAIT;
        anchor = 0;
        downAtTop = origin == Home.APPS && a.drawer.canPull(x0, y0);
        overWidget = origin == Home.NONE && a.onWidget(x0, y0);
        overSearch = origin == Home.NONE && a.onSearch(x0, y0);
        if (pageMotion != null) {
            stop(pageMotion);
            pageMotion = null;
            anchor = pageOffset;
            owner = PAGE;
        } else if (sheetMotion != null) {
            if (origin == Home.APPS) {
                stop(sheetMotion);
                sheetMotion = null;
                anchor = shown;
                owner = TRAY;
            } else
                owner = BLOCK;
        } else if (origin != Home.NONE && origin != Home.APPS)
            owner = CHILD;
    }

    private void choose(MotionEvent e, float dx, float dy) {
        float x = Math.abs(dx), y = Math.abs(dy);
        if (x * x + y * y <= slop * slop)
            return;
        if (origin != a.layer) {
            claim(BLOCK, e);
            return;
        }
        if (origin == Home.NONE) {
            if (x > y * 1.08f) {
                if (overWidget && a.desk.ownsHorizontal(x0, y0)) {
                    owner = CHILD;
                    return;
                }
                claim(PAGE, e);
                anchor = 0;
            } else if (y > x && dy < 0 && (overSearch || a.atBottom()) && !overWidget
                    && (a.current == 0 || y0 > a.height() - a.u.dp(38))) {
                claim(TRAY, e);
                anchor = 0;
                a.drawer.open();
            } else if (y > x && !overSearch && (overWidget || a.canScroll(dy < 0 ? 1 : -1)))
                owner = CHILD;
            else
                claim(BLOCK, e);
        } else if (origin == Home.APPS) {
            if (dy > 0 && y > x && downAtTop) {
                claim(TRAY, e);
                anchor = 1;
                a.hideKeyboard();
            } else if (x > y && !a.drawer.inInput(x0, y0))
                claim(BLOCK, e);
            else
                owner = CHILD;
        }
    }

    private void move(float dx, float dy) {
        if (owner == PAGE)
            slide(anchor + dx / a.pageWidth());
        if (owner == TRAY)
            pull(anchor - dy / a.height());
    }

    private void finish(boolean cancelled) {
        if (velocity != null)
            velocity.computeCurrentVelocity(1000, maxSpeed);
        if (owner == PAGE) {
            float v = velocity == null ? 0 : velocity.getXVelocity();
            float distance = Math.abs(pageOffset);
            boolean fast = Math.abs(v) > fling && distance * a.pageWidth() > slop * 2;
            boolean commit = !cancelled && (fast ? v * pageOffset > 0 : distance > .235f);
            if (commit)
                a.feedback();
            settlePage(commit ? (pageOffset > 0 ? 1 : -1) : 0, v);
        } else if (owner == TRAY) {
            float v = velocity == null ? 0 : -velocity.getYVelocity();
            boolean startedOpen = origin == Home.APPS;
            boolean fast = Math.abs(v) > fling && Math.abs(shown - anchor) * a.height() > slop * 2;
            boolean open = cancelled ? startedOpen
                    : fast           ? v > 0
                                     : shown > (startedOpen ? .74f : .24f);
            if (open != startedOpen)
                a.feedback();
            settleSheet(open, false, v);
        }
        recycle();
        owner = CHILD;
    }

    boolean dispatch(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            begin(e);
            return owner == PAGE || owner == TRAY || owner == BLOCK;
        }
        if (velocity != null)
            velocity.addMovement(e);
        if (action == MotionEvent.ACTION_POINTER_DOWN && owner != CHILD) {
            if (owner == WAIT)
                claim(BLOCK, e);
            else
                finish(true);
            owner = BLOCK;
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            float dx = e.getX() - x0, dy = e.getY() - y0;
            if (owner == WAIT)
                choose(e, dx, dy);
            move(dx, dy);
        }
        boolean consume = owner != WAIT && owner != CHILD;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
            finish(action == MotionEvent.ACTION_CANCEL);
        return consume;
    }
}
