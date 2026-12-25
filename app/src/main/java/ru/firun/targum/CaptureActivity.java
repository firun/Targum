package ru.firun.targum;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;

/** Invisible screen that shows Android's capture permission dialog and hands the answer over. */
public final class CaptureActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) return; // The dialog is already open.
        MediaProjectionManager m = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(m.createScreenCaptureIntent(), 1);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        finish();
        overridePendingTransition(0, 0);
        TranslatorService service = TranslatorService.running;
        if (service != null && result == RESULT_OK && data != null) service.captureAllowed(data);
    }
}
