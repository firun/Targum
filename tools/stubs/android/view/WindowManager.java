package android.view;
public interface WindowManager extends ViewManager {
    Display getDefaultDisplay();
    void removeViewImmediate(View v);
    class LayoutParams extends ViewGroup.LayoutParams {
        public static final int TYPE_ACCESSIBILITY_OVERLAY = 2032;
        public static final int FLAG_NOT_FOCUSABLE = 0x8, FLAG_NOT_TOUCHABLE = 0x10, FLAG_NOT_TOUCH_MODAL = 0x20,
                FLAG_LAYOUT_IN_SCREEN = 0x100, FLAG_LAYOUT_NO_LIMITS = 0x200, FLAG_WATCH_OUTSIDE_TOUCH = 0x40000;
        public static final int LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS = 3, LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES = 1;
        public int x, y, gravity, layoutInDisplayCutoutMode;
        public LayoutParams(int w, int h, int type, int flags, int format) { super(w, h); }
        public void setFitInsetsTypes(int t) {}
    }
}
