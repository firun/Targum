package ru.firun.targum;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/** Setup, usage counters and the list of apps with live mode on. */
public final class MainActivity extends Activity {
    private LinearLayout page;
    private Store store;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = Store.get(this);
        ScrollView scroll = new ScrollView(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(12), dp(20), dp(32));
        scroll.addView(page);
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        page.removeAllViews();
        heading("1. Translator");
        final boolean hasKey = KeyVault.load(this) != null;
        text(hasKey ? "Using Google Cloud. Your key is saved, encrypted on this phone."
                : store.offlineReady() ? "Using Google's on-device translator. Text stays on this phone. Add an API key for better quality and image scans."
                : "Choose one: download the free offline translator, or add a Google Cloud API key.");
        if (OnDevice.included() && !hasKey) {
            button(store.offlineReady() ? "Test offline translator" : "Download offline translator (about 30 MB)", new Runnable() {
                @Override public void run() { prepareOffline(); }
            });
        }
        final EditText input = new EditText(this);
        input.setHint(hasKey ? "Paste a new key to replace it" : "Paste your API key");
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        page.addView(input);
        button("Save key", new Runnable() {
            @Override public void run() { saveKey(input.getText().toString().trim()); }
        });
        if (hasKey) {
            button("Test key", new Runnable() {
                @Override public void run() { testKey(); }
            });
            button("Remove key", new Runnable() {
                @Override public void run() {
                    KeyVault.clear(MainActivity.this);
                    render();
                }
            });
        }

        heading("2. Screen access");
        boolean on = TranslatorService.running != null;
        text(on && !store.enabled() ? "Targum is stopped. Start it here or with its Quick Settings button."
                : on ? "Targum is on. Tap the floating button to translate; hold it for more."
                : Build.VERSION.SDK_INT < 33 ? "Off. Turn on Targum in Accessibility settings."
                : "Off. Turn on Targum in Accessibility settings. If Android says the setting is restricted, open App info, then the three-dot menu, then Allow restricted settings.");
        if (on) {
            button(store.enabled() ? "Stop Targum" : "Start Targum", new Runnable() {
                @Override public void run() {
                    if (TranslatorService.running != null) TranslatorService.running.setEnabled(!store.enabled());
                    render();
                }
            });
        }
        button("Accessibility settings", new Runnable() {
            @Override public void run() { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
        });
        if (!on && Build.VERSION.SDK_INT >= 33) {
            button("App info", new Runnable() {
                @Override public void run() {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", getPackageName(), null)));
                }
            });
        }
        Switch show = new Switch(this);
        show.setText("Show floating button");
        show.setTextSize(16);
        show.setMinHeight(dp(48));
        show.setChecked(store.showButton());
        show.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                store.setShowButton(checked);
                if (TranslatorService.running != null) TranslatorService.running.updateButton();
            }
        });
        page.addView(show);

        heading("Live apps");
        Set<String> live = new TreeSet<String>(store.liveApps());
        text(live.isEmpty() ? "None. Open an app, hold the floating button and choose Go live."
                : "Hebrew in these apps is translated automatically, through Google Cloud if a key is saved. Tap one to stop.");
        for (final String pkg : live) {
            button("Stop: " + TranslatorService.appName(this, pkg), new Runnable() {
                @Override public void run() {
                    if (TranslatorService.running != null) TranslatorService.running.setLive(pkg, false);
                    else store.setLive(pkg, false);
                    render();
                }
            });
        }

        heading("Google Cloud use this month");
        text(String.format("%,d of %,d characters\n%,d of %,d image scans\nTargum stops at these limits, below Google's free allowance. Usage outside this app isn't counted.",
                store.charsUsed(), Store.CHAR_LIMIT, store.imagesUsed(), Store.IMAGE_LIMIT));
        button("Clear saved translations", new Runnable() {
            @Override public void run() {
                store.clearCache();
                toast("Cleared");
            }
        });
    }

    private void saveKey(String key) {
        if (key.isEmpty()) {
            toast("Paste a key first");
            return;
        }
        try {
            KeyVault.save(this, key);
            toast("Key saved");
            render();
        } catch (Exception e) {
            toast("Could not save the key: " + e.getMessage());
        }
    }

    private void prepareOffline() {
        toast("Preparing the offline translator\u2026");
        final String hello = "\u05E9\u05DC\u05D5\u05DD";
        new Thread(new Runnable() {
            @Override public void run() {
                String message;
                try {
                    OnDevice.download();
                    message = "Works: " + hello + " = "
                            + OnDevice.translate(Collections.singletonList(hello)).get(0);
                    store.setOfflineReady();
                } catch (IOException e) {
                    message = e.getMessage();
                }
                final String result = message;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        toast(result);
                        if (!isDestroyed()) render();
                    }
                });
            }
        }).start();
    }

    private void testKey() {
        final String key = KeyVault.load(this);
        final String hello = "\u05E9\u05DC\u05D5\u05DD";
        new Thread(new Runnable() {
            @Override public void run() {
                String message;
                try {
                    if (!store.spendChars(hello.length())) throw new IOException("Monthly limit reached");
                    message = "Works: " + hello + " = "
                            + new GoogleClient().translate(key, Collections.singletonList(hello)).get(0);
                } catch (IOException e) {
                    message = e.getMessage() == null ? "Could not reach Google" : e.getMessage();
                }
                final String result = message;
                runOnUiThread(new Runnable() {
                    @Override public void run() { toast(result); }
                });
            }
        }).start();
    }

    private void heading(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(20);
        t.setTextColor(0xFF1F5F5B);
        t.setPadding(0, dp(20), 0, dp(4));
        page.addView(t);
    }

    private void text(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(16);
        t.setPadding(0, 0, 0, dp(6));
        page.addView(t);
    }

    private void button(String s, final Runnable action) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        page.addView(b);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
