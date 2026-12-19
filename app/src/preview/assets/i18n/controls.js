// Runs in Orbit's private reading world. No strings from the page leave this closure.
function localize(words, allowed) {
    const controls = [
        'button','summary','[role="button"]','[role="menuitem"]','[role="menuitemcheckbox"]',
        '[role="menuitemradio"]','[role="tab"]','[role="tooltip"]','[role="status"]',
        '[role="switch"]','[role="dialog"] :is(h1,h2,h3)','nav a','[role="toolbar"] a'
    ].join(',');
    const fields = 'input:not([type="password"]),textarea,[role="textbox"],[contenteditable="true"],[contenteditable=""]';
    const targets = controls + ',' + fields;
    const protectedArea = [
        'pre','code','kbd','samp','script','style','svg','math','canvas','[translate="no"]',
        '.notranslate','.monaco-editor','.cm-editor','.CodeMirror','.xterm','[role="log"]',
        '[data-message-id]','[data-message-author-role]','[data-message-content]',
        '.markdown','.markdown-body','.prose','.message-content','.terminal','[data-filename]','[data-file-path]',
        '[data-conversation-id]','[role="treeitem"]','[role="grid"]','[role="document"]',
        '[data-artifact-id]','[data-terminal]','[data-diff]','input[type="password"]'
    ].join(',');
    const skipText = [
        fields,'[contenteditable="plaintext-only"]','[aria-hidden="true"]',
        '.material-symbols-outlined','.material-icons','.codicon'
    ].join(',');
    const attrs = ['placeholder','aria-placeholder','data-placeholder','title','aria-label'];
    const original = new Map(), dirty = new Set();
    let running = false, scheduled = 0, removed = false;

    function read(node, attr) {
        return attr ? node.getAttribute(attr) : node.data;
    }
    function write(node, attr, value) {
        if (attr) node.setAttribute(attr, value);
        else node.data = value;
    }
    function translate(node, attr) {
        const raw = read(node, attr);
        let record = original.get(node);
        const old = record?.get(attr);
        if (old && old.zh === raw) return;
        if (old) {
            record.delete(attr);
            if (!record.size) original.delete(node);
        }
        if (!raw || raw.length > 110) return;
        const core = raw.trim();
        const key = core.toLowerCase().replace(/\s+/g,' ').replace(/…/g,'...');
        const value = words.get(key) || (key.endsWith('...') && words.get(key.slice(0,-3)) ?
                words.get(key.slice(0,-3)) + '…' : null);
        if (!value) return;
        const zh = raw.replace(core, value);
        if (!record) record = new Map();
        original.set(node, record);
        record.set(attr, {raw, zh});
        write(node, attr, zh);
    }
    function restore(node, record) {
        for (const [attr, pair] of record) {
            if (read(node, attr) === pair.zh) write(node, attr, pair.raw);
        }
        original.delete(node);
    }
    function visit(el) {
        if (el.closest(protectedArea) || el.parentElement?.closest('[contenteditable]:not([contenteditable="false"])')) return;
        for (const attr of attrs) if (el.hasAttribute(attr)) translate(el, attr);
        if (!el.matches(controls) || el.closest(skipText)) return;
        // Exact leaf labels only. Never replace innerHTML, live input values or whole subtrees.
        const walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT);
        let node;
        while ((node = walker.nextNode())) {
            const parent = node.parentElement;
            if (!parent.closest(protectedArea) && !parent.closest(skipText)) translate(node, '');
        }
    }
    function scan(root) {
        if (!root.isConnected || root.closest(protectedArea)) return;
        if (root.matches(targets)) visit(root);
        for (const el of root.querySelectorAll(targets)) visit(el);
    }
    function flush() {
        scheduled = 0;
        if (!allowed()) { enable(false); return; }
        if (removed) {
            for (const [node, record] of original) {
                if (!node.isConnected) restore(node, record);
            }
            removed = false;
        }
        for (const root of dirty) scan(root);
        dirty.clear();
    }
    const observer = new MutationObserver(changes => {
        for (const change of changes) {
            const target = change.target;
            // Ignore our own writes. Never enqueue the entire conversation for a text update.
            if (change.type !== 'childList') {
                const attr = change.attributeName || '';
                const pair = original.get(target)?.get(attr);
                if (pair && read(target, attr) === pair.zh) continue;
                if (attr) {
                    if (target.matches(targets)) dirty.add(target);
                    continue;
                }
            }
            if (target === document && document.documentElement) dirty.add(document.documentElement);
            const el = change.type === 'characterData' ? target.parentElement : target;
            if (!(el instanceof Element) || el.closest(protectedArea)) continue;
            if (change.removedNodes.length) removed = true;
            const control = el.closest(controls);
            if (control) dirty.add(control);
            else for (const added of change.addedNodes) {
                if (added instanceof Element) dirty.add(added);
            }
        }
        if (!scheduled && (removed || dirty.size)) scheduled = requestAnimationFrame(flush);
    });
    function enable(on) {
        if (on === running) return;
        running = on;
        if (on) {
            if (document.documentElement) scan(document.documentElement);
            observer.observe(document, {subtree:true, childList:true, characterData:true,
                attributes:true, attributeFilter:attrs});
        } else {
            observer.disconnect();
            cancelAnimationFrame(scheduled);
            scheduled = 0;
            removed = false;
            dirty.clear();
            for (const [node, record] of original) restore(node, record);
        }
    }
    return enable;
}
