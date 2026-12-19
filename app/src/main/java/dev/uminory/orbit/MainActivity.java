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
    private PageDownload localDownload;
    private Preview preview;
    private TextView origin;
    private ProgressBar progress;
    private Recovery recovery;
    private WorkspaceTools tools;
    private PageFind find;
    private Reading reading;
    private TwoFingerHold hold;
    private Button backHint;
    private boolean multiple;
    private final Runnable hideHint = () -> backHint.setVisibility(View.GONE);
    private ImageView launchIcon;
    private ValueCallback<Uri[]> selection;
    private int pickerId = 100;
    private int saveId = 30000;
    private boolean signedInRoute;
    private long lastBack;
    private AlertDialog external;
    private final Runnable slowLoad = () -> {
        if (page != null && launchIcon.isShown()) {
            backHint.setText("连接时间较长 · 点此返回首页重试");
            backHint.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("停止加载并返回首页？")
                    .setNegativeButton("继续等待", null)
                    .setPositiveButton("重试", (d, i) -> {
                        if (page != null && launchIcon.isShown()) page.loadUrl(Policy.HOME);
                    }).show());
            backHint.setVisibility(View.VISIBLE);
        }
    };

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
        find = new PageFind(page);
        reading = new Reading(page, this::offerUndo);
        tools = new WorkspaceTools(this, page, reading, this::openFind, () -> {
            if (beginLocalDownload()) localDownload.pasteText();
        });
        tools.workspace(false);
        hold = new TwoFingerHold(page, tools::show);
        preview = new Preview(page);
        // Only page touches can qualify a preview download. Native controls are separate.
        page.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && Policy.workspace(page.getUrl()))
                preview.touch();
            hold.observe(event);
            return false;
        });
        page.setWebViewClient(new Browser());
        page.setWebChromeClient(new Chrome());
        page.setDownloadListener((url, ua, disposition, mime, size) -> {
            if (!Policy.workspace(page.getUrl())) return;
            if (LocalFile.local(url)) saveLocal(url, disposition, mime);
            else Downloads.offer(this, url, disposition, mime, size);
        });

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        origin = new TextView(this);
        origin.setGravity(Gravity.CENTER);
        origin.setPadding(0, 12, 0, 12);
        origin.setVisibility(View.GONE);
        root.addView(origin, -1, -2);
        root.addView(find, -1, -2);
        FrameLayout frame = new FrameLayout(this);
        frame.addView(page);
        tools.attach(frame);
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
        recovery = new Recovery(page);
        frame.addView(recovery);
        backHint = new Button(this);
        backHint.setVisibility(View.GONE);
        var hintParams = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hintParams.bottomMargin = Math.round(16 * getResources().getDisplayMetrics().density);
        frame.addView(backHint, hintParams);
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
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::navigateBack);
    }

    private boolean beginLocalDownload() {
        if (localDownload != null && localDownload.active()) {
            note("请先完成当前下载");
            return false;
        }
        localDownload = new PageDownload(this, page, preview, ++saveId);
        return true;
    }

    private void saveLocal(String url, String disposition, String mime) {
        if (beginLocalDownload()) localDownload.offer(url, disposition, mime);
    }

    private void finishLaunch() {
        if (launchIcon.getVisibility() != View.VISIBLE) return;
        launchIcon.setVisibility(View.GONE);
        backHint.removeCallbacks(slowLoad);
        resetBack();
    }

    private final class Browser extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            String url = r.getUrl().toString();
            if (!r.isForMainFrame()) return !"https".equalsIgnoreCase(r.getUrl().getScheme());
            if (Policy.internal(url)) return false;
            if (r.hasGesture() && !r.isRedirect() && Policy.workspace(v.getUrl()) && LocalFile.local(url)) {
                saveLocal(url, null, null);
                return true;
            }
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
            if (localDownload != null) localDownload.abandon();
            preview.reset();
            find.close();
            reading.reset();
            microphone.deny();
            complete(null);
            recovery.clear();
            if (launchIcon.getVisibility() == View.VISIBLE) {
                backHint.removeCallbacks(slowLoad);
                backHint.postDelayed(slowLoad, 12000);
            }
            resetBack();
            hold.cancel();
            tools.close();
            tools.workspace(Policy.workspace(url));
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

        @Override public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
            boolean active = Policy.workspace(url);
            if (!active) find.close();
            tools.route(active);
        }

        @Override public void onPageCommitVisible(WebView v, String url) {
            finishLaunch();
        }

        @Override public void onReceivedError(WebView v, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) {
                finishLaunch();
                recovery.fail(request, error.getErrorCode());
            }
        }

        @Override public void onReceivedHttpError(WebView v, WebResourceRequest request,
                                                   WebResourceResponse response) {
            int status = response.getStatusCode();
            if (request.isForMainFrame() && Policy.workspace(request.getUrl().toString())
                    && (status == 408 || status == 429 || status >= 500)) {
                finishLaunch();
                recovery.fail(request, status);
            }
        }

        @Override public void onPageFinished(WebView v, String url) {
            finishLaunch();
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
            multiple = mode == FileChooserParams.MODE_OPEN_MULTIPLE;
            Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
            java.util.LinkedHashSet<String> types = new java.util.LinkedHashSet<>();
            boolean unknown = false;
            for (String group : params.getAcceptTypes()) {
                for (String type : group.split(",")) {
                    type = type.trim();
                    if (type.startsWith(".")) type = MimeTypeMap.getSingleton()
                            .getMimeTypeFromExtension(type.substring(1).toLowerCase(java.util.Locale.ROOT));
                    if (type == null) unknown = true;
                    else if (type.contains("/")) types.add(type);
                }
            }
            // Don't hide source files whose extensions Android cannot map to MIME types.
            if (unknown || types.contains("*/*")) types.clear();
            if (types.size() == 1) open.setType(types.iterator().next());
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
        if (localDownload != null && localDownload.destination(id, result, data)) return;
        if (id != pickerId || selection == null) return;
        if (result != RESULT_OK || data == null || !Policy.workspace(page.getUrl())) {
            complete(null);
            return;
        }
        ClipData clip = data.getClipData();
        int count = clip == null ? 1 : clip.getItemCount();
        if (count == 0 || (!multiple && count > 1)) {
            complete(null);
            note("请选择单个文件");
            return;
        }
        Uri[] files = new Uri[count];
        for (int i = 0; i < files.length; i++) {
            Uri u = clip == null ? data.getData() : clip.getItemAt(i).getUri();
            if (u == null || !"content".equals(u.getScheme()) ||
                    checkUriPermission(u, android.os.Process.myPid(), android.os.Process.myUid(),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                complete(null);
                note("无法读取所选文件，请重新选择");
                return;
            }
            files[i] = u;
        }
        complete(files);
    }

    private void offerUndo(Runnable undo) {
        if (isFinishing() || page == null || recovery.isShown() || !page.isShown()) return;
        resetBack();
        backHint.setText("已跳转    ·    回到原位");
        backHint.setOnClickListener(v -> {
            resetBack();
            undo.run();
        });
        backHint.setVisibility(View.VISIBLE);
        backHint.postDelayed(hideHint, 5500);
    }

    private void openFind() {
        if (page == null || recovery.isShown() || launchIcon.isShown()) return;
        resetBack();
        find.show();
    }

    private void resetBack() {
        lastBack = 0;
        backHint.removeCallbacks(hideHint);
        backHint.setVisibility(View.GONE);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (page != null && event.getAction() == KeyEvent.ACTION_DOWN
                && (event.isCtrlPressed() || find.visible())
                && Policy.workspace(page.getUrl()) && !recovery.isShown()) {
            int key = event.getKeyCode();
            if (event.isCtrlPressed() && key == KeyEvent.KEYCODE_COMMA) {
                tools.show();
                return true;
            }
            if (event.isCtrlPressed() && key == KeyEvent.KEYCODE_F) {
                openFind();
                return true;
            }
            if (find.visible()) {
                if (key == KeyEvent.KEYCODE_ESCAPE) { find.close(); return true; }
                if (key == KeyEvent.KEYCODE_F3 || (event.isCtrlPressed() && key == KeyEvent.KEYCODE_G)) {
                    find.step(!event.isShiftPressed());
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    // Android 13+ uses the platform dispatcher registered in onCreate above.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() { navigateBack(); }

    private void navigateBack() {
        if (page == null) return;
        if (Build.VERSION.SDK_INT >= 30 && page.getRootWindowInsets() != null
                && page.getRootWindowInsets().isVisible(WindowInsets.Type.ime())) {
            page.getWindowInsetsController().hide(WindowInsets.Type.ime());
            return;
        }
        if (find.visible()) { find.close(); return; }
        var history = page.copyBackForwardList();
        for (int i = history.getCurrentIndex()-1; i >= 0; i--) {
            String previous = history.getItemAtIndex(i).getUrl();
            if (Policy.workspace(previous)) {
                page.goBackOrForward(i-history.getCurrentIndex());
                return;
            }
        }
        if (!Policy.workspace(page.getUrl()) && recovery.getVisibility() != View.VISIBLE) {
            page.loadUrl(Policy.HOME);
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (lastBack != 0 && now-lastBack < 2000) moveTaskToBack(true);
        else {
            lastBack = now;
            if (Policy.workspace(page.getUrl()) && !recovery.isShown()) {
                backHint.setText("再按返回转到后台    ·    点此打开工具");
                backHint.setOnClickListener(v -> {
                    resetBack();
                    tools.show();
                });
                backHint.setVisibility(View.VISIBLE);
                backHint.removeCallbacks(hideHint);
                backHint.postDelayed(hideHint, 2000);
            } else note("再按一次返回，转到后台");
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (code == Microphone.REQUEST) microphone.result(names, results);
        else super.onRequestPermissionsResult(code, names, results);
    }

    @Override protected void onPause() {
        // The Android permission sheet can pause this Activity without hiding the page.
        backHint.removeCallbacks(slowLoad);
        resetBack();
        hold.cancel();
        microphone.pause();
        super.onPause();
    }
    @Override protected void onStop() {
        microphone.deny();
        find.close();
        tools.close();
        if (page != null) {
            page.setKeepScreenOn(false);
            page.onPause();
        }
        super.onStop();
        new Thread(() -> CookieManager.getInstance().flush()).start();
    }
    @Override protected void onResume() {
        super.onResume();
        if (page != null) page.onResume();
        if (launchIcon.getVisibility() == View.VISIBLE) {
            backHint.removeCallbacks(slowLoad);
            backHint.postDelayed(slowLoad, 12000);
        }
        microphone.resume();
        lastBack = 0;
    }
    private void dispose() {
        if (localDownload != null) localDownload.abandon();
        preview.reset();
        find.close();
        reading.reset();
        backHint.removeCallbacks(slowLoad);
        resetBack();
        hold.cancel();
        tools.close();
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
