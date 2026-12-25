package com.google.mlkit.nl.translate;
public interface Translator extends java.io.Closeable {
    com.google.android.gms.tasks.Task<Void> downloadModelIfNeeded();
    com.google.android.gms.tasks.Task<String> translate(String s);
    void close();
}
