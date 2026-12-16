package dev.uminory.orbit;

import android.os.SystemClock;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import androidx.webkit.*;
import java.util.Collections;
import java.util.IdentityHashMap;

// Only the isolated world sees OrbitFilePort. No page-world or addJavascriptInterface fallback.
final class Preview {
    static final String SCRIPT = """
        (() => {
          const chain = location.ancestorOrigins;
          if (self === top || self.origin !== 'null' || !chain.length ||
              chain[chain.length-1] !== 'https://antigravity.google.com') return;
          const port = self.OrbitFilePort;
          let job, pinned;
          addEventListener('pageshow', () => port.postMessage('ready'));
          addEventListener('pagehide', () => {
            job=pinned=null;
            port.postMessage('gone');
          });
          function openBlob(url) {
            return fetch(url, {credentials:'omit',redirect:'error'})
              .then(r => r.ok ? r.blob() : null).catch(() => null);
          }
          function arm(e) {
            if (!e.isTrusted) return;
            port.postMessage('touch');
          }
          addEventListener('pointerdown', arm, true);
          addEventListener('click', arm, true);
          // A connected anchor may be revoked before Android calls DownloadListener.
          addEventListener('click', e => {
            const a=e.composedPath().find(n => n instanceof HTMLAnchorElement && n.hasAttribute('download'));
            if (!a || !/^blob:null[/][0-9a-fA-F-]{36}$/.test(a.href)) return;
            if (pinned && !e.isTrusted) return;
            const item=pinned={url:a.href,name:a.download.slice(0,512),file:openBlob(a.href)};
            port.postMessage(a.href);
            setTimeout(() => { if (pinned === item) pinned=null; },5000);
          }, true);
          port.onmessage = async ({data}) => {
            if (data === 'drop') { job = null; return; }
            if (data.startsWith('blob:null/')) {
              const match=pinned?.url === data ? pinned : null;
              job={offset:0,name:match?.name || '',file:match ? match.file : openBlob(data)};
              pinned=null;
              return;
            }
            if (job && data.startsWith('meta:')) {
              const current=job, file=await current.file;
              if (current !== job) return;
              const type=(file?.type || '').split(';')[0].slice(0,128);
              let suggested='';
              // Only suggest a text extension for a small, complete UTF-8 file.
              if (file?.size && file.size<=65536 &&
                  (!current.name.includes('.') || /^download[.]bin$/i.test(current.name)) &&
                  (!type || type==='application/octet-stream' || type==='text/plain')) {
                try {
                  const text=new TextDecoder('utf-8',{fatal:true}).decode(await file.arrayBuffer());
                  if (!/[\\x00-\\x08\\x0b\\x0e-\\x1f\\x7f]/.test(text) && !text.startsWith('%PDF-'))
                    suggested=/^#{1,6} +\\S/m.test(text) ? 'md' : 'txt';
                } catch (_) {}
              }
              if (current === job) port.postMessage(data.slice(5)+':'+
                JSON.stringify({name:current.name,type,suggested}));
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
          port.postMessage('ready');
        })()
        """;

    private boolean supported;
    private JavaScriptReplyProxy recent, owner;
    private final IdentityHashMap<JavaScriptReplyProxy, String> frames = new IdentityHashMap<>();
    private long gestureUntil, frameUntil;
    private boolean overflow;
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
                        if ("gone".equals(data)) {
                            frames.remove(sender);
                            if (recent == sender) recent = null;
                        } else if ("ready".equals(data)) {
                            register(sender, null);
                        } else if ("touch".equals(data)) {
                            recent = sender;
                            frameUntil = SystemClock.elapsedRealtime() + 5000;
                        } else if (data != null && data.startsWith("blob:null/") && data.length() == 46) {
                            register(sender, data);
                            v.postDelayed(() -> frames.replace(sender, data, null), 5000);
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

    private void register(JavaScriptReplyProxy sender, String link) {
        if (frames.size() >= 32 && !frames.containsKey(sender)) overflow = true;
        else if (link != null || !frames.containsKey(sender)) frames.put(sender, link);
    }

    void touch() {
        recent = null;
        frames.replaceAll((key, value) -> null);
        gestureUntil = SystemClock.elapsedRealtime() + 5000;
    }

    String prepare(String url) {
        if (!supported) return "当前 WebView 不支持隔离下载，请更新系统 WebView";
        if (!url.matches("blob:null/[0-9a-fA-F-]{36}")) return "不支持的临时文件标识";
        long now = SystemClock.elapsedRealtime();
        boolean direct = recent != null && now < frameUntil;
        if (!direct && now >= gestureUntil) return "未检测到近期操作，请重新点击下载";
        // The toolbar can be outside the frame that dispatches the anchor click.
        // Prefer an exact match. Never send a blob capability to multiple frames.
        for (var entry : frames.entrySet()) {
            if (url.equals(entry.getValue())) {
                if (owner != null) { owner = null; return "多个预览框报告同一链接"; }
                owner = entry.getKey();
            }
        }
        if (owner == null && direct) owner = recent;
        if (owner == null) {
            if (overflow || frames.size() > 1) return "多个隔离框架，未匹配到下载链接";
            if (frames.isEmpty()) return "未发现已连接的隔离框架";
            owner = frames.keySet().iterator().next();
        }
        frames.replaceAll((key, value) -> null);
        recent = null;
        gestureUntil = frameUntil = 0;
        try { owner.postMessage(url); }
        catch (RuntimeException e) { owner = null; return "预览页面已关闭"; }
        return null;
    }

    void metadata(ValueCallback<String> result) { request("meta:", result); }
    void read(ValueCallback<String> result) { request("read:", result); }

    private void request(String command, ValueCallback<String> result) {
        waiting = result;
        try { owner.postMessage(command + (++sequence)); }
        catch (RuntimeException e) { waiting = null; result.onReceiveValue(null); }
    }

    void release() {
        waiting = null;
        if (owner != null) {
            try { owner.postMessage("drop"); } catch (RuntimeException ignored) {}
            owner = null;
        }
    }

    void reset() {
        release();
        frames.clear();
        overflow = false;
        recent = null;
        gestureUntil = frameUntil = 0;
    }
}
