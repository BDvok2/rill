package dev.ink.home;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import static android.view.Gravity.*;
import static dev.ink.home.Ui.*;

/** A single number at rest; one row of nine numbers when expanded. */
final class WorkspaceBar {
    static TextView handle(Ui u) {
        TextView v = u.text("", 14, WHITE, MEDIUM);
        v.setGravity(CENTER);
        v.setContentDescription("Workspaces");
        v.setBackground(u.ripple(BLACK, EDGE, 18));
        return v;
    }

    static Dialog show(Context context, boolean overApp) {
        Workspaces.cancelPending();
        Ui u = new Ui(context);
        SharedPreferences p = Workspaces.prefs(context);
        int active = Workspaces.active(p);
        Dialog dialog = new Dialog(context, android.R.style.Theme_Material_Dialog_NoActionBar);
        LinearLayout bar = u.pad(u.row(), 5, 0);
        bar.setBackground(u.shape(BLACK, EDGE, 24));
        bar.setClipToOutline(true);
        for (int i = 1; i <= Workspaces.COUNT; i++) {
            int n = i;
            boolean selected = active == n;
            boolean empty = Workspaces.apps(p, n).isEmpty();
            int color = selected ? BLACK : empty ? MUTED : WHITE;
            TextView number = u.text(String.valueOf(n), 15, color, MEDIUM);
            number.setGravity(CENTER);
            number.setSelected(selected);
            number.setAutoSizeTextTypeUniformWithConfiguration(
                    10, 16, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
            FrameLayout cell = u.add(bar, new FrameLayout(context), 0, FULL, 1);
            cell.setContentDescription("Workspace " + n);
            cell.setSelected(selected);
            cell.setBackground(u.ripple(0, 0, 20));
            cell.addView(number, new FrameLayout.LayoutParams(u.dp(28), u.dp(28), CENTER));
            if (selected)
                number.setBackground(u.shape(WHITE, 0, 14));
            cell.setOnClickListener(v -> {
                dialog.dismiss();
                if (!overApp || !selected)
                    Workspaces.restore(context, n);
            });
        }
        Window w = dialog.getWindow();
        if (overApp)
            w.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        w.setGravity(TOP | CENTER_HORIZONTAL);
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(0);
        WindowManager.LayoutParams params = w.getAttributes();
        params.y = u.dp(overApp ? 3 : 8);
        w.setAttributes(params);
        dialog.setContentView(bar);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        int width = Math.min(
                u.dp(306), context.getResources().getDisplayMetrics().widthPixels - u.dp(18));
        w.setLayout(width, u.dp(40));
        bar.setScaleX(.2f);
        bar.setScaleY(.76f);
        bar.animate().scaleX(1).scaleY(1).setDuration(210).setInterpolator(EASE).start();
        return dialog;
    }
}
