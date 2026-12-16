package dev.uminory.orbit;

import android.app.*;
import android.net.Uri;
import android.os.Environment;
import android.webkit.URLUtil;
import android.widget.Toast;

// The system downloader never receives the WebView cookie jar or referrer.
final class Downloads {
    static void open(Activity activity) {
        try {
            activity.startActivity(new android.content.Intent(DownloadManager.ACTION_VIEW_DOWNLOADS));
        } catch (RuntimeException e) {
            Toast.makeText(activity, "请在文件管理器中打开 Download/Orbit", Toast.LENGTH_LONG).show();
        }
    }

    static String name(String url, String disposition, String mime) {
        String name = URLUtil.guessFileName(url, disposition, mime)
                .replaceAll("[^\\p{L}\\p{N}._ -]", "_");
        if (name.startsWith(".") || name.isEmpty() || name.length() > 75)
            return "Orbit-" + System.currentTimeMillis();
        return name;
    }

    static void offer(Activity activity, String url, String disposition, String mime, long size) {
        String host = Policy.host(url);
        if (host.isEmpty()) {
            Toast.makeText(activity, url.startsWith("http:") ? "不允许明文 HTTP 下载" : "无法识别此下载地址", Toast.LENGTH_SHORT).show();
            return;
        }
        String file = name(url, disposition, mime);
        String length = size > 0 ? " · " + android.text.format.Formatter.formatFileSize(activity, size) : "";
        new AlertDialog.Builder(activity).setTitle("保存到下载目录？")
                .setMessage(host + "\n" + file + length + "\n\n系统下载器不会携带登录 Cookie。")
                .setNegativeButton("取消", null)
                .setPositiveButton("下载", (dialog, which) -> {
                    try {
                        var request = new DownloadManager.Request(Uri.parse(url))
                                .setTitle(file)
                                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,
                                        "Orbit/" + System.currentTimeMillis() + "-" + file)
                                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                        activity.getSystemService(DownloadManager.class).enqueue(request);
                        Toast.makeText(activity, "已加入下载队列 · Download/Orbit", Toast.LENGTH_SHORT).show();
                    } catch (RuntimeException e) {
                        Toast.makeText(activity, "无法启动系统下载", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }
}
