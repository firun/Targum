package ru.firun.targum;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the screen, asks Google for translations and draws them.
 *
 * Main thread: windows and labels. Worker thread: node reading, database and network, strictly
 * one job at a time. "generation" changes whenever the screen moves, so late answers are cached
 * but never drawn in the wrong place.
 */
public final class TranslatorService extends AccessibilityService {
    private static final String TAG = "Targum";
    private static final int SETTLE_MS = 400;
    private static final int MAX_WAIT_MS = 1500;
    private static final int ERROR_PAUSE_MS = 15000;

    static TranslatorService running;

    private enum Mode { NONE, TEXT, IMAGE, LIVE }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final GoogleClient google = new GoogleClient();
    private HandlerThread thread;
    private Handler worker;
    private WindowManager windows;
    private Store store;
    private Set<String> live;

    private OverlayView overlay;
    private TextView button;
    private WindowManager.LayoutParams buttonParams;
    private View menu;

    private volatile Intent capturePermission;
    private volatile int generation;
    private volatile long pausedUntil;
    private volatile boolean stopped;
    private Mode mode = Mode.NONE;
    private long firstPending;

    private final Runnable liveScan = new Runnable() {
        @Override public void run() {
            firstPending = 0;
            if (mode == Mode.IMAGE || mode == Mode.TEXT) return;
            scan(live, false);
        }
    };

    // ---- lifecycle ----

    @Override protected void onServiceConnected() {
        store = Store.get(this);
        live = store.liveApps();
        stopped = !store.enabled();
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
        thread = new HandlerThread("targum-worker");
        thread.start();
        worker = new Handler(thread.getLooper());
        worker.post(new Runnable() {
            @Override public void run() { store.prune(); }
        });
        addOverlay();
        updateButton();
        running = this;
        TargumTile.refresh();
    }

    @Override public boolean onUnbind(Intent intent) {
        shutDown();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        shutDown();
        super.onDestroy();
    }

    private void shutDown() {
        if (running == this) running = null;
        TargumTile.refresh();
        main.removeCallbacksAndMessages(null);
        generation++;
        closeMenu();
        remove(button);
        remove(overlay);
        button = null;
        overlay = null;
        if (thread != null) thread.quitSafely();
        thread = null;
    }

    @Override public void onInterrupt() {}

    /** From the Quick Settings tile and the settings screen. Stopped means no button, labels or scans. */
    void setEnabled(boolean on) {
        store.setEnabled(on);
        stopped = !on;
        // Also drops a picture about to be taken, which would have shown our windows again.
        main.removeCallbacksAndMessages(null);
        firstPending = 0;
        pausedUntil = 0;
        clear();
        setChromeVisible(true);
        updateButton();
        if (on) scheduleLive();
        TargumTile.refresh();
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (overlay == null) return;
        clear();
        closeMenu();
        remove(overlay);
        addOverlay();
        remove(button);
        button = null;
        updateButton();
        scheduleLive();
    }

    // ---- events ----

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (stopped || overlay == null || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        if (pkg.equals(getPackageName())) {
            if (String.valueOf(e.getClassName()).endsWith("MainActivity")) clear();
            return;
        }
        switch (e.getEventType()) {
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
                clear();
                scheduleLive();
                break;
            case AccessibilityEvent.TYPE_VIEW_SCROLLED:
                if (mode == Mode.LIVE && !live.contains(pkg)) break;
                clear();
                if (live.contains(pkg)) scheduleLive();
                break;
            case AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED:
                if (live.contains(pkg)) scheduleLive();
                break;
            default:
                break;
        }
    }

    /** Waits for the screen to settle, but not forever on screens that never stop changing. */
    private void scheduleLive() {
        if (stopped || live.isEmpty() || mode == Mode.IMAGE || mode == Mode.TEXT) return;
        long now = SystemClock.uptimeMillis();
        if (now < pausedUntil) return;
        if (firstPending == 0) firstPending = now;
        main.removeCallbacks(liveScan);
        main.postDelayed(liveScan, Math.max(0, Math.min(SETTLE_MS, firstPending + MAX_WAIT_MS - now)));
    }

