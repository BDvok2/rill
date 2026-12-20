package dev.ink.fixture;

import android.app.*;
import android.graphics.*;
import android.os.Bundle;
import android.util.Log;

/** Only used on Rill13: provide an unmistakable system wallpaper for frame tests. */
public final class Backdrop extends Activity {
    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Bitmap b = Bitmap.createBitmap(480, 960, Bitmap.Config.RGB_565);
            b.eraseColor(Color.MAGENTA);
            int id = WallpaperManager.getInstance(this).setBitmap(
                    b, null, false, WallpaperManager.FLAG_SYSTEM);
            Log.i("TestBackdrop", "magenta home id=" + id);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        finish();
    }
}
