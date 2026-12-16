package dev.uminory.orbit;

import android.os.SystemClock;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import androidx.webkit.*;
import java.util.Collections;

// Only the isolated world sees OrbitFilePort. No page-world or addJavascriptInterface fallback.
final class Preview {
    static final String SCRIPT = """
        (() => {
          const chain = location.ancestorOrigins;
          if (self === top || self.origin !== 'null' || !chain.length ||
              chain[chain.length-1] !== 'https://antigravity.google.com') return;
          const port = self.OrbitFilePort;
          let job, pinned, last = -Infinity;
          function openBlob(url) {
            return fetch(url, {credentials:'omit',redirect:'error'})
              .then(r => r.ok ? r.blob() : null).catch(() => null);
          }
          function arm(e) {
            if (!e.isTrusted) return;
            last = performance.now();
            port.postMessage('touch');
          }
          addEventListener('pointerdown', arm, true);
          addEventListener('click', arm, true);
          // A connected anchor may be revoked before Android calls DownloadListener.
          addEventListener('click', e => {
            if (performance.now()-last > 5000) return;
            const a=e.composedPath().find(n => n instanceof HTMLAnchorElement && n.hasAttribute('download'));
            if (!a || !/^blob:null[/][0-9a-fA-F-]{36}$/.test(a.href)) return;
            const item=pinned={url:a.href,file:openBlob(a.href)};
            setTimeout(() => { if (pinned === item) pinned=null; },5000);
          }, true);
          port.onmessage = async ({data}) => {
            if (data === 'drop') { job = null; return; }
            if (data.startsWith('blob:null/')) {
              if (performance.now()-last > 5000) return;
              last = -Infinity;
              job={offset:0,file:pinned?.url === data ? pinned.file : openBlob(data)};
              pinned=null;
              return;
            }
            if (!job || !data.startsWith('read:')) return;
            const current=job, prefix=data.slice(5)+':';
            let reply='error';
            try {
              const file=await current.file;
              if (file && !current.started) {
                current.started=true;
                reply='size:'+file.size;
              } else if (file && current.offset<file.size) {
                const part=file.slice(current.offset,current.offset+196608);
                const bytes=new Uint8Array(await part.arrayBuffer());
                let binary='';
                for(let i=0;i<bytes.length;i+=8192)
                  binary+=String.fromCharCode(...bytes.subarray(i,i+8192));
                reply=btoa(binary);
                current.offset+=bytes.length;
              }
            } catch (_) {}
            if (current === job) port.postMessage(prefix+reply);
          };
        })()
        """;

    private boolean supported;
    private JavaScriptReplyProxy recent, owner;
    private long touched;
    private int sequence;
    private ValueCallback<String> waiting;

    Preview(WebView page) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD)
                || !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return;
        try {
            var world = WebViewCompat.getExecutionWorld(page, "orbit.preview");
            // Opaque origins have no host to match. '*' is confined to this private world.
            var rules = Collections.singleton("*");
            WebViewCompat.addWebMessageListener(page, "OrbitFilePort", rules, world,
                    (v, msg, origin, main, sender) -> {
                        if (main || !Policy.workspace(v.getUrl())) return;
                        String data = msg.getData();
                        if ("touch".equals(data)) {
                            recent = sender;
                            touched = SystemClock.elapsedRealtime();
                        } else if (waiting != null && owner == sender && data != null
                                && data.startsWith(sequence + ":") && data.length() < 262180) {
                            var cb = waiting;
                            waiting = null;
                            cb.onReceiveValue(data.substring(data.indexOf(':')+1));
                        }
                    });
            WebViewCompat.addJavaScriptOnEvent(page, SCRIPT,
                    WebViewCompat.INJECTION_EVENT_DOCUMENT_START, rules, world);
            supported = true;
        } catch (UnsupportedOperationException | IllegalArgumentException ignored) {}
    }

    String prepare(String url) {
        if (!supported) return "当前 WebView 不支持隔离下载，请更新系统 WebView";
        if (!url.matches("blob:null/[0-9a-fA-F-]{36}")) return "不支持的临时文件标识";
        if (recent == null || SystemClock.elapsedRealtime()-touched > 5000)
            return "未检测到预览框内的点击，请在预览中重新点下载";
        owner = recent;
        recent = null;
        try { owner.postMessage(url); }
        catch (RuntimeException e) { owner = null; return "预览页面已关闭"; }
        return null;
    }

    void read(ValueCallback<String> result) {
        waiting = result;
        try { owner.postMessage("read:" + (++sequence)); }
        catch (RuntimeException e) { waiting = null; result.onReceiveValue(null); }
    }

    void release() {
        waiting = null;
        if (owner != null) {
            try { owner.postMessage("drop"); } catch (RuntimeException ignored) {}
            owner = null;
        }
    }

    void reset() { release(); recent = null; }
}
