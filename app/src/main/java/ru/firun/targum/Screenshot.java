package ru.firun.targum;

import android.graphics.Bitmap;

/** Receives one picture of the screen. Called on the worker thread. */
interface Screenshot {
    void taken(Bitmap picture);
    void failed(String reason);
}
