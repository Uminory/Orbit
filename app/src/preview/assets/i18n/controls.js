// Runs in Orbit's private reading world. No page text leaves this closure.
function localize(words, allowed) {
    const controls = [
        'button','summary','label','legend','h1','h2','h3','h4','h5','h6','dt','dd',
        'nav','aside','dialog','[popover]','[aria-modal="true"]','[aria-haspopup]',
        '[role="button"]','[role="dialog"]','[role="menu"]','[role="menuitem"]',
        '[role="menuitemcheckbox"]','[role="menuitemradio"]','[role="heading"]',
        '[role="switch"]','[role="tab"]','[role="tooltip"]','[role="status"]',
        '[role="toolbar"]','[role="option"]','[role="listbox"]','[role="radio"]',
        '[data-radix-popper-content-wrapper]','[data-vaul-drawer]','[data-tooltip-id]',
        '[data-testid="model-selector-effort-option"]','.cursor-pointer'
    ].join(',');
    const fields = 'input,textarea,[role="textbox"],[contenteditable]:not([contenteditable="false"])';
    const protectedArea = [
        'pre','code','kbd','samp','script','style','svg','math','canvas','noscript','template',
        'head','iframe','[translate="no"]','.notranslate','.monaco-editor','.cm-editor',
        '.CodeMirror','.xterm','[role="log"]','[data-message-id]','[data-message-author-role]',
        '[data-message-content]','[data-testid*="message-content"]','[data-testid*="message-body"]',
        '.markdown','.markdown-body','.prose','.message-content','.terminal','.chat-message',
        '.user-message','.assistant-message','.message-body','.chat-bubble','.conversation-title',
        '[data-message-role]','[data-testid*="conversation-title"]','[data-testid*="file-name"]',
        '[data-filename]','[data-file-path]','[data-conversation-id]','[data-project-id]',
        '[data-artifact-id]','[data-terminal]','[data-diff]','[role="treeitem"]','[role="grid"]',
        '[role="document"]','input[type="password"]','[class*="material-symbols"]',
        '[class*="material-icons"]','.google-symbols','.codicon'
    ].join(',');
    const blocked = protectedArea + ',' + fields;
    const attrs = ['placeholder','aria-placeholder','data-placeholder','title','aria-label'];
    const hints = ['placeholder','aria-placeholder','data-placeholder'];
    const hintSelector = hints.map(a=>'['+a+']').join(',');
    const attrSelector = attrs.map(a=>'['+a+']').join(',');
    // Plain mobile sheets often use no ARIA role. Limit ambiguous one-word matches.
    const labels = new Set(('automations plugins preferences permissions agent environments system ' +
        'general appearance shortcuts navigation conversation projects conversations folder mentions ' +
        'actions usage model models orchestrator new minimal low medium high max chat queue ' +
        'theme contrast font default verbose strong preset background foreground accent ' +
        'accessibility voice microphone volume change plan open turbo online offline').split(' '));
    const original = new Map(), dirty = new Set();
    let running = false, scheduled = 0, removed = false;

    function duration(text) {
        const units = {d:'天',h:'小时',m:'分钟',s:'秒',day:'天',hour:'小时',minute:'分钟',second:'秒'};
        if (!/^\d{1,4}\s*(?:[dhms]|(?:day|hour|minute|second)s?)(?:,?\s+\d{1,4}\s*(?:[dhms]|(?:day|hour|minute|second)s?)){0,3}$/.test(text)) return '';
        return text.replace(/(\d+)\s*(day|hour|minute|second|[dhms])s?/g, (_, n, unit)=>n+units[unit])
            .replace(/,?\s+/g,'');
    }

    // React can leave the number and its unit in adjacent nodes. Do not replace the number.
    function before(node) {
        if (!node) return '';
        const prev = node.previousSibling || node.parentElement?.previousSibling;
        const leaf = prev instanceof Element && !prev.matches(blocked) && prev.childNodes.length===1
            ? prev.firstChild : prev;
        return leaf?.nodeType===Node.TEXT_NODE && leaf.length<80 ? leaf.data.trim() : '';
    }

    function dynamic(key, core, el, node) {
        if (key==='% left' && /^\d+(?:\.\d+)?$/.test(before(node))) return '% 可用';
        if (key==='left' && /^\d+(?:\.\d+)?\s*%$/.test(before(node))) return '可用';
        if (/^(?:day|hour|minute|second)s?[,.]?$/.test(key) && /^\d+$/.test(before(node))) {
            return duration('1 '+key.replace(/[,.]$/,'')).slice(1) + (key.endsWith('.') ? '。' : '');
        }
        let m = key.match(/^(\d{1,3}(?:\.\d+)?)\s*%\s*left$/);
        if (m) return '剩余 '+m[1]+'%';
        m = key.match(/^resets in (.+)$/);
        if (m) {
            const time = duration(m[1]);
            if (time) return time+'后重置';
            if (m[1]==='<1m') return '不到 1 分钟后重置';
        }
        m = key.match(/^you have used some of your (weekly|daily|5-hour|five[- ]hour) limit[,.]?\s*(?:it will fully refresh in(?: (.+?))?)?\.?$/);
        if (m) {
            const period = m[1]==='weekly' ? '每周' : m[1]==='daily' ? '每日' : '5 小时';
            const prefix = '已使用部分'+period+'额度';
            if (!m[2]) return prefix + (key.includes('refresh') ? '，完全恢复倒计时：' : '');
            const time = duration(m[2]);
            if (time) return prefix+'，'+time+'后完全恢复。';
        }
        if (/^\d/.test(key)) {
            const time = duration(key.replace(/\.$/,''));
            if (time && (key.includes(' ') || el.closest('time,small,[role="status"],[data-time]') ||
                /(?:倒计时：|resets in|refresh in)$/i.test(before(node)))) return time;
            if (/^\d{1,4}\s*(?:seconds?|minutes?|hours?|days?|[dhms]) ago$/.test(key))
                return duration(key.slice(0,-4))+'前';
        }
        m = core.match(/^Your plan:\s*(Google AI (?:Plus|Pro|Ultra))$/i);
        if (m) return '当前套餐：'+m[1];
        m = core.match(/^(Gemini (?:Neon|Carbon|Helium|Hydrogen)|Claude (?:Opus|Sonnet|Haiku) [\d.]+)\s+(Low|Medium|High|Max)$/i);
        if (m) return m[1]+' '+words.get(m[2].toLowerCase());
        m = key.match(/^\+\s*(add (?:secret|variable|project|workspace))$/);
        if (m) return '+ '+words.get(m[1]);
        if (/^[·•]\s*(offline|online)$/.test(key)) return core[0]+' '+words.get(key.slice(1).trim());
        return null;
    }

    function lookup(core, node, attr) {
        const el = attr ? node : node.parentElement;
        const key = core.replace(/[\u200b\ufeff]/g,'').replace(/\s+/g,' ').replace(/[’‘]/g,"'")
            .replace(/[\u2010\u2011]/g,'-').replace(/…/g,'...').trim().toLowerCase();
        let value = words.get(key);
        if (!value && key.endsWith('...') && words.has(key.slice(0,-3)))
            value = words.get(key.slice(0,-3)) + '…';
        if (!value && key.endsWith('.') && words.has(key.slice(0,-1)))
            value = words.get(key.slice(0,-1)) + '。';
        if (!value) return dynamic(key, core, el, attr ? null : node);
        if (key==='system' && el.closest('[role="radio"],[role="option"],[role="radiogroup"]'))
            return '跟随系统';
        if (key==='new' && el.closest('[data-testid="sidecar-new-button"]')) return '新建';
        if (attr || el.closest(controls)) return value;
        if (!el.matches('div,span,small,strong,b,p,li,a,section,header,footer,time,td,th')) return null;
        if (el.matches('p') && !key.endsWith('.') && key.length<36) return null;
        if (key.includes(' ') || (labels.has(key) && core!==key)) return value;
        return null;
    }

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
        if (!raw || raw.length > 320 || !/[a-z]/i.test(raw)) return;
        const core = raw.trim();
        const value = lookup(core, node, attr);
        if (!value) return;
        const zh = raw.replace(core, () => value);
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

    // Some editors render the hint via ::before on a nested, empty paragraph.
    function nestedHints(root) {
        if (root.matches(protectedArea)) return;
        const apply = el => {
            if (el.closest(protectedArea)) return;
            for (const attr of hints) if (el.hasAttribute(attr)) translate(el, attr);
        };
        if (root.matches(hintSelector)) apply(root);
        for (const el of root.querySelectorAll(hintSelector)) apply(el);
    }

    // Prune whole excluded subtrees before reading text. For an editor, visit only its hints.
    function visit(node) {
        if (node.nodeType === Node.TEXT_NODE) {
            if (node.length <= 320 && node.parentElement) translate(node, '');
            return NodeFilter.FILTER_REJECT;
        }
        if (node.matches(protectedArea)) return NodeFilter.FILTER_REJECT;
        const field = node.matches(fields);
        if (node.matches(attrSelector) && (field || node.matches(controls) ||
            node.matches('[placeholder],[data-placeholder],[aria-placeholder],a,[tabindex]'))) {
            for (const attr of attrs) if (node.hasAttribute(attr)) translate(node, attr);
        }
        if (field && node.firstElementChild) nestedHints(node);
        return field ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT;
    }

    function scan(root) {
        if (!root.isConnected || root.parentElement?.closest(blocked)) return;
        if (visit(root) === NodeFilter.FILTER_REJECT) return;
        const walker = document.createTreeWalker(root, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT, visit);
        while (walker.nextNode()) { /* visit filters each descendant once */ }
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
            if (change.type !== 'childList') {
                const attr = change.attributeName || '';
                const pair = original.get(target)?.get(attr);
                if (pair && read(target, attr) === pair.zh) continue;
                if (attr) {
                    if (target.closest(protectedArea)) continue;
                    if (hints.includes(attr) || (!target.parentElement?.closest(fields) &&
                        (target.matches(fields) || target.matches(controls) || target.matches('a,[tabindex]'))))
                        translate(target, attr);
                } else if (!target.parentElement?.closest(blocked)) dirty.add(target);
                continue;
            }
            if (target instanceof Element && target.closest(protectedArea)) continue;
            if (change.removedNodes.length) removed = true;
            if (target instanceof Element && target.closest(fields)) {
                for (const added of change.addedNodes) if (added instanceof Element) nestedHints(added);
                continue;
            }
            for (const added of change.addedNodes) {
                if (added.nodeType===Node.TEXT_NODE || added instanceof Element) dirty.add(added);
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
