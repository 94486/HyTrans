// Node.js CDP smoke test. Usage: node scripts/smoke/check_translate.js <webview-devtools-ws-url>
// Runs one translation and verifies output + performance indicators (enginePerf/aboutMem).
const ws = new WebSocket(process.argv[2]);
let id = 0; const pending = new Map();
function send(method, params = {}) { return new Promise((res, rej) => { const i = ++id; pending.set(i, { res, rej }); ws.send(JSON.stringify({ id: i, method, params })); }); }
ws.onmessage = ev => { const m = JSON.parse(ev.data); if (m.id && pending.has(m.id)) { const p = pending.get(m.id); pending.delete(m.id); m.error ? p.rej(new Error(JSON.stringify(m.error))) : p.res(m.result); } };
async function ev(expr) { const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true, awaitPromise: true }); if (r.exceptionDetails) throw new Error(JSON.stringify(r.exceptionDetails)); return r.result.value; }
const sleep = ms => new Promise(r => setTimeout(r, ms));
ws.onopen = async () => {
  let ok = false;
  try {
    for (let i = 0; i < 120; i++) {
      const ready = await ev('typeof Android !== "undefined" && typeof doTranslate === "function" && typeof engineStatus === "object"');
      if (ready) break;
      await sleep(500);
    }
    for (let i = 0; i < 60; i++) {
      const st = JSON.parse(await ev('JSON.stringify(engineStatus)'));
      if (st.status === 'ready' || st.status === 'error') break;
      await sleep(500);
    }
    const res = await ev(`(async () => {
      const ta = document.querySelector('#inputText');
      ta.value = '人工智能正在改变世界。';
      updateCharCount();
      const p = doTranslate();
      const t0 = Date.now();
      while (translating && Date.now() - t0 < 90000) await new Promise(r => setTimeout(r, 200));
      await p;
      return JSON.stringify({
        out: (document.querySelector('#outputText') || {}).textContent || '',
        meta: (document.querySelector('#outputMeta') || {}).textContent || '',
        enginePerf: (document.querySelector('#enginePerf') || {}).textContent || '',
        enginePerfHidden: document.querySelector('#enginePerf').hidden,
        aboutMem: (document.querySelector('#aboutMem') || {}).textContent || '',
        aboutMemHidden: document.querySelector('#aboutMem').hidden
      });
    })()`);
    const o = JSON.parse(res);
    console.log(JSON.stringify(o, null, 2));
    ok = o.out.length > 0 && o.meta.length > 0 && !o.enginePerfHidden && o.enginePerf.length > 0 &&
      !o.aboutMemHidden && o.aboutMem.length > 0;
  } catch (e) { console.log('ERR', e.message); }
  ws.close();
  process.exit(ok ? 0 : 1);
};
setTimeout(() => { console.log('TIMEOUT'); process.exit(1); }, 150000);
