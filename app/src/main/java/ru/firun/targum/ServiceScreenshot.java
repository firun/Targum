package ru.firun.targum;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Handler;

import java.util.concurrent.Executor;

/** Android 11 and later: the accessibility service takes the picture. Never load this class below API 30. */
final class ServiceScreenshot {
    private ServiceScreenshot() {}

    static void take(AccessibilityService service, final Handler worker, final Screenshot callback) {
        service.takeScreenshot(0, new Executor() {
            @Override public void execute(Runnable r) { worker.post(r); }
        }, new AccessibilityService.TakeScreenshotCallback() {
            @Override public void onSuccess(AccessibilityService.ScreenshotResult result) {
                HardwareBuffer buffer = result.getHardwareBuffer();
                Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                Bitmap copy = hardware == null ? null : hardware.copy(Bitmap.Config.ARGB_8888, false);
                buffer.close();
                if (copy == null) callback.failed("Could not read the screenshot");
                else callback.taken(copy);
            }

            @Override public void onFailure(int code) {
                callback.failed(code == 6 ? "This app blocks screenshots"
                        : "Screenshot failed (code " + code + "). Try again in a second.");
            }
        });
    }
}
