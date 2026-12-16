"""Desktop Chromium fixture. The Android WebMessage channel is simulated."""
import base64
import json
from pathlib import Path
import shutil

from playwright.sync_api import sync_playwright

script = Path('app/src/preview/java/dev/uminory/orbit/Preview.java').read_text().split('"""')[1]
script = script.replace(chr(92) * 2, chr(92))  # Java text block escaping
with sync_playwright() as p:
    browser = p.chromium.launch(executable_path=shutil.which('chromium'))
    page = browser.new_page()
    page.route('**/*', lambda r: r.fulfill(content_type='text/html', body="""
        <button onclick="frames[0].postMessage('save','*')">Save</button>
        <iframe sandbox="allow-scripts allow-downloads"
                srcdoc="<a download='example.bin'>Download</a>"></iframe>"""))
    page.goto('https://antigravity.google.com/')
    frame = page.frames[1]
    cdp = page.context.new_cdp_session(frame)
    fid = cdp.send('Page.getFrameTree')['frameTree']['frame']['id']
    context = cdp.send('Page.createIsolatedWorld', dict(
        frameId=fid, worldName='orbit.preview'))['executionContextId']

    def evaluate(expr):
        result = cdp.send('Runtime.evaluate', dict(
            contextId=context, expression=expr, returnByValue=True, awaitPromise=True))
        assert 'exceptionDetails' not in result, str(result)[:200]
        return result['result'].get('value')

    def send(message):
        evaluate('OrbitFilePort.onmessage({data:' + json.dumps(message) + '})')

    evaluate('self.OrbitFilePort={postMessage(x){self.packet=x}};' + script)
    assert frame.evaluate('typeof self.OrbitFilePort') == 'undefined'
    assert evaluate('self.packet') == 'ready'
    evaluate('self.packet=null')
    for mode in ('direct', 'revoke', 'toolbar'):
        url = frame.evaluate("""mode => {
            const a = document.querySelector('a');
            const url = URL.createObjectURL(new Blob([new Uint8Array(800001).fill(253)]));
            if (mode !== 'direct') a.href = url;
            a.onclick = e => {
                e.preventDefault();
                if (mode !== 'direct') URL.revokeObjectURL(url);
            };
            if (mode === 'toolbar') {
                window.onmessage = e => {
                    if (e.source === parent && e.data === 'save') {
                        a.click();
                        window.saved = true;
                    }
                };
            }
            return url;
        }""", mode)
        assert url.startswith('blob:null/')
        assert evaluate('self.packet') is None
        if mode == 'toolbar':
            page.locator('button').click()
            frame.wait_for_function('window.saved === true')
        else:
            frame.locator('a').click()
        assert evaluate('self.packet') == ('touch' if mode == 'direct' else url)
        send(url)
        send('meta:7')
        info = json.loads(evaluate('self.packet')[2:])
        assert info['name'] == ('' if mode == 'direct' else 'example.bin')
        assert not info['suggested']
        send('read:0')
        assert evaluate('self.packet') == '0:size:800001'
        out = bytearray()
        for i in range(1, 6):
            send(f'read:{i}')
            prefix, data = evaluate('self.packet').split(':', 1)
            assert prefix == str(i)
            out.extend(base64.b64decode(data, validate=True))
        assert out == bytes([253]) * 800001
        send('drop')
        evaluate('self.packet=null')
        send('read:6')
        assert evaluate('self.packet') is None
    for name, mime, text, guess in [
        ('中文 笔记.md', 'text/plain', '# 标题', ''),
        ('test.txt', '', 'hello', ''),
        ('', 'application/octet-stream', '# 标题', 'md'),
        ('', '', '普通文本', 'txt'),
        ('', '', 'a\x00b', ''),
        ('', 'application/pdf', '%PDF-1.7', ''),
    ]:
        url = frame.evaluate("""([name, type, text]) => {
            const a = document.querySelector('a');
            a.download = name;
            a.href = URL.createObjectURL(new Blob([text], {type}));
            a.onclick = e => { e.preventDefault(); URL.revokeObjectURL(a.href); };
            return a.href;
        }""", [name, mime, text])
        frame.locator('a').click()
        send(url)
        send('meta:9')
        info = json.loads(evaluate('self.packet')[2:])
        assert info == dict(name=name, type=mime, suggested=guess), info
        send('read:10')
        assert evaluate('self.packet') == f'10:size:{len(text.encode())}'
        send('read:11')
        assert base64.b64decode(evaluate('self.packet')[3:]) == text.encode()
        send('drop')
    browser.close()
    print('Opaque frame downloads passed')
