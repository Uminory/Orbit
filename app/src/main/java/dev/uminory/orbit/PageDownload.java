package dev.uminory.orbit;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.webkit.WebView;
import android.webkit.MimeTypeMap;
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
    private boolean isolated;
    private final SaveUi status;
    private final int saveId;
    private Runnable afterPicker;
    private Uri selected;
    private String savedType, savedName;
    private final Runnable timeout = () -> finish("页面未响应，请重新下载");

    boolean active() { return active; }
    private AlertDialog dialog;
    private long offset;
    private long expected = -1;
    private Uri file;
    private OutputStream out;

    PageDownload(Activity activity, WebView page, Preview preview, int saveId) {
        this.saveId = saveId;
        status = new SaveUi(activity);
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
        boolean opaque = url.startsWith("blob:null/");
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
        active = true;
        if (opaque || preview.matchedTop(url)) {
            isolated = true;
            // Anchor notifications and DownloadListener use different WebView queues.
            ui.postDelayed(() -> {
                if (!active) return;
                if (!Policy.workspace(page.getUrl())) { cancel(); return; }
                String problem = preview.prepare(url);
                if (problem != null) { explain(problem); return; }
                ui.postDelayed(timeout, 15000);
                preview.metadata(raw -> {
                    ui.removeCallbacks(timeout);
                    if (!active) return;
                    JSONObject info = new JSONObject();
                    try {
                        if (raw != null && raw.length() < 4096) info = new JSONObject(raw);
                    } catch (org.json.JSONException ignored) {}
                    confirm(disposition, mime, null, info);
                });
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
                confirm(disposition, mime, null, new JSONObject());
            });
        } else confirm(disposition, mime, url, new JSONObject());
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

    private void confirm(String header, String hint, String data, JSONObject info) {
        long length = info.optLong("size", -1);
        if (isolated && length < 0) { explain("预览文件已失效或无法读取"); return; }
        if (length > LocalFile.MAX_BLOB) { explain("临时文件超过 128 MiB"); return; }
        String blobType = LocalFile.mime("", info.optString("type"));
        String mime = blobType.equals("application/octet-stream") ? hint : blobType;
        var types = MimeTypeMap.getSingleton();
        String suffix = switch (mime) {
            case "text/markdown", "text/x-markdown" -> "md";
            case "text/plain" -> "txt";
            default -> types.getExtensionFromMimeType(mime);
        };
        String guess = info.optString("suggested");
        boolean inferred = guess.matches("md|txt|pdf|png|jpg|zip")
                && (mime.equals("application/octet-stream") || mime.equals("text/plain"))
                && (FileNames.extension(FileNames.disposition(header)).isEmpty()
                    || FileNames.disposition(header).equalsIgnoreCase("download.bin"));
        String name = FileNames.suggest(info.optString("name"), header, inferred ? guess : suffix);
        EditText input = new EditText(activity);
        input.setSingleLine();
        input.setSaveEnabled(false);
        input.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT |
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setText(name);
        input.setSelectAllOnFocus(true);
        AlertDialog editor = new AlertDialog.Builder(activity).setTitle("保存到 Download/Orbit")
                .setMessage((inferred ? "根据内容建议后缀，请核对" : "可修改文件名和后缀") + "\n" + mime + (length >= 0 ? "  ·  " + status.size(length) : ""))
                .setView(input)
                .setNegativeButton("取消", (d,i) -> cancel())
                .setOnCancelListener(d -> cancel())
                .setNeutralButton("另存为…", null).setPositiveButton("保存", null).create();
        dialog = editor;
        editor.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        editor.show();
        android.view.View.OnClickListener submit = v -> {
            if (!active || !Policy.workspace(page.getUrl())) { cancel(); return; }
            String chosen = input.getText().toString();
            if (chosen.isEmpty() || !chosen.equals(FileNames.clean(chosen))) {
                input.setError("请缩短文件名并移除路径或特殊字符");
                return;
            }
            String type = switch (FileNames.extension(chosen)) {
                case "md", "markdown" -> "text/markdown";
                case "txt" -> "text/plain";
                default -> types.getMimeTypeFromExtension(FileNames.extension(chosen));
            };
            editor.dismiss();
            dialog = null;
            String finalType = type == null ? "application/octet-stream" : type;
            if (v == editor.getButton(AlertDialog.BUTTON_NEUTRAL)) {
                afterPicker = () -> save(chosen, finalType, data, null);
                Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType(finalType)
                        .putExtra(Intent.EXTRA_TITLE, chosen);
                try { activity.startActivityForResult(create, saveId); }
                catch (RuntimeException e) { finish("无法打开系统保存窗口"); }
            } else save(chosen, finalType, data, null);
        };
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(submit);
        editor.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(submit);
    }

    boolean destination(int id, int result, Intent data) {
        if (id != saveId || afterPicker == null) return false;
        Runnable resume = afterPicker;
        afterPicker = null;
        if (result != Activity.RESULT_OK || !active || !Policy.workspace(page.getUrl())) {
            cancel();
            return true;
        }
        Uri uri = data == null ? null : data.getData();
        if (uri == null || !"content".equals(uri.getScheme()) ||
                activity.checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(),
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            finish("无法写入所选位置");
            return true;
        }
        selected = uri;
        resume.run();
        return true;
    }

    private void save(String name, String mime, String data, String text) {
        savedType = mime;
        savedName = name;
        status.begin(name, this::cancel);
        IO.execute(() -> {
            try {
                file = selected;
                if (file == null) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                    values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Orbit");
                    values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                    file = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                }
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
                status.update(0, expected);
                if (expected == 0) finish(null); else poll(0);
                return;
            }
            writeChunk(next, value, null);
        };
        if (isolated) preview.read(value -> result.onReceiveValue(value == null ? null : "\"" + value + "\""),
                expected < 0 ? null : packet -> {
                    ui.removeCallbacks(timeout);
                    if (active) writeChunk(next, null, packet);
                });
        else page.evaluateJavascript(READ.replace("SLOT", key).replace("OFFSET", Long.toString(next)), result);
    }

    // ArrayBuffer frames have a four-byte sequence number already checked by Preview.
    private void writeChunk(long next, String encoded, byte[] packet) {
        IO.execute(() -> {
            try {
                int start = packet == null ? 0 : 4;
                byte[] bytes = packet == null ? Base64.getDecoder().decode(encoded) : packet;
                if (bytes.length - start != next - offset) throw new IOException();
                out.write(bytes, start, bytes.length - start);
                ui.post(() -> {
                    if (!active) return;
                    offset = next;
                    status.update(offset, expected);
                    if (offset == expected) finish(null); else poll(0);
                });
            } catch (Exception e) { ui.post(() -> finish("写入失败，请重新下载")); }
        });
    }

    void cancel() { finish(""); }
    void abandon() { pinned = false; cancel(); }

    private void finish(String error) {
        if (!active) return;
        active = false;
        afterPicker = null;
        status.close();
        if (isolated) preview.release();
        ui.removeCallbacks(timeout);
        if (dialog != null) dialog.dismiss();
        dialog = null;
        if (pinned && !activity.isDestroyed() && page.isAttachedToWindow())
            page.evaluateJavascript("delete " + key, null);
        IO.execute(() -> {
            boolean saved = false;
            try {
                if (out != null) out.close();
                if (error == null && selected != null) saved = true;
                else if (error == null && file != null) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    saved = resolver.update(file, values, null, null) == 1;
                }
            } catch (Exception ignored) {}
            if (!saved && file != null && selected == null) {
                try { resolver.delete(file, null, null); } catch (RuntimeException ignored) {}
            }
            if (saved) {
                try (var cursor = resolver.query(file, new String[]{MediaStore.MediaColumns.DISPLAY_NAME},
                        null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) savedName = cursor.getString(0);
                } catch (RuntimeException ignored) {}
                ui.post(() -> status.saved(file, savedType, savedName, selected != null));
            } else {
                String message = error == null ? "保存失败" : error;
                if (selected != null) message += " 所选位置可能保留未完成的文件";
                String text = message.trim();
                if (!text.isEmpty()) ui.post(() -> note(text));
            }
        });
    }

    private void note(String message) {
        Toast.makeText(activity.getApplicationContext(), message, Toast.LENGTH_LONG).show();
    }
}
