package dev.uminory.orbit;

import android.view.Gravity;
import android.view.View;
import android.webkit.*;
import android.widget.*;
import static android.webkit.WebViewClient.*;

// Covers main-document failures only. Streaming and API failures stay with the site.
final class Recovery extends ScrollView {
    private final TextView message;
    private final Button retry;
    private String target;

    Recovery(WebView page) {
        super(page.getContext());
        setFillViewport(true);
        android.util.TypedValue background = new android.util.TypedValue();
        getContext().getTheme().resolveAttribute(android.R.attr.colorBackground, background, true);
        setBackgroundColor(background.data);
        LinearLayout content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad);
        ImageView icon = new ImageView(getContext());
        icon.setImageResource(R.drawable.orbit);
        content.addView(icon, pad*3, pad*3);
        message = new TextView(getContext());
        message.setTextSize(17);
        message.setGravity(Gravity.CENTER);
        message.setPadding(0, pad, 0, pad);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(message);
        retry = new Button(getContext());
        retry.setText("重试当前页");
        retry.setOnClickListener(v -> {
            if (target != null) page.loadUrl(target);
        });
        content.addView(retry);
        Button home = new Button(getContext());
        home.setText("返回工作区首页");
        home.setOnClickListener(v -> page.loadUrl(Policy.HOME));
        content.addView(home);
        addView(content);
        clear();
    }

    void clear() {
        target = null;
        setVisibility(GONE);
    }

    void fail(WebResourceRequest request, int code) {
        String url = request.getUrl().toString();
        target = Policy.retryable(request.getMethod(), url) ? url : null;
        retry.setVisibility(target != null && !Policy.HOME.equals(target) ? VISIBLE : GONE);
        String reason = switch (code) {
            case ERROR_HOST_LOOKUP, ERROR_CONNECT -> "无法连接站点，请检查网络或代理";
            case ERROR_TIMEOUT, 408, 504 -> "连接超时，请稍后重试";
            case ERROR_FAILED_SSL_HANDSHAKE -> "无法建立安全连接，请检查系统时间和网络";
            case 429 -> "请求过于频繁，请稍后重试";
            default -> code >= 500 ? "服务暂时不可用" : "页面加载失败";
        };
        message.setText(reason + "\n" + Policy.host(url) + " · " + code);
        setVisibility(VISIBLE);
    }
}
