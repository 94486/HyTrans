// Node.js CDP regression check: intercom English (side B) -> Chinese (side A).
// Usage: node scripts/smoke/check_intercom.js <webview-devtools-ws-url>
const ws = new WebSocket(process.argv[2]);
let id = 0;
const pending = new Map();
function send(method, params = {}) {
  return new Promise((res, rej) => {
    const i = ++id;
    pending.set(i, { res, rej });
    ws.send(JSON.stringify({ id: i, method, params }));
  });
}
ws.onmessage = ev => {
  const m = JSON.parse(ev.data);
  if (m.id && pending.has(m.id)) {
    const p = pending.get(m.id);
    pending.delete(m.id);
    m.error ? p.rej(new Error(JSON.stringify(m.error))) : p.res(m.result);
  }
};
async function ev(expr) {
  const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true, awaitPromise: true });
  if (r.exceptionDetails) throw new Error(JSON.stringify(r.exceptionDetails));
  return r.result.value;
}
const sleep = ms => new Promise(r => setTimeout(r, ms));
ws.onopen = async () => {
  let ok = false;
  try {
    for (let i = 0; i < 120; i++) {
      const ready = await ev('typeof Android !== "undefined" && typeof handleIntercomAsrResult === "function" && typeof translateText === "function"');
      if (ready) break;
      await sleep(500);
    }
    const res = await ev(`(async () => {
      const origA = settings.icLangA, origB = settings.icLangB, origT = settings.target;
      const prevPhase = intercom.phase;
      if (intercom.phase !== 'idle') icInterrupt();
      settings.icLangA = 'zh-CN';
      settings.icLangB = 'en';
      settings.target = 'en'; // 模拟主界面默认目标英文，验证对讲不会被全局目标带偏
      saveSettings();
      icSyncLangUI();
      icResetPanels();
      const source = 'Hello, how are you today?';
      intercom.phase = 'listening';
      intercom.side = 'B';
      handleIntercomAsrResult({ text: source, side: 'B', engine: 'sensevoice', elapsedMs: 100, audioMs: 1600 });
      const t0 = Date.now();
      while (Date.now() - t0 < 60000) {
        const out = (document.querySelector('#icTextA')?.textContent || '').trim();
        if (intercom.phase === 'idle' && out) break;
        await new Promise(r => setTimeout(r, 300));
      }
      const result = {
        src: (document.querySelector('#icTextB')?.textContent || '').trim(),
        out: (document.querySelector('#icTextA')?.textContent || '').trim(),
        statusB: (document.querySelector('#icStatusB')?.textContent || '').trim(),
        statusA: (document.querySelector('#icStatusA')?.textContent || '').trim()
      };
      settings.icLangA = origA;
      settings.icLangB = origB;
      settings.target = origT;
      saveSettings();
      icSyncLangUI();
      icResetPanels();
      intercom.phase = prevPhase || 'idle';
      return JSON.stringify(result);
    })()`);
    const o = JSON.parse(res);
    console.log(JSON.stringify(o, null, 2));
    ok = o.src.includes('Hello') && /[\u4e00-\u9fff]/.test(o.out) && !/Hello/i.test(o.out) && o.statusB.includes('简体中文');
  } catch (e) {
    console.log('ERR', e.message);
  }
  ws.close();
  process.exit(ok ? 0 : 1);
};
setTimeout(() => { console.log('TIMEOUT'); process.exit(1); }, 90000);
