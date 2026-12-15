package dev.uminory.orbit;

import android.app.*;
import android.net.Uri;
import android.os.Environment;
import android.webkit.URLUtil;
import android.widget.Toast;

// The system downloader never receives the WebView cookie jar or referrer.
final class Downloads {
    static void offer(Activity activity, String url, String disposition, String mime) {
        String host = Policy.host(url);
        if (host.isEmpty()) {
            Toast.makeText(activity, "仅支持 HTTPS 文件链接", Toast.LENGTH_SHORT).show();
            return;
        }
        String name = URLUtil.guessFileName(url, disposition, mime)
                .replaceAll("[^\\p{L}\\p{N}._ -]", "_");
        if (name.startsWith(".") || name.isEmpty() || name.length() > 75)
            name = "Orbit-" + System.currentTimeMillis();
        final String file = name;
        new AlertDialog.Builder(activity).setTitle("保存到下载目录？")
                .setMessage(host + "\n" + file + "\n\n系统下载器不会携带登录 Cookie。")
                .setNegativeButton("取消", null)
                .setPositiveButton("下载", (dialog, which) -> {
                    try {
                        var request = new DownloadManager.Request(Uri.parse(url))
                                .setTitle(file)
                                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,
                                        "Orbit/" + System.currentTimeMillis() + "-" + file)
                                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                        activity.getSystemService(DownloadManager.class).enqueue(request);
                    } catch (RuntimeException e) {
                        Toast.makeText(activity, "无法启动系统下载", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }
}
