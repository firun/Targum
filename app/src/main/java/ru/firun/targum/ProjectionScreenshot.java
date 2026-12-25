package ru.firun.targum;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.util.Log;

/** Android 9: one frame of a screen capture the user has allowed. Use on the worker thread. */
final class ProjectionScreenshot {
    private static final int FIRST_LOOK_MS = 300;
    private static final int RETRY_MS = 100;
    private static final int MAX_TRIES = 20;

    private final Handler worker;
    private final Screenshot callback;
    private final Point size;
    private MediaProjection projection;
    private ImageReader reader;
    private VirtualDisplay display;
    private int tries;

    private ProjectionScreenshot(Handler worker, Point size, Screenshot callback) {
        this.worker = worker;
        this.size = size;
        this.callback = callback;
    }

    /** @param permission the answer from the system's screen capture dialog */
    static void take(Context c, Intent permission, Point size, int dpi, Handler worker, Screenshot callback) {
        new ProjectionScreenshot(worker, size, callback).start(c, permission, dpi);
    }

    private void start(Context c, Intent permission, int dpi) {
        try {
            MediaProjectionManager m =
                    (MediaProjectionManager) c.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection = m.getMediaProjection(Activity.RESULT_OK, permission);
            if (projection == null) throw new IllegalStateException("no projection");
            reader = ImageReader.newInstance(size.x, size.y, PixelFormat.RGBA_8888, 2);
            display = projection.createVirtualDisplay("targum", size.x, size.y, dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, worker);
        } catch (RuntimeException e) {
            Log.w("Targum", "Screen capture failed", e);
            release();
            callback.failed("Screen capture failed. Try Scan image again.");
            return;
        }
        look(FIRST_LOOK_MS);
    }

    private void look(int delay) {
        worker.postDelayed(new Runnable() {
            @Override public void run() { check(); }
        }, delay);
    }

    private void check() {
        Bitmap picture = null;
        try {
            Image image = reader.acquireLatestImage();
            if (image == null && ++tries < MAX_TRIES) {
                look(RETRY_MS);
                return;
            }
            if (image != null) {
                picture = toBitmap(image);
                image.close();
            }
        } catch (RuntimeException e) {
            Log.w("Targum", "Could not read the frame", e);
        }
        release();
        if (picture == null) callback.failed("Screen capture failed. Try Scan image again.");
        else callback.taken(picture);
    }

    private Bitmap toBitmap(Image image) {
        Image.Plane plane = image.getPlanes()[0];
        // Rows can be padded, so the raw picture may be wider than the screen.
        int rowPixels = plane.getRowStride() / plane.getPixelStride();
        Bitmap raw = Bitmap.createBitmap(rowPixels, size.y, Bitmap.Config.ARGB_8888);
        raw.copyPixelsFromBuffer(plane.getBuffer());
        if (rowPixels == size.x) return raw;
        Bitmap cropped = Bitmap.createBitmap(raw, 0, 0, size.x, size.y);
        raw.recycle();
        return cropped;
    }

    private void release() {
        if (display != null) display.release();
        if (reader != null) reader.close();
        if (projection != null) projection.stop();
    }
}
