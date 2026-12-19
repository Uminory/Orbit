"""Local desktop Chromium fixture for the private reading world, no live requests."""
import json
from pathlib import Path
import shutil

from playwright.sync_api import sync_playwright

script = Path('app/src/preview/java/dev/uminory/orbit/Reading.java').read_text().split('"""')[1]
site = 'https://antigravity.google.com'
app = 'https://antigravity.static.usercontent.goog'
html = """<!doctype html><style>
body {margin:0} main {height:100vh;overflow:auto} section {height:3000px;flex-shrink:0}
pre {width:200px;overflow:auto} iframe {width:100%;height:95vh;border:none}
</style><main><section>
<pre id="block"><code>""" + 'a'*180 + """</code></pre>
<div class="monaco-editor"><pre id="editor">example</pre></div>
<pre id="input" contenteditable>text</pre>
</section></main>"""


def attach(page, frame):
    session = page.context.new_cdp_session(frame)
    fid = session.send('Page.getFrameTree')['frameTree']['frame']['id']
    context = session.send('Page.createIsolatedWorld', dict(
        frameId=fid, worldName='orbit.reading'))['executionContextId']

    def run(expr):
        result = session.send('Runtime.evaluate', dict(
            contextId=context, expression=expr, returnByValue=True))
        assert 'exceptionDetails' not in result, str(result)[:300]
        return result['result'].get('value')

    run('self.OrbitReading={postMessage(s){self.statusWord=s}};' + script)
    assert frame.evaluate('typeof self.OrbitReading') == 'undefined'
    return run


def exercise(run):
    def send(action):
        return run('OrbitReading.onmessage({data:' + json.dumps(action) + '});statusWord')

    assert run('statusWord') == 'ready'
    run("self.m=document.querySelector('main');m.scrollTop=222")
    assert send('end') == 'moved'
    assert run('m.scrollTop===m.scrollHeight-m.clientHeight')
    send('undo')
    assert run('m.scrollTop') == 222
    assert send('start') == 'moved'
    assert send('start') == 'edge'
    assert run('m.scrollTop') == 0
    run("m.style.display='flex';m.style.flexDirection='column-reverse'")
    assert send('start') == 'moved'
    assert run('m.scrollTop') < 0
    assert send('end') == 'moved'
    assert run('m.scrollTop') == 0
    run("self.b=document.querySelector('#block');self.original=b.textContent")
    assert run('b.scrollWidth>b.clientWidth')
    send('wrap')
    send('wrap')
    assert run('b.scrollWidth===b.clientWidth && original===b.textContent')
    for selector in ['#editor', '#input']:
        assert run(f"getComputedStyle(document.querySelector('{selector}')).whiteSpace") == 'pre'
    run("self.late=b.cloneNode(true);m.append(late)")
    assert run("getComputedStyle(late).whiteSpace") == 'pre-wrap'
    send('plain')
    assert run('b.scrollWidth>b.clientWidth && document.adoptedStyleSheets.length===0')


with sync_playwright() as p:
    browser = p.chromium.launch(executable_path=shutil.which('chromium'))
    page = browser.new_page(viewport={'width': 390, 'height': 800})
    page.route('**/*', lambda r: r.fulfill(content_type='text/html',
        body=f'<iframe src="{app}/panel"></iframe>' if r.request.url.endswith('/embed') else html))
    page.goto(site + '/u/1/')
    exercise(attach(page, page.main_frame))
    page.goto(site + '/embed')
    exercise(attach(page, page.frames[1]))
    for url in [site + '/oauth', site + '/signin', site + '/continue', app, 'https://example.org']:
        page.goto(url)
        assert attach(page, page.main_frame)('typeof OrbitReading.onmessage') == 'undefined'
    page.goto('https://example.org/embed')
    assert attach(page, page.frames[1])('typeof OrbitReading.onmessage') == 'undefined'
    browser.close()
    print('Reading controls, frame boundaries and login exclusions passed')
