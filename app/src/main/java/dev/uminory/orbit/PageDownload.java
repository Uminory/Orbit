package dev.uminory.orbit;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.webkit.WebView;
import android.widget.Toast;
import android.widget.EditText;
import java.nio.charset.StandardCharsets;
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
    private final Preview preview;
    private boolean opaque;
    private final Runnable timeout = () -> finish("页面未响应，请重新下载");

    boolean active() { return active; }
    private AlertDialog dialog;
    private long offset;
    private long expected = -1;
    private Uri file;
    private OutputStream out;

    PageDownload(Activity activity, WebView page, Preview preview) {
        this.preview = preview;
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
        opaque = url.startsWith("blob:null/");
        if (blob && !opaque) {
            String problem = LocalFile.blobProblem(url);
            if (problem != null) {
                active = true;
                explain(problem);
                return;
            }
        }
        String mime;
        try { mime = LocalFile.mime(url, hint); }
        catch (IllegalArgumentException e) { note("文件链接格式错误"); return; }
        String name = Downloads.name("https://antigravity.google.com/download", disposition, mime);
        active = true;
        if (opaque) {
            // Anchor notifications and DownloadListener use different WebView queues.
            ui.postDelayed(() -> {
                if (!active) return;
                if (!Policy.workspace(page.getUrl())) { cancel(); return; }
                String problem = preview.prepare(url);
                if (problem == null) confirm(name, mime, null);
                else explain(problem);
            }, 80);
        } else if (blob) {
            pinned = true;
            String script = PIN.replace("SLOT", key).replace("URL_VALUE", JSONObject.quote(url));
            ui.postDelayed(timeout, 15000);
            page.evaluateJavascript(script, value -> {
                ui.removeCallbacks(timeout);
                if (!active) return;
                if (!"true".equals(value)) {
                    explain("false".equals(value) ? "同源 blob · 页面来源校验未通过"
                            : "同源 blob · 页面脚本未返回有效结果");
                    return;
                }
                confirm(name, mime, null);
            });
        } else confirm(name, mime, url);
    }

    private void explain(String reason) {
        dialog = new AlertDialog.Builder(activity)
                .setTitle("无法从当前页面读取文件")
                .setMessage(reason + "\n\n请退出预览，尝试从对话卡片或文件列表下载。"
                        + "如果是文本，复制后可双指长按打开工具，选择「粘贴保存文本」。")
                .setPositiveButton("知道了", (d,i) -> cancel())
                .setOnCancelListener(d -> cancel()).show();
    }

    void pasteText() {
        active = true;
        EditText input = new EditText(activity);
        input.setHint("长按粘贴已复制的文本");
        input.setMinLines(3);
        input.setMaxLines(8);
        input.setSaveEnabled(false);
        input.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        AlertDialog editor = new AlertDialog.Builder(activity)
                .setTitle("保存文本到 Download/Orbit")
                .setMessage("仅保存下方内容，不包含原始附件或图片。")
                .setView(input)
                .setPositiveButton("保存 .md", null)
                .setNeutralButton("保存 .txt", null)
                .setNegativeButton("取消", (d,i) -> cancel())
                .setOnCancelListener(d -> cancel()).create();
        dialog = editor;
        editor.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        editor.show();
        for (int id : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL}) {
            editor.getButton(id).setOnClickListener(v -> {
                if (!active || !Policy.workspace(page.getUrl())) { cancel(); return; }
                if (input.length() == 0 || input.length() > 1_000_000) {
                    input.setError("请输入 1 至 100 万个字符"); return;
                }
                String text = input.getText().toString();
                editor.dismiss();
                dialog = null;
                boolean md = id == AlertDialog.BUTTON_POSITIVE;
                save("Orbit-" + System.currentTimeMillis() + (md ? ".md" : ".txt"),
                        md ? "text/markdown" : "text/plain", null, text);
            });
        }
    }

    private void confirm(String name, String mime, String data) {
        dialog = new AlertDialog.Builder(activity).setTitle("保存网页生成的文件？")
                .setMessage(name + "\n" + mime + "\nDownload/Orbit")
                .setNegativeButton("取消", (d,i) -> cancel())
                .setOnCancelListener(d -> cancel())
                .setPositiveButton("保存", (d,i) -> {
                    if (!active || !Policy.workspace(page.getUrl())) { cancel(); return; }
                    save(name, mime, data, null);
                }).show();
    }

    private void save(String name, String mime, String data, String text) {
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
                if (data != null || text != null) {
                    out.write(text == null ? LocalFile.decode(data) : text.getBytes(StandardCharsets.UTF_8));
                    ui.post(() -> finish(null));
                } else ui.post(() -> poll(0));
            } catch (Exception e) { ui.post(() -> finish("文件数据无效或存储空间不足")); }
        });
    }

    private void poll(int waits) {
        if (!active) return;
        if (!Policy.workspace(page.getUrl()) || waits > 300) { finish("临时文件读取超时"); return; }
        // The script starts the next slice while returning the previous one.
        long next = expected < 0 ? 0 : Math.min(expected, offset + 196608);
        ui.postDelayed(timeout, 15000);
        android.webkit.ValueCallback<String> result = raw -> {
            ui.removeCallbacks(timeout);
            if (!active) return;
            if ("\"wait\"".equals(raw)) { ui.postDelayed(() -> poll(waits+1), 40); return; }
            if (raw == null || !raw.startsWith("\"") || raw.length() > 262146 || "\"error\"".equals(raw)) {
                finish(expected < 0 ? "临时文件读取失败 · 链接可能已失效或被页面限制" : "临时文件分块读取中断"); return;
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
        };
        if (opaque) preview.read(value -> result.onReceiveValue(value == null ? null : "\"" + value + "\""));
        else page.evaluateJavascript(READ.replace("SLOT", key).replace("OFFSET", Long.toString(next)), result);
    }

    void cancel() { finish(""); }
    void abandon() { pinned = false; cancel(); }

    private void finish(String error) {
        if (!active) return;
        active = false;
        if (opaque) preview.release();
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
