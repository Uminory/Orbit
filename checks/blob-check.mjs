// Simulate the two WebView scripts with a local Blob and an asynchronous FileReader.
import {readFileSync} from 'node:fs';
import {randomBytes} from 'node:crypto';
import assert from 'node:assert/strict';
import {runInNewContext} from 'node:vm';
const source = readFileSync('app/src/main/java/dev/uminory/orbit/PageDownload.java', 'utf8');
const [pin,read] = Array.from(source.matchAll(/= """([\s\S]*?)""";/g), m=>m[1].replaceAll("SLOT","window.slot"));
const origin = 'https://antigravity.google.com';
for (const size of [0,1,196608,196609,800001]) {
  const input = randomBytes(size);
  const env = {URL, location:{origin}, window:{},
    fetch:async url=>{assert.equal(url.origin,origin);return {ok:true,blob:async ()=>new Blob([input])}},
    FileReader:class { async readAsDataURL(part) {
      this.result='data:;base64,'+Buffer.from(await part.arrayBuffer()).toString('base64');
      this.onload();
    }}
  };
  const start = host=>runInNewContext(pin.replace('URL_VALUE',JSON.stringify('blob:'+host+'/file')),env);
  assert.equal(start('https://example.com'),false);
  assert.equal(start(origin),true);
  const chunks=[];
  for (let n=0;n<30;n++) {
    await new Promise(resolve=>setImmediate(resolve));
    const reply=runInNewContext(read.replaceAll('OFFSET',Math.min(size,chunks.length*196608)),env);
    if(reply==='wait') continue;
    if(reply==='size:'+size) chunks.push(Buffer.alloc(0));
    else chunks.push(Buffer.from(reply,'base64'));
    if(Buffer.concat(chunks).length>=size) break;
  }
  assert.deepEqual(Buffer.concat(chunks),input);
}
console.log('Blob test passed');
