package dev.uminory.orbit;

import android.webkit.WebView;
import java.util.function.Consumer;

// No script injection in the platform-only build.
final class Reading {
    Reading(WebView page, Consumer<Runnable> undo) {}
    boolean available() { return false; }
    void wrap(boolean enabled) {}
    void reset() {}
    boolean jump(boolean bottom) { return false; }
}
