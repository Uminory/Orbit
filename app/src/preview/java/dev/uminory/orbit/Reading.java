package dev.uminory.orbit;

import android.webkit.WebView;
import android.widget.Toast;
import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

// Separate from the download world. Only fixed commands and status words cross this port.
final class Reading {
    static final String SCRIPT = """
        (() => {
          const site='https://antigravity.google.com', chain=location.ancestorOrigins;
          const allowed=()=> (self===top ? origin===site :
            chain.length && chain[chain.length-1]===site &&
            (origin===site || origin==='https://antigravity.static.usercontent.goog')) &&
            !['/oauth','/signin','/continue'].some(p=>location.pathname.startsWith(p));
          if (!allowed()) return;
          const language = /*LABELS*/;
          const port=self.OrbitReading;
          const editor='[contenteditable], [role="textbox"], .monaco-editor, .cm-editor, .CodeMirror, [role="grid"]';
          let sheet, previous, timer;
          function wrap(on) {
            if (on && !sheet) {
              sheet=new CSSStyleSheet();
              sheet.replaceSync(`
                pre:not(:is(${editor}), :is(${editor}) *, :has(:is(${editor}))),
                pre:not(:is(${editor}), :is(${editor}) *, :has(:is(${editor}))) code {
                  white-space: pre-wrap !important;
                  overflow-wrap: anywhere !important;
                  min-width: 0 !important;
                  max-width: 100% !important;
                  box-sizing: border-box !important;
                }`);
            }
            if (!sheet) return;
            const others=document.adoptedStyleSheets.filter(s=>s!==sheet);
            document.adoptedStyleSheets=on ? [...others,sheet] : others;
          }
          // Inspect only the visible central column, never enumerate messages or read their text.
          function scroller() {
            for (const y of [0.48,0.30,0.66]) {
              let el=document.elementFromPoint(innerWidth/2,innerHeight*y);
              while (el && el!==document.scrollingElement) {
                if (el.clientHeight>=innerHeight*.28 && el.scrollHeight>el.clientHeight+1 &&
                    /^(auto|scroll|overlay)$/.test(getComputedStyle(el).overflowY) &&
                    !el.closest(editor+',textarea,pre,nav,aside')) return el;
                el=el.parentElement;
              }
            }
            const root=document.scrollingElement;
            return root && root.scrollHeight>root.clientHeight+1 ? root : null;
          }
          function clear() { clearTimeout(timer); previous=null; }
          port.onmessage=({data})=>{
            if (data==='original') { language(false); return; }
            if (!allowed()) return;
            if (data==='zh') { language(true); return; }
            if (data==='wrap' || data==='plain') {
              try { wrap(data==='wrap'); } catch (_) { port.postMessage('unsupported'); }
              return;
            }
            if (data==='undo') {
              if (previous?.el.isConnected && previous.entry===self.navigation?.currentEntry)
                previous.el.scrollTo({top:previous.top,behavior:'instant'});
              clear();
              return;
            }
            if (data!=='start' && data!=='end') return;
            clear();
            const el=scroller();
            if (!el) { port.postMessage('none'); return; }
            const top=el.scrollTop, reverse=getComputedStyle(el).flexDirection==='column-reverse';
            const target=data==='end' ? (reverse ? 0 : el.scrollHeight) : (reverse ? -el.scrollHeight : 0);
            el.scrollTo({top:target,behavior:'instant'});
            if (Math.abs(el.scrollTop-top)<1) { port.postMessage('edge'); return; }
            previous={el,top,entry:self.navigation?.currentEntry};
            timer=setTimeout(clear,6500);
            port.postMessage('moved');
          };
          addEventListener('pointerdown',e=>{
            if (e.isTrusted && allowed()) port.postMessage('active');
          },{capture:true,passive:true});
          addEventListener('pagehide',()=>{language(false);clear();port.postMessage('gone')});
          addEventListener('pageshow',()=>{if (allowed()) port.postMessage('ready')});
          self.navigation?.addEventListener('currententrychange',()=>{
            if (allowed()) port.postMessage('ready');
            else language(false);
          });
          port.postMessage('ready');
        })()
        """;

