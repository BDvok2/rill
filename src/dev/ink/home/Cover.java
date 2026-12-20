package dev.ink.home;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.net.Uri;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.util.Size;
import java.io.IOException;
import java.util.concurrent.Future;

/** Only local, player-supplied artwork. Never open a file path or a web URL. */
final class Cover {
    private final Home a;
    private CancellationSignal signal;
    private Future<?> pending;
    private Bitmap image;

    Cover(Home a) {
        this.a = a;
    }

    Bitmap image() {
        return image;
    }

    void clear() {
        if (signal != null)
            signal.cancel();
        if (pending != null)
            pending.cancel(true);
        signal = null;
        pending = null;
        image = null;
    }

    void load(MediaMetadata data, Runnable redraw) {
        clear();
        if (data == null)
            return;
        try {
            MediaDescription d = data.getDescription();
            // The framework description tries DISPLAY_ICON, ART, then ALBUM_ART.
            Bitmap bm = d.getIconBitmap();
            if (bm != null && !bm.isRecycled() && bm.getWidth() > 0 && bm.getHeight() > 0) {
                image = bm;
                return;
            }
            Uri uri = d.getIconUri();
            if (uri == null
                    || (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())
                            && !ContentResolver.SCHEME_ANDROID_RESOURCE.equals(uri.getScheme())))
                return;
            CancellationSignal request = new CancellationSignal();
            signal = request;
            int size = Math.max(64, Math.min(256, a.u.dp(52)));
            Context app = a.getApplicationContext();
            pending = a.worker.submit(() -> {
                Bitmap result = read(app.getContentResolver(), uri, size, request);
                if (result == null || request.isCanceled())
                    return;
                a.main.post(() -> {
                    // A slow content provider must not replace the next track's cover.
                    if (signal == request && a.running && !request.isCanceled()) {
                        image = result;
                        redraw.run();
                    }
                });
            });
        } catch (RuntimeException ignored) {
        }
    }

    private static Bitmap read(
            ContentResolver resolver, Uri uri, int size, CancellationSignal cancel) {
        if (Build.VERSION.SDK_INT >= 29 && ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            try {
                return resolver.loadThumbnail(uri, new Size(size, size), cancel);
            } catch (IOException | RuntimeException ignored) {
            } // Not all providers offer thumbnails.
        }
        try {
            cancel.throwIfCanceled();
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inJustDecodeBounds = true;
            decode(resolver, uri, opt, cancel);
            if (opt.outWidth <= 0 || opt.outHeight <= 0)
                return null;
            opt.inSampleSize = 1;
            while (Math.max(opt.outHeight, opt.outWidth) / opt.inSampleSize > size * 2)
                opt.inSampleSize *= 2;
            opt.inJustDecodeBounds = false;
            cancel.throwIfCanceled();
            return decode(resolver, uri, opt, cancel);
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    private static Bitmap decode(ContentResolver resolver, Uri uri, BitmapFactory.Options options,
            CancellationSignal cancel) throws IOException {
        try (ParcelFileDescriptor file = resolver.openFileDescriptor(uri, "r", cancel)) {
            if (file == null)
                return null;
            return BitmapFactory.decodeFileDescriptor(file.getFileDescriptor(), null, options);
        }
    }
}
