#!/usr/bin/env node
// Record the HTTP calls an SPA makes while visiting routes, using headless Google Chrome over the DevTools protocol.
// Used for corpus part (d): "browser-recorded Admin UI / player flows" when the built-in browser pane is unavailable.
// Usage: node tools/ui-record.mjs OUT.json BASE_URL USER:PASS [--click "css|text"...] ROUTE...
//   ROUTE = path (with hash) to open, e.g. /admin-ui/index.html#/events/events ; waits for network idle, records XHR/fetch
//   "--click css:SELECTOR" clicks the first match of a CSS selector.
//   "--click text" after a ROUTE clicks the first element containing that text (button/link/tab) and records what follows.
// Output: [{route, calls:[{method,url,status,contentType,post}]}] ; credentials are not stored (sent via extra header).
import { spawn } from 'node:child_process';
import { writeFileSync, mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const [out, base, cred, ...rest] = process.argv.slice(2);
const chrome = process.env.CHROME || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const port = 9333 + Math.floor(Math.random() * 500);
const dir = mkdtempSync(join(tmpdir(), 'ui-record-'));
const proc = spawn(chrome, ['--headless=new', `--remote-debugging-port=${port}`, `--user-data-dir=${dir}`, '--no-first-run', '--disable-gpu',
  '--window-size=1400,1000', 'about:blank'], { stdio: 'ignore' });
const sleep = ms => new Promise(r => setTimeout(r, ms));
let ver;
for (let i = 0; i < 50; i++) { try { ver = await (await fetch(`http://127.0.0.1:${port}/json/version`)).json(); break; } catch { await sleep(200); } }
const targets = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
const ws = new WebSocket(targets.find(t => t.type === 'page').webSocketDebuggerUrl);
await new Promise(r => ws.addEventListener('open', r));
let id = 0; const pending = new Map(); const handlers = [];
ws.addEventListener('message', ev => { const m = JSON.parse(ev.data); if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); } else handlers.forEach(h => h(m)); });
const send = (method, params = {}) => new Promise(r => { const i = ++id; pending.set(i, r); ws.send(JSON.stringify({ id: i, method, params })); });
await send('Network.enable'); await send('Page.enable'); await send('Runtime.enable');
await send('Network.setExtraHTTPHeaders', { headers: { Authorization: 'Basic ' + Buffer.from(cred).toString('base64') } });
let calls = new Map(); let inflight = 0; let last = Date.now();
handlers.push(m => {
  const p = m.params;
  if (m.method === 'Network.requestWillBeSent' && true && !p.request.url.startsWith('data:')) {
    const u = new URL(p.request.url);
    calls.set(p.requestId, { method: p.request.method, url: u.pathname + u.search, type: p.type, post: p.request.postData, ct: p.request.headers['Content-Type'] });
    inflight++; last = Date.now();
  }
  if (m.method === 'Network.responseReceived' && calls.has(p.requestId)) { const c = calls.get(p.requestId); c.status = p.response.status; c.contentType = p.response.mimeType; }
  if (m.method === 'Network.loadingFinished' || m.method === 'Network.loadingFailed') { inflight = Math.max(0, inflight - 1); last = Date.now(); }
});
async function idle(max = 20000) { const t0 = Date.now(); while (Date.now() - t0 < max) { await sleep(300); if (inflight === 0 && Date.now() - last > 1500) return; } }
const result = [];
function take(label) { const list = [...calls.values()].filter(c => c.type !== 'Document' || c.url.includes('.json') || !/\.(html|js|css|png|svg|ico|woff2?)(\?|$)/.test(c.url)); calls = new Map(); result.push({ route: label, calls: list }); }
let route = null;
for (const a of rest) {
  if (a === '--click' || a === '--eval') continue;
  if (rest[rest.indexOf(a) - 1] === '--eval') { const r = await send('Runtime.evaluate', { expression: a, returnByValue: true }); console.log('eval:', JSON.stringify(r.result.result.value)); continue; }
  if (rest[rest.indexOf(a) - 1] === '--click') {
    const expr = a.startsWith('css:') ? `(() => { const e = document.querySelector(${JSON.stringify(a.slice(4))}); if (!e) return null; e.scrollIntoView({block: 'center'}); const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; })()` : `(() => { const t = ${JSON.stringify(a)}; const els = [...document.querySelectorAll('a,button,li,span,div,td,th,label,input[type=checkbox],[title],[aria-label]')].filter(x => x.offsetParent !== null);
      const txt = x => (x.textContent || '').trim();
      const attr = x => x.getAttribute('title') === t || x.getAttribute('aria-label') === t;
      const ex = els.filter(x => txt(x) === t || attr(x)); const e = ex.length ? ex[ex.length - 1] : els.find(x => txt(x).startsWith(t) && x.children.length < 2);
      if (!e) return null; e.scrollIntoView({block: 'center'}); const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; })()`;
    let r, pt = null;
    for (let k = 0; k < 8 && !pt; k++) { r = await send('Runtime.evaluate', { expression: expr, returnByValue: true }); pt = r.result.result.value; if (!pt) await sleep(500); }
    if (!pt && process.env.UIDEBUG) console.log(JSON.stringify(r).slice(0, 600));
    if (pt) { for (const type of ['mouseMoved', 'mousePressed', 'mouseReleased']) await send('Input.dispatchMouseEvent', { type, x: pt[0], y: pt[1], button: 'left', clickCount: 1 }); }
    r.result.result.value = !!pt;
    await idle(); take((route || '') + ' click:' + a + ' -> ' + r.result.result.value); continue;
  }
  route = a;
  await send('Page.navigate', { url: 'about:blank' }); await sleep(300); calls = new Map(); inflight = 0;
  await send('Page.navigate', { url: base + a }); await idle(); await sleep(500); await idle(); take(a);
}
writeFileSync(out, JSON.stringify(result, null, 1));
ws.close(); proc.kill();
process.exit(0);