    // ---- translating ----

    private void clear() {
        generation++;
        mode = Mode.NONE;
        if (overlay != null) overlay.setLabels(new ArrayList<OverlayView.Label>());
    }

    private void scan(final Set<String> packages, final boolean manual) {
        final int job = ++generation;
        final Set<String> wanted = packages == null ? null : new LinkedHashSet<String>(packages);
        mode = manual ? Mode.TEXT : Mode.LIVE;
        if (manual) setBusy(true);
        worker.post(new Runnable() {
            @Override public void run() {
                try {
                    if (job != generation) return;
                    List<Block> blocks = ScreenReader.read(TranslatorService.this, wanted);
                    if (blocks.isEmpty() && manual && job == generation) {
                        toast("No readable Hebrew here. For pictures, hold the button and choose Scan image.");
                    }
                    translateAndShow(blocks, job);
                } catch (IOException e) {
                    fail(e);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Scan failed", e);
                } finally {
                    if (manual) finish(job);
                }
            }
        });
    }

    /** Worker thread. Shows what is cached at once, then the rest when Google answers. */
    private void translateAndShow(List<Block> blocks, int job) throws IOException {
        String key = KeyVault.load(this);
        boolean cloud = key != null;
        Map<String, String> known = new HashMap<String, String>();
        Set<String> missing = new LinkedHashSet<String>();
        for (Block b : blocks) {
            if (known.containsKey(b.text) || missing.contains(b.text)) continue;
            String cached = store.lookup(b.text, cloud);
            if (cached != null) known.put(b.text, cached); else missing.add(b.text);
        }
        show(blocks, known, job);
        if (missing.isEmpty() || job != generation) return;
        if (!cloud && !store.offlineReady()) {
            throw new IOException("Open Targum and add a Google API key or download the offline translator");
        }
        for (List<String> batch : Hebrew.batches(new ArrayList<String>(missing),
                cloud ? GoogleClient.MAX_ITEMS : 10, GoogleClient.MAX_CHARS)) {
            if (job != generation) return;
            List<String> english;
            if (cloud) {
                int chars = 0;
                for (String s : batch) chars += s.length();
                if (!store.spendChars(chars)) throw new IOException("Monthly translation limit reached");
                english = google.translate(key, batch);
            } else {
                english = OnDevice.translate(batch);
            }
            for (int i = 0; i < batch.size(); i++) {
                store.remember(batch.get(i), english.get(i), cloud);
                known.put(batch.get(i), english.get(i));
            }
            show(blocks, known, job);
        }
    }

    private void show(List<Block> blocks, Map<String, String> known, final int job) {
        final List<OverlayView.Label> labels = new ArrayList<OverlayView.Label>();
        for (Block b : blocks) {
            String english = known.get(b.text);
            if (english != null && english.trim().length() > 0) labels.add(new OverlayView.Label(b, english));
        }
        main.post(new Runnable() {
            @Override public void run() {
                if (job == generation && overlay != null) overlay.setLabels(labels);
            }
        });
    }

