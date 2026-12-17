package dev.uminory.orbit;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.text.format.Formatter;
import android.widget.ProgressBar;
import android.widget.Toast;

// Only Android supplies the destination. No URI is sent back to a page.
final class SaveUi {
    private final Activity activity;
    private ProgressBar bar;
    private AlertDialog progress;
    private int percent = -1;

    SaveUi(Activity activity) { this.activity = activity; }

    String size(long bytes) { return Formatter.formatShortFileSize(activity, bytes); }

    void begin(String name, Runnable cancel) {
        bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        int pad = Math.round(24 * activity.getResources().getDisplayMetrics().density);
        progress = new AlertDialog.Builder(activity).setTitle("正在保存")
                .setMessage(name + "\n请保持页面打开")
                .setNegativeButton("取消", (d, i) -> cancel.run())
                .setOnCancelListener(d -> cancel.run()).create();
        progress.setView(bar, pad, pad / 2, pad, pad);
        progress.setCanceledOnTouchOutside(false);
        progress.show();
    }

    void update(long bytes, long total) {
        if (progress == null || total <= 0) return;
        int next = (int) (100 * bytes / total);
        if (percent == next) return;
        percent = next;
        bar.setIndeterminate(false);
        bar.setProgress(next);
        progress.setMessage(size(bytes) + " / " + size(total) + "  ·  " + next + "%");
    }

    void close() {
        if (progress != null) progress.dismiss();
        progress = null;
    }

    void saved(Uri uri, String type, String name, boolean custom) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        new AlertDialog.Builder(activity).setTitle("已保存")
                .setMessage(name + (custom ? "" : "\nDownload/Orbit"))
                .setPositiveButton("完成", null)
                .setNegativeButton("打开", (d,i) -> launch(uri, type, false))
                .setNeutralButton("分享", (d,i) -> launch(uri, type, true)).show();
    }

    private void launch(Uri uri, String type, boolean share) {
        Intent intent = share ? new Intent(Intent.ACTION_SEND).setType(type)
                .putExtra(Intent.EXTRA_STREAM, uri)
                : new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type);
        if (share) intent.setClipData(android.content.ClipData.newRawUri("Orbit", uri));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { activity.startActivity(share ? Intent.createChooser(intent, "分享文件") : intent); }
        catch (RuntimeException e) {
            Toast.makeText(activity, "无法打开，请在文件管理器中查看", Toast.LENGTH_LONG).show();
        }
    }
}
