package ru.firun.targum;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/** Translation cache, monthly usage counters and settings. */
final class Store extends SQLiteOpenHelper {
    static final int CHAR_LIMIT = 450000;
    static final int IMAGE_LIMIT = 900;
    private static final int MAX_ROWS = 20000;
    private static Store instance;

    private final SharedPreferences prefs;

    static synchronized Store get(Context c) {
        if (instance == null) instance = new Store(c.getApplicationContext());
        return instance;
    }

    private Store(Context c) {
        super(c, "cache.db", null, 1);
        prefs = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE cache (src TEXT PRIMARY KEY, dst TEXT NOT NULL)");
        db.execSQL("CREATE TABLE template (src TEXT PRIMARY KEY, dst TEXT NOT NULL)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {}

    // On-device results are kept apart, so better cloud translations replace them once a key is added.
    private static String engine(boolean cloud) { return cloud ? "" : "\u0002"; }

    String lookup(String source, boolean cloud) {
        String exact = query("cache", engine(cloud) + source);
        if (exact != null) return exact;
        if (NumberTemplate.numbers(source).isEmpty()) return null;
        String template = query("template", engine(cloud) + NumberTemplate.mask(source));
        return template == null ? null : NumberTemplate.fill(template, source);
    }

    private String query(String table, String src) {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT dst FROM " + table + " WHERE src = ?", new String[] {src});
        try {
            return c.moveToFirst() ? c.getString(0) : null;
        } finally {
            c.close();
        }
    }

    void remember(String source, String target, boolean cloud) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("INSERT OR REPLACE INTO cache VALUES (?, ?)", new Object[] {engine(cloud) + source, target});
        NumberTemplate t = NumberTemplate.from(source, target);
        if (t != null) {
            db.execSQL("INSERT OR REPLACE INTO template VALUES (?, ?)", new Object[] {engine(cloud) + t.source, t.target});
        }
    }

    void prune() {
        for (String table : new String[] {"cache", "template"}) {
            getWritableDatabase().execSQL("DELETE FROM " + table + " WHERE rowid <= "
                    + "(SELECT MAX(rowid) FROM " + table + ") - " + MAX_ROWS);
        }
    }

    void clearCache() {
        getWritableDatabase().execSQL("DELETE FROM cache");
        getWritableDatabase().execSQL("DELETE FROM template");
    }

    // Google resets its free tier on Pacific time.
    private static String month() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("America/Los_Angeles"));
        return f.format(new Date());
    }

    int charsUsed() { return prefs.getInt("chars-" + month(), 0); }
    int imagesUsed() { return prefs.getInt("images-" + month(), 0); }

    /** Counts before sending, so a lost answer can never lead to under-counting. */
    synchronized boolean spendChars(int n) {
        int used = charsUsed();
        if (used + n > CHAR_LIMIT) return false;
        prefs.edit().putInt("chars-" + month(), used + n).apply();
        return true;
    }

    synchronized boolean spendImage() {
        int used = imagesUsed();
        if (used + 1 > IMAGE_LIMIT) return false;
        prefs.edit().putInt("images-" + month(), used + 1).apply();
        return true;
    }

    Set<String> liveApps() {
        return new HashSet<String>(prefs.getStringSet("live", new HashSet<String>()));
    }

    void setLive(String pkg, boolean on) {
        Set<String> apps = liveApps();
        if (on) apps.add(pkg); else apps.remove(pkg);
        prefs.edit().putStringSet("live", apps).apply();
    }

    boolean offlineReady() { return prefs.getBoolean("offline", false) && OnDevice.included(); }
    void setOfflineReady() { prefs.edit().putBoolean("offline", true).apply(); }
    /** Whether Targum is started. Stopping it leaves the accessibility permission alone. */
    boolean enabled() { return prefs.getBoolean("enabled", true); }
    void setEnabled(boolean on) { prefs.edit().putBoolean("enabled", on).apply(); }
    boolean showButton() { return prefs.getBoolean("button", true); }
    void setShowButton(boolean on) { prefs.edit().putBoolean("button", on).apply(); }
    int buttonX(int fallback) { return prefs.getInt("bx", fallback); }
    int buttonY(int fallback) { return prefs.getInt("by", fallback); }
    void setButton(int x, int y) { prefs.edit().putInt("bx", x).putInt("by", y).apply(); }
}