    private void scanImage() {
        if (KeyVault.load(this) == null) {
            toast("Scan image needs a Google API key");
            return;
        }
        if (Build.VERSION.SDK_INT < 30) {
            if (Build.VERSION.SDK_INT == 29) {
                // Android 10 only allows capture from a dedicated foreground service.
                toast("Image scan isn't available on Android 10");
                return;
            }
            if (capturePermission == null) {
                startActivity(new Intent(this, CaptureActivity.class).addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
                return;
            }
        }
        clear();
        mode = Mode.IMAGE;
        final int job = ++generation;
        setChromeVisible(false);
        // Give the screen time to redraw without our own windows on it.
        main.postDelayed(new Runnable() {
            @Override public void run() {
                if (overlay != null) takePicture(job);
            }
        }, 200);
    }

    /** From CaptureActivity. Android 9 lets us reuse the answer until the service restarts. */
    void captureAllowed(Intent permission) {
        capturePermission = permission;
        // Let the app underneath come back first; its return would cancel the scan.
        main.postDelayed(new Runnable() {
            @Override public void run() {
                if (!stopped && overlay != null) scanImage();
            }
        }, 900);
    }

    private void takePicture(final int job) {
        final Screenshot callback = new Screenshot() {
            @Override public void taken(Bitmap picture) {
                restoreChrome();
                readPicture(picture, job);
            }

            @Override public void failed(String reason) {
                if (Build.VERSION.SDK_INT < 30) capturePermission = null;
                restoreChrome();
                finish(job);
                toast(reason);
            }
        };
        if (Build.VERSION.SDK_INT >= 30) {
            ServiceScreenshot.take(this, worker, callback);
            return;
        }
        final Point size = screen();
        final int dpi = getResources().getDisplayMetrics().densityDpi;
        worker.post(new Runnable() {
            @Override public void run() {
                ProjectionScreenshot.take(TranslatorService.this, capturePermission, size, dpi, worker, callback);
            }
        });
    }

    private void readPicture(Bitmap copy, int job) {
        try {
            if (stopped) return;
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
            copy.compress(Bitmap.CompressFormat.JPEG, 88, jpeg);
            copy.recycle();

            String key = KeyVault.load(this);
            if (key == null) throw new IOException("Scan image needs a Google API key");
            if (!store.spendImage()) throw new IOException("Monthly image limit reached");
            main.post(new Runnable() {
                @Override public void run() { setBusy(true); }
            });
            List<Block> blocks = google.readImage(key, Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP));
            if (blocks.isEmpty()) {
                toast("No Hebrew found in the image");
                return;
            }
            translateAndShow(blocks, job);
        } catch (IOException e) {
            fail(e);
        } catch (RuntimeException e) {
            Log.w(TAG, "Image scan failed", e);
        } finally {
            finish(job);
        }
    }

    /** A one-off job that drew nothing must not block live mode or swallow the next tap. */
    private void finish(final int job) {
        main.post(new Runnable() {
            @Override public void run() {
                setBusy(false);
                if (job == generation && overlay != null && !overlay.hasLabels()) {
                    clear();
                    scheduleLive();
                }
            }
        });
    }

    /** Shown on the button rather than as a toast, which could disturb what is on screen. */
    private void setBusy(boolean busy) {
        if (button != null) button.setText(busy ? "\u2026" : "\u05D0");
    }

    private void fail(IOException e) {
        pausedUntil = SystemClock.uptimeMillis() + ERROR_PAUSE_MS;
        String m = e.getMessage();
        if (e instanceof java.net.UnknownHostException) m = "No internet connection";
        toast(m == null ? "Could not reach Google" : m);
    }

    // ---- windows ----

