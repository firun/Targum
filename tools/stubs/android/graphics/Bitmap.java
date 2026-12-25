package android.graphics;
public final class Bitmap implements android.os.Parcelable {
    public enum Config { ALPHA_8, RGB_565, ARGB_4444, ARGB_8888 }
    public enum CompressFormat { JPEG, PNG, WEBP }
    public static Bitmap wrapHardwareBuffer(android.hardware.HardwareBuffer b, ColorSpace c) { return null; }
    public static Bitmap createBitmap(int w, int h, Config c) { return null; }
    public static Bitmap createBitmap(Bitmap b, int x, int y, int w, int h) { return null; }
    public void copyPixelsFromBuffer(java.nio.Buffer b) {}
    public Bitmap copy(Config c, boolean m) { return null; }
    public boolean compress(CompressFormat f, int q, java.io.OutputStream o) { return true; }
    public void recycle() {}
    public int describeContents() { return 0; }
    public void writeToParcel(android.os.Parcel p, int f) {}
}
