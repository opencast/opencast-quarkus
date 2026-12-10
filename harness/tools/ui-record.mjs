#!/usr/bin/env node
// Record the HTTP calls an SPA makes while visiting routes, in a headless browser driven by Playwright.
// Used for corpus part (d): "browser-recorded Admin UI / player flows" (see ../corpus/README.md).
// Usage: node tools/ui-record.mjs OUT.json BASE_URL USER:PASS [--click "css|text"...] ROUTE...
//   ROUTE = path (with hash) to open, e.g. /admin-ui/index.html#/events/events ; waits for network idle, records XHR/fetch
//   "--click css:SELECTOR" clicks the first match of a CSS selector.
//   "--click text" after a ROUTE clicks the first element containing that text (button/link/tab) and records what follows.
// Output: [{route, calls:[{method,url,status,contentType,post}]}] ; credentials are not stored (sent via extra header).
// Browser: Playwright's own build of chromium (default), firefox or webkit: BROWSER=firefox. One-time setup in tools/:
//   npm ci && npx playwright install chromium
import { writeFileSync } from 'node:fs';
import { chromium, firefox, webkit } from 'playwright';

const [out, base, cred, ...rest] = process.argv.slice(2);
const engines = { chromium, firefox, webkit };
const name = process.env.BROWSER || 'chromium';
if (!engines[name]) { console.error(`BROWSER must be one of: ${Object.keys(engines).join(', ')}`); process.exit(1); }
let browser;
try {
  browser = await engines[name].launch();
} catch (e) {
  console.error(`Could not start ${name}: ${e.message.split('\n')[0]}\nSet it up once in tools/: npm ci && npx playwright install ${name}`);
  process.exit(1);
}
const sleep = ms => new Promise(r => setTimeout(r, ms));
// the resource types keep the names of the Chrome DevTools protocol, which the existing recordings and ui_routes.py use
const typeName = t => ({ xhr: 'XHR', eventsource: 'EventSource', texttrack: 'TextTrack', websocket: 'WebSocket' }[t] ?? t[0].toUpperCase() + t.slice(1));
let calls = new Map(); let inflight = 0; let last = Date.now();
let context = null; let page = null;
// Every route is visited in a fresh browser context (empty HTTP cache, no storage): otherwise answers from the cache make
// calls disappear from later routes and the recordings differ from run to run. Clicks stay in the context of their route.
async function freshPage() {
  if (context) await context.close();
  context = await browser.newContext({
    viewport: { width: 1400, height: 1000 },
    extraHTTPHeaders: { Authorization: 'Basic ' + Buffer.from(cred).toString('base64') },
  });
  page = await context.newPage();
  page.on('request', req => {
    if (req.url().startsWith('data:')) return;
    const u = new URL(req.url());
    calls.set(req, { method: req.method(), url: u.pathname + u.search, type: typeName(req.resourceType()), post: req.postData() ?? undefined, ct: req.headers()['content-type'] });
    inflight++; last = Date.now();
  });
  page.on('response', async res => {
    const c = calls.get(res.request());
    if (c) { c.status = res.status(); c.contentType = (res.headers()['content-type'] || '').split(';')[0].trim(); }
  });
  const done = req => { if (calls.has(req)) { inflight = Math.max(0, inflight - 1); last = Date.now(); } };
  page.on('requestfinished', done);
  page.on('requestfailed', done);
}
await freshPage();
async function idle(max = 20000) { const t0 = Date.now(); while (Date.now() - t0 < max) { await sleep(300); if (inflight === 0 && Date.now() - last > 1500) return; } }
const result = [];
function take(label) { const list = [...calls.values()].filter(c => c.type !== 'Document' || c.url.includes('.json') || !/\.(html|js|css|png|svg|ico|woff2?)(\?|$)/.test(c.url)); calls = new Map(); result.push({ route: label, calls: list }); }
let route = null;
for (const a of rest) {
  if (a === '--click' || a === '--eval') continue;
  if (rest[rest.indexOf(a) - 1] === '--eval') { console.log('eval:', JSON.stringify(await page.evaluate(a))); continue; }
  if (rest[rest.indexOf(a) - 1] === '--click') {
    const expr = a.startsWith('css:') ? `(() => { const e = document.querySelector(${JSON.stringify(a.slice(4))}); if (!e) return null; e.scrollIntoView({block: 'center'}); const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; })()` : `(() => { const t = ${JSON.stringify(a)}; const els = [...document.querySelectorAll('a,button,li,span,div,td,th,label,input[type=checkbox],[title],[aria-label]')].filter(x => x.offsetParent !== null);
      const txt = x => (x.textContent || '').trim();
      const attr = x => x.getAttribute('title') === t || x.getAttribute('aria-label') === t;
      const ex = els.filter(x => txt(x) === t || attr(x)); const e = ex.length ? ex[ex.length - 1] : els.find(x => txt(x).startsWith(t) && x.children.length < 2);
      if (!e) return null; e.scrollIntoView({block: 'center'}); const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; })()`;
    let pt = null;
    for (let k = 0; k < 24 && !pt; k++) { pt = await page.evaluate(expr); if (!pt) await sleep(500); }  // up to 12 s: tables render late after a start
    if (pt) { await page.mouse.move(pt[0], pt[1]); await page.mouse.down(); await page.mouse.up(); }
    last = Date.now(); await idle(); take((route || '') + ' click:' + a + ' -> ' + !!pt); continue;
  }
  route = a;
  await freshPage(); calls = new Map(); inflight = 0;
  // the quiet period counts from the start of the navigation, not from the last request of the previous page
  last = Date.now();
  await page.goto(base + a, { waitUntil: 'load' }).catch(() => {}); last = Date.now(); await idle(); await sleep(500); await idle(); take(a);
}
writeFileSync(out, JSON.stringify(result, null, 1));
await browser.close();
process.exit(0);
