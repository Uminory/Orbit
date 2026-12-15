package dev.uminory.orbit;

import android.app.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import android.window.OnBackInvokedDispatcher;
import java.net.URI;
import java.util.List;
import org.mozilla.geckoview.*;

public final class MainActivity extends Activity implements GeckoSession.NavigationDelegate,
        GeckoSession.ContentDelegate, GeckoSession.ProgressDelegate {
    static final String SITE = "antigravity.google.com", LOGIN = "accounts.google.com";
    static final String HOME = "https://" + SITE + "/";
    static GeckoRuntime runtime;
    final GeckoSession tab = new GeckoSession();
    GeckoView view;
    Transfers files;
    TextView origin;
    ProgressBar progress;
    boolean back, full, portal, returningFromLogin;
    long lastBack;

    static String host(String url) {
        try {
            URI u = URI.create(url);
            if ("https".equalsIgnoreCase(u.getScheme()) && u.getRawUserInfo()==null
                    && (u.getPort()==-1 || u.getPort()==443) && u.getHost()!=null)
                return u.getHost().toLowerCase(java.util.Locale.ROOT);
        } catch (Exception ignored) {}
        return "";
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (runtime==null) runtime = GeckoRuntime.create(getApplicationContext(),
            new GeckoRuntimeSettings.Builder().remoteDebuggingEnabled(false).consoleOutput(false)
                .allowInsecureConnections(GeckoRuntimeSettings.HTTPS_ONLY).build());
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        origin = new TextView(this);
        origin.setGravity(Gravity.CENTER);
        origin.setPadding(0,12,0,12);
        origin.setVisibility(View.GONE);
        box.addView(origin,-1,-2);
        FrameLayout frame = new FrameLayout(this);
        view = new GeckoView(this);
        frame.addView(view);
        progress = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        frame.addView(progress,-1,(int)(4*getResources().getDisplayMetrics().density));
        box.addView(frame,-1,-1);
        setContentView(box);
        if (Build.VERSION.SDK_INT>=30) {
            getWindow().setDecorFitsSystemWindows(false);
            box.setOnApplyWindowInsetsListener((v,i)->{
                android.graphics.Insets p=i.getInsets(WindowInsets.Type.systemBars()
                        |WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(p.left,p.top,p.right,p.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        if (Build.VERSION.SDK_INT>=33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::onBackPressed);
        files = new Transfers(this);
        tab.setPromptDelegate(files);
        tab.setNavigationDelegate(this);
        tab.setContentDelegate(this);
        tab.setProgressDelegate(this);
        tab.open(runtime);
        view.setSession(tab);
        tab.loadUri(HOME);
    }

    @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s, LoadRequest r) {
        String h=host(r.uri);
        if (SITE.equals(h)||LOGIN.equals(h)) {
            if(r.target!=TARGET_WINDOW_NEW) return GeckoResult.fromValue(AllowOrDeny.ALLOW);
            if(r.hasUserGesture) view.post(()->tab.loadUri(r.uri));
        } else if(!h.isEmpty() && r.hasUserGesture) {
            new AlertDialog.Builder(this).setTitle("在外部浏览器打开？").setMessage(h)
                .setNegativeButton("取消",null).setPositiveButton("打开",(d,i)->{
                    try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(r.uri))
                            .addCategory(Intent.CATEGORY_BROWSABLE)); }
                    catch(ActivityNotFoundException e){ note("没有可用浏览器"); }
                }).show();
        } else note("已阻止非许可导航");
        return GeckoResult.fromValue(AllowOrDeny.DENY);
    }

    @Override public void onLocationChange(GeckoSession s,String url,
            List<GeckoSession.PermissionDelegate.ContentPermission> permissions,Boolean gesture) {
        portal=SITE.equals(host(url));
        if(LOGIN.equals(host(url))) returningFromLogin=true;
        if(portal && returningFromLogin){
            returningFromLogin=false;
            tab.purgeHistory();
            back=false;
        }
        origin.setText(host(url));
        origin.setVisibility(portal?View.GONE:View.VISIBLE);
        if(!portal) files.cancelUpload();
    }
    @Override public void onCanGoBack(GeckoSession s,boolean b){ back=b; }
    @Override public void onFullScreen(GeckoSession s,boolean b){ full=b; }
    @Override public void onPageStart(GeckoSession s,String url){
        progress.setVisibility(View.VISIBLE);
        files.cancelUpload();
    }
    @Override public void onProgressChange(GeckoSession s,int p){ progress.setProgress(p); }
    @Override public void onPageStop(GeckoSession s,boolean ok){
        progress.setVisibility(View.GONE);
    }
    @Override public void onCrash(GeckoSession s){ recover(); }
    @Override public void onKill(GeckoSession s){ recover(); }
    void recover(){
        if(!isFinishing()&&!isDestroyed()) new AlertDialog.Builder(this)
            .setMessage("页面进程已停止，重新打开首页？").setPositiveButton("打开",(d,i)->recreate())
            .setNegativeButton("关闭",(d,i)->finish()).show();
    }
    @Override public void onBackPressed(){
        if(full){ tab.exitFullScreen(); return; }
        if(portal && back){ tab.goBack(true); return; }
        if(SystemClock.elapsedRealtime()-lastBack<2000 && lastBack!=0) moveTaskToBack(true);
        else { lastBack=SystemClock.elapsedRealtime(); note("再按一次返回，转到后台"); }
    }
    @Override public void onExternalResponse(GeckoSession s,WebResponse r){ files.download(r); }
    @Override protected void onActivityResult(int code,int result,Intent data){
        files.result(code,result==RESULT_OK?data:null);
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] result){
        files.permission(code);
    }
    @Override protected void onStop(){ files.stopRecording(); super.onStop(); }
    @Override protected void onDestroy(){
        files.close();
        view.releaseSession();
        if(tab.isOpen()) tab.close();
        super.onDestroy();
    }
    void note(String text){ Toast.makeText(this,text,Toast.LENGTH_SHORT).show(); }
}
