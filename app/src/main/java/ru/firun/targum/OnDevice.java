package ru.firun.targum;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Google's ML Kit translator. Runs on the phone: no key, no billing, no text sent out. */
final class OnDevice {
    private static Translator translator;

    private OnDevice() {}

    /** False in builds made by tools/build-offline.sh, which can't include ML Kit. */
    static boolean included() {
        try {
            Class.forName("com.google.mlkit.nl.translate.Translation");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /** Fetches the language files the first time. Never call on the main thread. */
    static void download() throws IOException {
        await(client().downloadModelIfNeeded(), 300, "The download failed. Check your connection and try again");
    }

    /** Never call on the main thread. */
    static List<String> translate(List<String> texts) throws IOException {
        List<String> out = new ArrayList<String>();
        for (String t : texts) {
            out.add(await(client().translate(t), 20, "On-device translation failed"));
        }
        return out;
    }

    private static synchronized Translator client() {
        if (translator == null) {
            translator = Translation.getClient(new TranslatorOptions.Builder()
                    .setSourceLanguage(TranslateLanguage.HEBREW)
                    .setTargetLanguage(TranslateLanguage.ENGLISH)
                    .build());
        }
        return translator;
    }

    private static <T> T await(Task<T> task, int seconds, String problem) throws IOException {
        try {
            return Tasks.await(task, seconds, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw new IOException(problem, e);
        } catch (TimeoutException e) {
            throw new IOException(problem, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(problem, e);
        }
    }
}
