package dev.uminory.orbit;

import android.webkit.WebView;

// The platform-only build cannot address an opaque subframe.
final class Preview {
    Preview(WebView page) {}
    void touch() {}
    void reset() {}
    String prepare(String url) { return "blob:null/ · 不透明来源（基础版）"; }
    void metadata(android.webkit.ValueCallback<String> result) { result.onReceiveValue(null); }
    boolean matchedTop(String url) { return false; }
    void read(android.webkit.ValueCallback<String> result, android.webkit.ValueCallback<byte[]> chunk) { result.onReceiveValue(null); }
    void release() {}
}