    private final WebView page;
    private final Set<JavaScriptReplyProxy> frames = new HashSet<>();
    private JavaScriptReplyProxy active, mainFrame, pending;
    private boolean wrapped, supported, chinese;

    private String asset(String name) throws IOException {
        var source = new StringBuilder();
        try (var reader = new BufferedReader(new InputStreamReader(
                page.getContext().getAssets().open("i18n/" + name), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) source.append(line).append('\n');
        }
        return source.toString();
    }

    Reading(WebView page, Consumer<Runnable> undo) {
        this.page = page;
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD)
                || !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return;
        try {
            String labels = "(" + asset("controls.js") + ")(new Map(Object.entries("
                    + asset("zh-CN.json") + ")), allowed)";
            var world = WebViewCompat.getExecutionWorld(page, "orbit.reading");
            Set<String> rules = new HashSet<>();
            rules.add("https://antigravity.google.com");
            rules.add("https://antigravity.static.usercontent.goog");
            WebViewCompat.addWebMessageListener(page, "OrbitReading", rules, world,
                    (v, msg, origin, main, sender) -> {
                        if (!Policy.workspace(v.getUrl())) return;
                        String status = msg.getData();
                        if ("gone".equals(status)) {
                            frames.remove(sender);
                            if (active == sender) active = null;
                            if (mainFrame == sender) mainFrame = null;
                            if (pending == sender) pending = null;
                        } else if ("ready".equals(status) || "active".equals(status)) {
                            if (!frames.contains(sender) && frames.size() >= 12) return;
                            if (main) mainFrame = sender;
                            if (frames.add(sender) || "ready".equals(status)) {
                                if (wrapped) send(sender, "wrap");
                                if (chinese) send(sender, "zh");
                            }
                            if ("active".equals(status)) active = sender;
                        } else if ("unsupported".equals(status)) {
                            note("此页面不支持代码换行");
                        } else if (pending == sender) {
                            pending = null;
                            if ("moved".equals(status)) undo.accept(() -> {
                                if (frames.contains(sender)) send(sender, "undo");
                            });
                            else if ("edge".equals(status)) note("已到达边界");
                            else if ("none".equals(status)) note("未找到可滚动区域，请先轻点对话区域");
                        }
                    });
            WebViewCompat.addJavaScriptOnEvent(page, SCRIPT.replace("/*LABELS*/", labels),
                    WebViewCompat.INJECTION_EVENT_DOCUMENT_START, rules, world);
            supported = true;
        } catch (IOException | UnsupportedOperationException | IllegalArgumentException ignored) {}
    }

    private void note(String text) { Toast.makeText(page.getContext(), text, Toast.LENGTH_SHORT).show(); }

    private boolean send(JavaScriptReplyProxy frame, String command) {
        if ((!command.equals("original") && !Policy.workspace(page.getUrl())) || !WebViewFeature.isFeatureSupported(
                WebViewFeature.WEB_MESSAGE_LISTENER)) return false;
        try { frame.postMessage(command); return true; }
        catch (RuntimeException ignored) { return false; }
    }

    boolean available() { return supported; }

    void chinese(boolean enabled) {
        chinese = enabled;
        for (var frame : frames) send(frame, enabled ? "zh" : "original");
    }

    void wrap(boolean enabled) {
        wrapped = enabled;
        for (var frame : frames) send(frame, enabled ? "wrap" : "plain");
    }

    boolean jump(boolean bottom) {
        pending = active != null ? active : mainFrame;
        return pending != null && send(pending, bottom ? "end" : "start");
    }

    void reset() {
        frames.clear();
        active = mainFrame = pending = null;
    }
}
