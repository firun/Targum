package android.accessibilityservice;
public abstract class AccessibilityService extends android.app.Service {
    protected void onServiceConnected() {}
    public abstract void onAccessibilityEvent(android.view.accessibility.AccessibilityEvent e);
    public abstract void onInterrupt();
    public java.util.List<android.view.accessibility.AccessibilityWindowInfo> getWindows() { return null; }
    public final android.os.IBinder onBind(android.content.Intent i) { return null; }
    public void takeScreenshot(int d, java.util.concurrent.Executor e, TakeScreenshotCallback c) {}
    public interface TakeScreenshotCallback { void onSuccess(ScreenshotResult r); void onFailure(int code); }
    public static final class ScreenshotResult {
        public android.hardware.HardwareBuffer getHardwareBuffer() { return null; }
        public android.graphics.ColorSpace getColorSpace() { return null; }
    }
}
