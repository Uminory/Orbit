package dev.uminory.orbit;

import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.webkit.PermissionRequest;
import android.webkit.WebView;
import android.widget.Toast;

// WebView permission callbacks and Activity lifecycle callbacks run on the UI thread.
final class Microphone {
    static final int REQUEST = 42;
    private static final String MIC = Manifest.permission.RECORD_AUDIO;
    private static final String AUDIO = PermissionRequest.RESOURCE_AUDIO_CAPTURE;
    private final MainActivity activity;
    private final WebView page;
    private PermissionRequest pending;
    private AlertDialog dialog;
    private boolean resumed;
    private boolean awaitingAndroid;

    Microphone(MainActivity activity, WebView page) {
        this.activity = activity;
        this.page = page;
    }

    private boolean eligible(PermissionRequest request) {
        return !activity.isFinishing() && !activity.isDestroyed()
                && Policy.microphone(page.getUrl(), request.getOrigin().toString());
    }

    void request(PermissionRequest request) {
        String source = Policy.host(request.getOrigin().toString());
        if (!eligible(request)) {
            request.deny();
            note("已拦截媒体请求 · " + (source.isEmpty() ? "非可信来源" : source));
            return;
        }
        if (!resumed || pending != null || awaitingAndroid ||
                !java.util.Arrays.asList(request.getResources()).contains(AUDIO)) {
            request.deny();
            return;
        }
        // PermissionRequest has no user-gesture flag. Require an explicit site decision.
        pending = request;
        dialog = new AlertDialog.Builder(activity)
                .setTitle("允许网页使用麦克风？")
                .setMessage(Policy.SITE + " 将能采集音频。仅在你主动使用网页语音时允许。")
                .setPositiveButton("允许本次", (d, i) -> {
                    if (pending != request) return;
                    dialog = null;
                    if (!resumed || !eligible(request)) { deny(); return; }
                    if (hasPermission()) grantIfReady();
                    else {
                        awaitingAndroid = true;
                        activity.requestPermissions(new String[]{MIC}, REQUEST);
                    }
                })
                .setNegativeButton("拒绝", (d, i) -> { if (pending == request) deny(); })
                .setOnCancelListener(d -> { if (pending == request) deny(); })
                .show();
    }

    private boolean hasPermission() {
        return activity.checkSelfPermission(MIC) == PackageManager.PERMISSION_GRANTED;
    }

    void result(String[] names, int[] results) {
        if (!awaitingAndroid) return;
        awaitingAndroid = false;
        if (pending == null) return;
        if (names.length != 1 || !MIC.equals(names[0]) || results.length != 1
                || results[0] != PackageManager.PERMISSION_GRANTED) {
            deny();
            note("麦克风未授权，可在系统设置 → Orbit → 权限中开启");
            return;
        }
        grantIfReady();
    }

    private void grantIfReady() {
        if (!resumed || pending == null || dialog != null || awaitingAndroid) return;
        if (!eligible(pending) || !hasPermission()) { deny(); return; }
        PermissionRequest request = pending;
        pending = null;
        request.grant(new String[]{AUDIO});
    }

    void resume() {
        resumed = true;
        grantIfReady();
    }

    void pause() { resumed = false; }

    void canceled(PermissionRequest request) {
        if (pending != request) return;
        pending = null;
        if (dialog != null) dialog.dismiss();
        dialog = null;
        // Consume the matching Android result before accepting another request.
    }

    void deny() {
        PermissionRequest request = pending;
        if (request == null) return;
        canceled(request);
        request.deny();
    }

    private void note(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
    }
}
