package dev.uminory.orbit;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.webkit.WebView;

// Native controls stay outside the document. Only reading preferences persist.
final class WorkspaceTools {
    private final Activity activity;
    private final WebView page;
    private final SharedPreferences prefs;
    private Dialog panel;
    private Button zoomLabel;
    private boolean workspace;
    private ToolHandle handle;

    private final Reading reading;
    private final Runnable find, pasteText;

    WorkspaceTools(Activity activity, WebView page, Reading reading, Runnable find, Runnable pasteText) {
        this.reading = reading;
        this.find = find;
        this.pasteText = pasteText;
        this.activity = activity;
        this.page = page;
        prefs = activity.getSharedPreferences("reading", Context.MODE_PRIVATE);
        reading.wrap(prefs.getBoolean("wrap", false));
    }

    void attach(FrameLayout frame) {
        handle = new ToolHandle(frame, prefs, this::show);
    }

    void route(boolean active) {
        if (active != workspace) workspace(active);
    }

    void workspace(boolean active) {
        if (handle != null) handle.show(active && prefs.getBoolean("handle", false));
        workspace = active;
        reading.chinese(active && prefs.getBoolean("chinese", true));
        page.getSettings().setTextZoom(active ? prefs.getInt("zoom", 100) : 100);
        setPrivate(prefs.getBoolean("private", false));
        if (!active) {
            page.setKeepScreenOn(false);
            close();
        }
    }

    private void setPrivate(boolean enabled) {
        int flag = WindowManager.LayoutParams.FLAG_SECURE;
        activity.getWindow().setFlags(enabled ? flag : 0, flag);
    }

    private int dp(int n) {
        return Math.round(n * activity.getResources().getDisplayMetrics().density);
    }

    private Button button(String label, Runnable action) {
        Button b = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        b.setText(label);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(48));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void row(LinearLayout box, View... children) {
        LinearLayout row = new LinearLayout(activity);
        for (View child : children) row.addView(child, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(row, -1, -2);
    }

    private void changeZoom(int value) {
        int zoom = Math.max(70, Math.min(160, value));
        page.getSettings().setTextZoom(zoom);
        prefs.edit().putInt("zoom", zoom).apply();
        zoomLabel.setText(zoom + "%");
        zoomLabel.setContentDescription("当前字号 " + zoom + "%，点按恢复默认");
    }

    private void jump(boolean bottom) {
        close();
        if (!Policy.workspace(page.getUrl()) || reading.jump(bottom)) return;
        if (bottom) page.pageDown(true);
        else page.pageUp(true);
    }

    private void confirm(boolean home) {
        close();
        new AlertDialog.Builder(activity)
                .setTitle(home ? "返回工作区首页？" : "重新加载当前页？")
                .setMessage("未发送的内容和正在生成的回复可能丢失。")
                .setNegativeButton("取消", null)
                .setPositiveButton("继续", (d, i) -> {
                    if (!workspace || !page.isAttachedToWindow()) return;
                    if (home) page.loadUrl(Policy.HOME);
                    else page.reload();
                }).show();
    }

    void show() {
        if (!workspace || activity.isFinishing() || !activity.hasWindowFocus()
                || !Policy.workspace(page.getUrl()) || (panel != null && panel.isShowing())) return;
        Dialog sheet = new Dialog(activity);
        panel = sheet;
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(10), dp(18), dp(16));
        GradientDrawable bg = new GradientDrawable();
        int r = dp(24);
        bg.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});
        boolean dark = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        bg.setColor(dark ? 0xff18202c : 0xfff6f8fc);
        box.setBackground(bg);
        TextView title = new TextView(activity);
        title.setText("Orbit 工具");
        title.setTextSize(19);
        title.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout header = new LinearLayout(activity);
        header.addView(title, new LinearLayout.LayoutParams(0,-1,1));
        header.addView(button("完成", sheet::dismiss));
        box.addView(header);

        row(box, button("页内查找", () -> { close(); page.post(find); }),
                button("到顶部", () -> jump(false)), button("到底部", () -> jump(true)));

        Button reset = button(page.getSettings().getTextZoom() + "%", () -> changeZoom(100));
        reset.setContentDescription("恢复默认字号");
        zoomLabel = reset;
        row(box, button("缩小", () -> changeZoom(page.getSettings().getTextZoom()-10)), reset,
                button("放大", () -> changeZoom(page.getSettings().getTextZoom()+10)));
        if (reading.available()) {
            Switch chinese = new Switch(activity);
            chinese.setText("常用控件简体中文");
            chinese.setMinHeight(dp(52));
            chinese.setChecked(prefs.getBoolean("chinese", true));
            chinese.setOnCheckedChangeListener((b,on) -> {
                reading.chinese(on);
                prefs.edit().putBoolean("chinese", on).apply();
            });
            box.addView(chinese);
            Switch wrap = new Switch(activity);
            wrap.setText("代码块自动换行");
            wrap.setMinHeight(dp(52));
            wrap.setChecked(prefs.getBoolean("wrap", false));
            wrap.setOnCheckedChangeListener((b,on) -> {
                reading.wrap(on);
                prefs.edit().putBoolean("wrap", on).apply();
            });
            box.addView(wrap);
        }
        Switch shortcut = new Switch(activity);
        shortcut.setText("单手工具按钮 · 可拖动");
        shortcut.setMinHeight(dp(52));
        shortcut.setChecked(prefs.getBoolean("handle", false));
        shortcut.setOnCheckedChangeListener((b,on) -> {
            prefs.edit().putBoolean("handle", on).apply();
            handle.show(workspace && on);
        });
        box.addView(shortcut);
        Switch awake = new Switch(activity);
        awake.setText("保持亮屏 · 本次阅读");
        awake.setMinHeight(dp(52));
        awake.setChecked(page.getKeepScreenOn());
        awake.setOnCheckedChangeListener((b,on) -> page.setKeepScreenOn(on));
        box.addView(awake);
        Switch privacy = new Switch(activity);
        privacy.setText("防止截屏与录屏");
        privacy.setMinHeight(dp(52));
        privacy.setChecked(prefs.getBoolean("private", false));
        privacy.setOnCheckedChangeListener((b,on) -> {
            setPrivate(on);
            prefs.edit().putBoolean("private", on).apply();
        });
        box.addView(privacy);
        row(box, button("刷新", () -> confirm(false)), button("首页", () -> confirm(true)),
                button("下载", () -> { close(); Downloads.open(activity); }));
        box.addView(button("粘贴保存文本", () -> { close(); pasteText.run(); }));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(box);
        sheet.setContentView(scroll);
        sheet.setCanceledOnTouchOutside(true);
        Window w = sheet.getWindow();
        w.setBackgroundDrawableResource(android.R.color.transparent);
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(-1,-2);
        sheet.show();
    }

    void close() {
        if (panel != null) panel.dismiss();
        panel = null;
    }
}
