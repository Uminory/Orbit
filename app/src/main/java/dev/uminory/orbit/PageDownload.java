package dev.uminory.orbit;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.webkit.WebView;
import android.widget.Toast;
import java.io.*;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.*;
import org.json.JSONObject;

// One file at a time. The page cannot initiate native writes or supply a destination.
final class PageDownload {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Activity activity;
    private final WebView page;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ContentResolver resolver;
    private final String key = "window.__orbit_" + UUID.randomUUID().toString().replace("-", "");
    private boolean active;
    private boolean pinned;
    private final Runnable timeout = () -> finish("页面未响应，请重新下载");

    boolean active() { return active; }
    private AlertDialog dialog;
    private long offset;
    private long expected = -1;
    private Uri file;
    private OutputStream out;

    PageDownload(Activity activity, WebView page) {
        this.activity = activity;
        this.page = page;
        resolver = activity.getContentResolver();
    }

    // Pin a live object before showing the confirmation. No HTTP fallback or native JS bridge.
    static final String PIN = """
        (() => {
          if (location.origin !== 'https://antigravity.google.com') return false;
          const url = new URL(URL_VALUE);
          if (url.protocol !== 'blob:' || url.origin !== location.origin) return false;
          const state = SLOT = {reply:'wait'};
          fetch(url, {credentials:'omit', redirect:'error'}).then(r => {
            if (!r.ok) throw Error();
            return r.blob();
          }).then(b => { state.blob=b; state.reply='size:'+b.size; })
            .catch(() => { state.reply='error'; });
          return true;
        })()
        """;
    static final String READ = """
        (() => {
          const s = SLOT;
          if (!s || location.origin !== 'https://antigravity.google.com') return 'error';
          const reply=s.reply;
          if (reply !== 'wait' && reply !== 'error' && OFFSET < s.blob.size) {
            s.reply='wait';
            const reader=new FileReader();
            reader.onload=()=>{s.reply=reader.result.split(',')[1];};
            reader.onerror=reader.onabort=()=>{s.reply='error';};
            reader.readAsDataURL(s.blob.slice(OFFSET, OFFSET+196608));
          }
          return reply;
        })()
        """;

    void offer(String url, String disposition, String hint) {
        final boolean blob = url.startsWith("blob:");
        if ((!blob && url.length() > LocalFile.MAX_DATA) || (blob && url.length() > 2048)) {
            note("文件链接过大，无法保存"); return;
        }
        String mime;
        try { mime = LocalFile.mime(url, hint); }
        catch (IllegalArgumentException e) { note("文件链接格式错误"); return; }
        String name = Downloads.name("https://antigravity.google.com/download", disposition, mime);
        active = true;
        if (blob) {
            pinned = true;
            String script = PIN.replace("SLOT", key).replace("URL_VALUE", JSONObject.quote(url));
            ui.postDelayed(timeout, 15000);
            page.evaluateJavascript(script, value -> {
                ui.removeCallbacks(timeout);
                if (!active) return;
                if (!"true".equals(value)) {
                    String host = Policy.host(url.substring(5));
                    finish("无法读取临时文件 · " + (host.isEmpty() ? "未知来源" : host));
                    return;
                }
                confirm(name, mime, null);
            });
        } else confirm(name, mime, url);
    }

    private void confirm(String name, String mime, String data) {
        dialog = new AlertDialog.Builder(activity).setTitle("保存网页生成的文件？")
                .setMessage(name + "\n" + mime + "\nDownload/Orbit")
                .setNegativeButton("取消", (d,i) -> cancel())
                .setOnCancelListener(d -> cancel())
                .setPositiveButton("保存", (d,i) -> {
                    if (!active || !Policy.workspace(page.getUrl())) { cancel(); return; }
                    note("正在保存，请保持页面打开");
                    IO.execute(() -> {
                        try {
                            ContentValues values = new ContentValues();
                            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                            values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                            values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Orbit");
                            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                            file = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                            if (file == null) throw new IOException();
                            out = resolver.openOutputStream(file);
                            if (out == null) throw new IOException();
                            if (data != null) {
                                out.write(LocalFile.decode(data));
                                ui.post(() -> finish(null));
                            } else ui.post(() -> poll(0));
                        } catch (Exception e) { ui.post(() -> finish("文件数据无效或存储空间不足")); }
                    });
                }).show();
    }

    private void poll(int waits) {
        if (!active) return;
        if (!Policy.workspace(page.getUrl()) || waits > 300) { finish("临时文件读取超时"); return; }
        // The script starts the next slice while returning the previous one.
        long next = expected < 0 ? 0 : Math.min(expected, offset + 196608);
        ui.postDelayed(timeout, 15000);
        page.evaluateJavascript(READ.replace("SLOT", key).replace("OFFSET", Long.toString(next)), raw -> {
            ui.removeCallbacks(timeout);
            if (!active) return;
            if ("\"wait\"".equals(raw)) { ui.postDelayed(() -> poll(waits+1), 40); return; }
            if (raw == null || !raw.startsWith("\"") || raw.length() > 262146 || "\"error\"".equals(raw)) {
                finish("临时文件已失效或页面不允许读取，请重新下载"); return;
            }
            String value = raw.substring(1, raw.length()-1);
            if (expected < 0) {
                if (!value.startsWith("size:")) { finish("无效的文件信息"); return; }
                try { expected = Long.parseLong(value.substring(5)); }
                catch (RuntimeException e) { finish("无法读取文件大小"); return; }
                if (expected < 0 || expected > LocalFile.MAX_BLOB) { finish("临时文件超过 128 MiB"); return; }
                if (expected == 0) finish(null); else poll(0);
                return;
            }
            IO.execute(() -> {
                try {
                    byte[] chunk = Base64.getDecoder().decode(value);
                    if (chunk.length != next-offset) throw new IOException();
                    out.write(chunk);
                    ui.post(() -> {
                        offset = next;
                        if (offset == expected) finish(null); else poll(0);
                    });
                } catch (Exception e) { ui.post(() -> finish("写入失败，请重新下载")); }
            });
        });
    }

    void cancel() { finish(""); }
    void abandon() { pinned = false; cancel(); }

    private void finish(String error) {
        if (!active) return;
        active = false;
        ui.removeCallbacks(timeout);
        if (dialog != null) dialog.dismiss();
        dialog = null;
        if (pinned && !activity.isDestroyed() && page.isAttachedToWindow())
            page.evaluateJavascript("delete " + key, null);
        IO.execute(() -> {
            boolean saved = false;
            try {
                if (out != null) out.close();
                if (error == null && file != null) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    saved = resolver.update(file, values, null, null) == 1;
                }
            } catch (Exception ignored) {}
            if (!saved && file != null) {
                try { resolver.delete(file, null, null); } catch (RuntimeException ignored) {}
            }
            String text = saved ? "已保存到 Download/Orbit" : error == null ? "保存失败" : error;
            if (!text.isEmpty()) ui.post(() -> note(text));
        });
    }

    private void note(String message) {
        Toast.makeText(activity.getApplicationContext(), message, Toast.LENGTH_LONG).show();
    }
}
