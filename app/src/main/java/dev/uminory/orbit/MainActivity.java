package dev.uminory.orbit;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import android.window.OnBackInvokedDispatcher;

public final class MainActivity extends Activity {
    private WebView page;
    private Microphone microphone;
    private TextView origin;
    private ProgressBar progress;
    private Button retry;
    private ImageView launchIcon;
    private ValueCallback<Uri[]> selection;
    private int pickerId = 100;
    private boolean signedInRoute;
    private long lastBack;
    private AlertDialog external;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        WebView.setWebContentsDebuggingEnabled(false);
        page = new WebView(this);
        microphone = new Microphone(this, page);
        WebSettings s = page.getSettings();
        // Chromium handles Vary, freshness and revalidation, including versioned gstatic URLs.
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSafeBrowsingEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setUserAgentString(Policy.browserUA(s.getUserAgentString()));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(page, true);
        page.setWebViewClient(new Browser());
        page.setWebChromeClient(new Chrome());
        page.setDownloadListener((url, ua, disposition, mime, size) -> {
            if (Policy.workspace(page.getUrl())) Downloads.offer(this, url, disposition, mime);
        });

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        origin = new TextView(this);
        origin.setGravity(Gravity.CENTER);
        origin.setPadding(0, 12, 0, 12);
        origin.setVisibility(View.GONE);
        root.addView(origin, -1, -2);
        FrameLayout frame = new FrameLayout(this);
        frame.addView(page);
        launchIcon = new ImageView(this);
        launchIcon.setImageResource(R.drawable.orbit);
        launchIcon.setBackgroundColor((getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES
                ? 0xff111827 : 0xfff8fafc);
        launchIcon.setScaleType(ImageView.ScaleType.CENTER);
        launchIcon.setClickable(true);
        frame.addView(launchIcon);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        frame.addView(progress, -1, Math.round(4 * getResources().getDisplayMetrics().density));
        retry = new Button(this);
        retry.setText("页面加载失败 · 返回首页重试");
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(v -> page.loadUrl(Policy.HOME));
        frame.addView(retry, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        // All callback targets exist before navigation; overlap loading with window setup.
        page.loadUrl(Policy.HOME);
        root.addView(frame, -1, -1);
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                var p = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(p.left, p.top, p.right, p.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        if (Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::onBackPressed);
    }

    private final class Browser extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            String url = r.getUrl().toString();
            if (!r.isForMainFrame()) return !"https".equalsIgnoreCase(r.getUrl().getScheme());
            if (Policy.internal(url)) return false;
            String host = Policy.host(url);
            if (!host.isEmpty() && r.hasGesture() && !r.isRedirect()) {
                if (external != null && external.isShowing()) return true;
                external = new AlertDialog.Builder(MainActivity.this)
                    .setTitle("在浏览器中打开？").setMessage(host)
                    .setNegativeButton("取消", null).setPositiveButton("打开", (d, i) -> {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    .addCategory(Intent.CATEGORY_BROWSABLE));
                        } catch (ActivityNotFoundException e) { note("没有可用浏览器"); }
                    }).show();
            } else note("已阻止未许可的跳转" + (host.isEmpty() ? "" : " · " + host));
            return true;
        }

        @Override public void onPageStarted(WebView v, String url, Bitmap icon) {
            microphone.deny();
            complete(null);
            retry.setVisibility(View.GONE);
            // POST navigations may skip shouldOverrideUrlLoading. This is a display guard.
            if (!Policy.internal(url)) {
                v.stopLoading();
                v.loadUrl(Policy.HOME);
                return;
            }
            String host = Policy.host(url);
            boolean login = Policy.login(host);
            if (login) signedInRoute = true;
            origin.setText(host);
            origin.setVisibility(login ? View.VISIBLE : View.GONE);
        }

        @Override public void onPageCommitVisible(WebView v, String url) {
            launchIcon.setVisibility(View.GONE);
        }

        @Override public void onReceivedError(WebView v, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) {
                launchIcon.setVisibility(View.GONE);
                retry.setVisibility(View.VISIBLE);
            }
        }

        @Override public void onPageFinished(WebView v, String url) {
            launchIcon.setVisibility(View.GONE);
            if (signedInRoute && Policy.workspace(url) && url.equals(v.getUrl())) {
                signedInRoute = false;
                v.clearHistory();
            }
        }

        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
            dispose();
            if (!isFinishing()) recreate();
            return true;
        }
    }

    private final class Chrome extends WebChromeClient {
        @Override public void onPermissionRequest(PermissionRequest request) {
            microphone.request(request);
        }

        @Override public void onPermissionRequestCanceled(PermissionRequest request) {
            microphone.canceled(request);
        }

        @Override public void onProgressChanged(WebView v, int percent) {
            progress.setProgress(percent);
            progress.setVisibility(percent == 100 ? View.GONE : View.VISIBLE);
        }

        @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb,
                                                    FileChooserParams params) {
            complete(null);
            selection = cb;
            int mode = params.getMode();
            if (!Policy.workspace(v.getUrl()) ||
                    (mode != FileChooserParams.MODE_OPEN && mode != FileChooserParams.MODE_OPEN_MULTIPLE)) {
                complete(null);
                return true;
            }
            Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, mode == FileChooserParams.MODE_OPEN_MULTIPLE);
            java.util.ArrayList<String> types = new java.util.ArrayList<>();
            for (String group : params.getAcceptTypes()) {
                for (String type : group.split(",")) {
                    type = type.trim();
                    if (type.startsWith(".")) type = MimeTypeMap.getSingleton()
                            .getMimeTypeFromExtension(type.substring(1).toLowerCase(java.util.Locale.ROOT));
                    if (type != null && type.contains("/")) types.add(type);
                }
            }
            if (types.size() == 1) open.setType(types.get(0));
            else if (!types.isEmpty()) open.putExtra(Intent.EXTRA_MIME_TYPES, types.toArray(new String[0]));
            try { startActivityForResult(open, ++pickerId); }
            catch (ActivityNotFoundException e) { complete(null); note("未找到系统文件选择器"); }
            return true;
        }
    }

    private void complete(Uri[] files) {
        var cb = selection;
        selection = null;
        if (cb != null) cb.onReceiveValue(files);
    }

    @Override protected void onActivityResult(int id, int result, Intent data) {
        if (id != pickerId || selection == null) return;
        if (result != RESULT_OK || data == null || !Policy.workspace(page.getUrl())) {
            complete(null);
            return;
        }
        ClipData clip = data.getClipData();
        Uri[] files = new Uri[clip == null ? 1 : clip.getItemCount()];
        for (int i = 0; i < files.length; i++) {
            Uri u = clip == null ? data.getData() : clip.getItemAt(i).getUri();
            if (u == null || !"content".equals(u.getScheme()) ||
                    checkUriPermission(u, android.os.Process.myPid(), android.os.Process.myUid(),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) {
                complete(null);
                return;
            }
            files[i] = u;
        }
        complete(files);
    }

    @Override public void onBackPressed() {
        if (page == null) return;
        var history = page.copyBackForwardList();
        for (int i = history.getCurrentIndex()-1; i >= 0; i--) {
            if (Policy.workspace(history.getItemAtIndex(i).getUrl())) {
                page.goBackOrForward(i-history.getCurrentIndex());
                return;
            }
        }
        if (!Policy.workspace(page.getUrl()) && retry.getVisibility() != View.VISIBLE) {
            page.loadUrl(Policy.HOME);
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (lastBack != 0 && now-lastBack < 2000) moveTaskToBack(true);
        else { lastBack = now; note("再按一次返回，转到后台"); }
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (code == Microphone.REQUEST) microphone.result(names, results);
        else super.onRequestPermissionsResult(code, names, results);
    }

    @Override protected void onPause() {
        // The Android permission sheet can pause this Activity without hiding the page.
        microphone.pause();
        super.onPause();
    }
    @Override protected void onStop() {
        microphone.deny();
        if (page != null) page.onPause();
        super.onStop();
        new Thread(() -> CookieManager.getInstance().flush()).start();
    }
    @Override protected void onResume() {
        super.onResume();
        if (page != null) page.onResume();
        microphone.resume();
        lastBack = 0;
    }
    private void dispose() {
        microphone.deny();
        complete(null);
        if (page != null) {
            ((ViewGroup) page.getParent()).removeView(page);
            page.destroy();
            page = null;
        }
    }
    @Override protected void onDestroy() { dispose(); super.onDestroy(); }
    private void note(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
}
