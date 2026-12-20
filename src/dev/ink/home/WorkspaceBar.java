package dev.ink.home;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import static dev.ink.home.Ui.*;

/** A small numbered selector in the spirit of a desktop workspace bar. */
final class WorkspaceBar extends FrameLayout {
    private final Ui u;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextView[] labels = new TextView[2];
    private float position;

    WorkspaceBar(Home home) {
        super(home);
        u = home.u;
        setWillNotDraw(false);
        for (int i = 0; i < 2; i++) {
            final int index = i;
            TextView t = labels[i] = u.text(String.valueOf(i + 1), 15, WHITE, MEDIUM);
            t.setDefaultFocusHighlightEnabled(false);
            t.setGravity(Gravity.CENTER);
            t.setContentDescription(i == 0 ? "Home" : "Widgets");
            t.setOnClickListener(v -> home.page(index, true));
            LayoutParams p = new LayoutParams(u.dp(52), FULL);
            p.leftMargin = i * u.dp(52);
            addView(t, p);
        }
    }

    void slide(float value) {
        position = value;
        for (int i = 0; i < 2; i++) {
            float distance = Math.abs(i - value);
            int channel = Math.round(10 + 215 * Math.min(1, Math.max(0, (distance - .53f) * 5)));
            // Keep labels readable as the moving white pill passes under each.
            labels[i].setTextColor(Color.rgb(channel, channel, channel));
            if (labels[i].isSelected() != (distance < .5f))
                labels[i].setSelected(distance < .5f);
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), m = u.dp(4);
        paint.setColor(TILE);
        c.drawRoundRect(0, m, w, h - m, h, h, paint);
        // The indicator stretches between the targets, then contracts into place.
        float left = m + position * (w / 2 - m);
        float stretch = 4 * position * (1 - position) * u.dp(10);
        paint.setColor(WHITE);
        c.drawRoundRect(Math.max(m, left - stretch), 2 * m,
                Math.min(w - m, left + w / 2 - m + stretch), h - 2 * m, h, h, paint);
    }
}
