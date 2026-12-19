"""Local desktop Chromium fixture for the private reading world, no live requests."""
import json
from pathlib import Path
import shutil

from playwright.sync_api import sync_playwright

script = Path('app/src/preview/java/dev/uminory/orbit/Reading.java').read_text().split('"""')[1]
assets = Path('app/src/preview/assets/i18n')
script = script.replace('/*LABELS*/', '(' + (assets/'controls.js').read_text() +
                        ')(new Map(Object.entries(' + (assets/'zh-CN.json').read_text() + ')), allowed)')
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



def labels(run, frame):
    def send(command):
        run("OrbitReading.onmessage({data:" + json.dumps(command) + "})")

    frame.evaluate("""() => {
        const panel = document.createElement('div');
        panel.id='fixture';
        panel.innerHTML=`
          <button id="new" title="Settings" aria-label="New Conversation"><span> New Conversation </span></button>
          <button id="download">Download</button>
          <div role="status" id="phase">Thinking…</div>
          <textarea id="box" placeholder="Ask anything, @ to mention, / for actions">Settings</textarea>
          <div id="edit" contenteditable="true" data-placeholder="Ask anything">Send</div>
          <input type="password" placeholder="Search" id="secret">
          <p>Settings</p><code>Copy</code>
          <div class="markdown"><button>Copy</button></div>
          <div class="xterm"><span role="button">Copy</span></div>
          <div data-conversation-id="x"><button>Copy</button></div>
          <div data-message-content><button>Copy</button></div>
          <div class="cm-editor"><button>Copy</button></div>
          <div translate="no"><button>Copy</button></div>
          <div data-filename><button>Copy</button></div>
          <button><i class="material-icons">download</i></button>
          <button id="unknown">Copy this important thing</button>`;
        document.body.append(panel);
        window.clicks=0;
        panel.querySelector('#new').onclick=()=>window.clicks++;
    }""")
    send('zh')
    assert frame.eval_on_selector('#new', 'b=>[b.textContent,b.title,b.ariaLabel]') == [' 新建对话 ', '设置', '新建对话']
    assert frame.eval_on_selector('#box', 'b=>[b.value,b.placeholder]') == ['Settings','输入消息，@ 提及内容，/ 使用命令']
    assert frame.eval_on_selector('#edit', 'b=>[b.textContent,b.dataset.placeholder]') == ['Send','随意提问']
    assert frame.eval_on_selector('#secret','b=>b.placeholder') == 'Search'
    assert frame.text_content('#phase') == '思考中…'
    assert frame.text_content('#unknown') == 'Copy this important thing'
    assert frame.text_content('#download') == '下载'
    assert frame.text_content('#fixture p') == 'Settings'
    assert frame.text_content('#fixture i') == 'download'
    assert frame.eval_on_selector_all('#fixture div button,#fixture div span,#fixture code',
                                      'els=>els.map(e=>e.textContent)') == ['Copy']*8
    frame.evaluate("""() => {
        document.querySelector('#new').click();
        const menu=document.createElement('div');
        menu.id='menu';menu.role='menuitem';menu.textContent='Rename conversation';
        document.body.append(menu);
        document.querySelector('#phase').firstChild.data='Running';
        document.querySelector('#new').title='Close';
        document.querySelector('#download').textContent='Updated by website';
    }""")
    frame.wait_for_function("""document.querySelector('#menu').textContent==='重命名对话'
          && document.querySelector('#phase').textContent==='运行中'
          && document.querySelector('#new').title==='关闭'""", timeout=3000)
    assert frame.evaluate('window.clicks') == 1
    send('original')
    assert frame.text_content('#new') == ' New Conversation '
    assert frame.text_content('#phase') == 'Running'
    assert frame.text_content('#download') == 'Updated by website'
    assert frame.eval_on_selector('#new','b=>b.title') == 'Close'
    assert frame.text_content('#menu') == 'Rename conversation'
    send('zh')
    assert frame.text_content('#menu') == '重命名对话'
    frame.evaluate("history.pushState({},'', '/signin')")
    frame.wait_for_function("document.querySelector('#menu').textContent==='Rename conversation'", timeout=3000)
    send('zh')
    assert frame.text_content('#menu') == 'Rename conversation'


with sync_playwright() as p:
    browser = p.chromium.launch(executable_path=shutil.which('chromium'))
    page = browser.new_page(viewport={'width': 390, 'height': 800})
    page.route('**/*', lambda r: r.fulfill(content_type='text/html',
        body=f'<iframe src="{app}/panel"></iframe>' if r.request.url.endswith('/embed') else html))
    page.goto(site + '/u/1/')
    run = attach(page, page.main_frame)
    exercise(run)
    labels(run, page.main_frame)
    page.goto(site + '/embed')
    run = attach(page, page.frames[1])
    exercise(run)
    labels(run, page.frames[1])
    for url in [site + '/oauth', site + '/signin', site + '/continue', app, 'https://example.org']:
        page.goto(url)
        assert attach(page, page.main_frame)('typeof OrbitReading.onmessage') == 'undefined'
    page.goto('https://example.org/embed')
    assert attach(page, page.frames[1])('typeof OrbitReading.onmessage') == 'undefined'
    browser.close()
    print('Reading controls, localization, frame boundaries and login exclusions passed')