    private WindowManager.LayoutParams params(int w, int h, int flags) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        if (Build.VERSION.SDK_INT >= 30) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            p.setFitInsetsTypes(0);
        } else {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return p;
    }

    private Point screen() {
        Point size = new Point();
        windows.getDefaultDisplay().getRealSize(size);
        return size;
    }

    private void addOverlay() {
        overlay = new OverlayView(this);
        Point s = screen();
        windows.addView(overlay, params(s.x, s.y, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE));
    }

    private void remove(View v) {
        if (v != null && v.isAttachedToWindow()) windows.removeViewImmediate(v);
    }

    private void setChromeVisible(boolean visible) {
        int v = visible ? View.VISIBLE : View.INVISIBLE;
        if (overlay != null) overlay.setVisibility(v);
        if (button != null) button.setVisibility(v);
    }

    private void restoreChrome() {
        main.post(new Runnable() {
            @Override public void run() { setChromeVisible(true); }
        });
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable shape(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    /** Also called from the settings screen when the switch changes. */
    void updateButton() {
        if (stopped || !store.showButton()) {
            closeMenu();
            remove(button);
            button = null;
            return;
        }
        if (button != null) return;
        int size = dp(48);
        Point s = screen();
        button = new TextView(this);
        button.setText("\u05D0");
        button.setTextColor(0xFFFFFFFF);
        button.setTextSize(22);
        button.setGravity(Gravity.CENTER);
        button.setBackground(shape(0xD91F5F5B, size / 2f));
        button.setContentDescription("Translate Hebrew");
        buttonParams = params(size, size, 0);
        buttonParams.x = Math.max(0, Math.min(store.buttonX(s.x - size - dp(8)), s.x - size));
        buttonParams.y = Math.max(0, Math.min(store.buttonY(s.y / 2), s.y - size));
        button.setOnTouchListener(new ButtonTouch());
        windows.addView(button, buttonParams);
    }

    private final class ButtonTouch implements View.OnTouchListener {
        private float downX, downY;
        private int startX, startY;
        private boolean dragging, held;
        private final Runnable hold = new Runnable() {
            @Override public void run() {
                held = true;
                openMenu();
            }
        };

        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = buttonParams.x;
                    startY = buttonParams.y;
                    dragging = held = false;
                    main.postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                    break;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (!dragging && !held && Math.hypot(dx, dy) > dp(10)) {
                        dragging = true;
                        main.removeCallbacks(hold);
                    }
                    if (dragging) {
                        Point s = screen();
                        buttonParams.x = Math.max(0, Math.min(startX + (int) dx, s.x - v.getWidth()));
                        buttonParams.y = Math.max(0, Math.min(startY + (int) dy, s.y - v.getHeight()));
                        windows.updateViewLayout(v, buttonParams);
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    main.removeCallbacks(hold);
                    if (dragging) store.setButton(buttonParams.x, buttonParams.y);
                    else if (!held) tapped();
                    break;
                case MotionEvent.ACTION_CANCEL:
                    main.removeCallbacks(hold);
                    break;
                default:
                    break;
            }
            return true;
        }
    }

    private void tapped() {
        closeMenu();
        if ((mode == Mode.TEXT || mode == Mode.IMAGE) && overlay.hasLabels()) {
            clear();
            scheduleLive();
        } else {
            clear();
            scan(null, true);
        }
    }

    private void openMenu() {
        closeMenu();
        final String pkg = ScreenReader.frontPackage(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(6), 0, dp(6));
        box.setBackground(shape(0xFF203A38, dp(12)));
        if (pkg != null && !pkg.equals(getPackageName())) {
            final boolean on = live.contains(pkg);
            addItem(box, (on ? "Stop live in " : "Go live in ") + appName(this, pkg), new Runnable() {
                @Override public void run() { setLive(pkg, !on); }
            });
        }
        addItem(box, "Scan image", new Runnable() {
            @Override public void run() { scanImage(); }
        });
        addItem(box, "Settings", new Runnable() {
            @Override public void run() {
                startActivity(new Intent(TranslatorService.this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        });
        box.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) closeMenu();
                return false;
            }
        });
        Point s = screen();
        int width = dp(230), height = dp(170);
        WindowManager.LayoutParams p = params(width, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
        p.x = Math.max(dp(8), Math.min(buttonParams.x - width - dp(8), s.x - width - dp(8)));
        if (buttonParams.x < s.x / 2) p.x = Math.min(buttonParams.x + dp(56), s.x - width - dp(8));
        p.y = Math.max(dp(32), Math.min(buttonParams.y, s.y - height - dp(48)));
        menu = box;
        windows.addView(menu, p);
    }

    private void addItem(LinearLayout box, String label, final Runnable action) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(16);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(48));
        t.setPadding(dp(16), dp(4), dp(16), dp(4));
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closeMenu();
                action.run();
            }
        });
        box.addView(t);
    }

    private void closeMenu() {
        remove(menu);
        menu = null;
    }

    /** Also called from the settings screen. */
    void setLive(String pkg, boolean on) {
        store.setLive(pkg, on);
        live = store.liveApps();
        clear();
        pausedUntil = 0;
        if (on) scheduleLive();
    }

    static String appName(android.content.Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private void toast(final String message) {
        main.post(new Runnable() {
            @Override public void run() {
                Toast.makeText(TranslatorService.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }
}
