// Node.js CDP runtime check: prewarm, memory/thread diagnostics, translationBusy overlap flag.
// Run via: ANDROID_SERIAL=<serial> node scripts/smoke/run.js <hymt|vox> runtime
// Usage: node scripts/smoke/check_runtime.js <webview-devtools-ws-url>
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
function field(diag, key) {
  const m = diag.match(new RegExp('(?:^|\\s)' + key + '=([^\\s]+)'));
  return m ? m[1] : null;
}
function prewarmLine(diag) {
  return diag.split('\n').find(l => l.startsWith('lastPrewarm=')) || '';
}

ws.onopen = async () => {
  let ok = false;
  try {
    for (let i = 0; i < 60; i++) {
      const ready = await ev('typeof Android !== "undefined" && typeof prewarmAsrLang === "function" && typeof translationBusyEnter === "function" && typeof settings === "object"');
      if (ready) break;
      await sleep(300);
    }
    await sleep(600);
    const diag = () => ev('Android.getDiagnostics()');

    const required = ['cores=', 'lastTrimLevel=', 'translationBusy=', 'asrThreadsSense=',
      'asrThreadsParakeet=', 'cpuTranslationOverlap=', 'ocrViewActive=', 'lastPrewarm='];
    const d0 = await diag();
    const missing = required.filter(k => !d0.includes(k));
    if (missing.length) throw new Error('diagnostics missing fields: ' + missing.join(', '));

    // 1. ASR 预热：冷启动后触发中文预热；成功时 loaded=true，被内存门槛跳过时 loaded=false 且原因可见
    await ev('prewarmAsrLang("zh-CN")');
    let asrLine = '';
    let asr = null;
    for (let i = 0; i < 40; i++) {
      await sleep(300);
      const d = await diag();
      asrLine = prewarmLine(d);
      asr = JSON.parse(await ev('Android.getAsrStatus()'));
      if (asrLine.startsWith('lastPrewarm=asr ') && !asrLine.includes('result=skip-busy-after')) break;
    }
    if (!asrLine.startsWith('lastPrewarm=asr ')) throw new Error('asr prewarm result missing: ' + asrLine);
    if (asrLine.includes('result=error')) throw new Error('asr prewarm error: ' + asrLine);
    const asrPrewarmOk = asrLine.includes('result=ok') ? asr.loaded === true
      : (asrLine.includes('result=skip-loaded') ? asr.loaded === true
        : (asrLine.includes('result=skip-') ? asr.loaded === false : false));

    // 2. OCR 预热 + 离开释放
    await ev('Android.prewarmOcr()');
    let ocrLine = '';
    let ocr = null;
    for (let i = 0; i < 30; i++) {
      await sleep(300);
      const d = await diag();
      ocrLine = prewarmLine(d);
      ocr = JSON.parse(await ev('Android.getOcrStatus()'));
      if (ocrLine.startsWith('lastPrewarm=ocr ')) break;
    }
    if (!ocrLine.startsWith('lastPrewarm=ocr ')) throw new Error('ocr prewarm result missing: ' + ocrLine);
    if (ocrLine.includes('result=error')) throw new Error('ocr prewarm error: ' + ocrLine);
    const ocrOk = ocrLine.includes('result=skip-') ? true : (ocrLine.includes('result=ok') && ocr.loaded === true);
    let ocrReleaseOk = true;
    if (ocr && ocr.loaded) {
      await ev('Android.releaseOcrEngine()');
      await sleep(600);
      const dAfter = await diag();
      const ocrAfter = JSON.parse(await ev('Android.getOcrStatus()'));
      ocrReleaseOk = ocrAfter.loaded === false && field(dAfter, 'ocrViewActive') === 'false';
    }

    // 3. translationBusy 上报 → 仅在 CPU 翻译并行时 cpuTranslationOverlap=true
    await ev('translationBusyEnter()');
    await sleep(500);
    const dBusy = await diag();
    const backend = field(dBusy, 'backend');
    const busyTrue = field(dBusy, 'translationBusy') === 'true';
    const expectOverlap = backend !== 'hexagon';
    const overlapOk = field(dBusy, 'cpuTranslationOverlap') === String(expectOverlap);
    await ev('translationBusyLeave()');
    await sleep(500);
    const dIdle = await diag();
    const idleOk = field(dIdle, 'translationBusy') === 'false' && field(dIdle, 'cpuTranslationOverlap') === 'false';

    const result = {
      cores: field(d0, 'cores'),
      backend,
      diagnosticsOk: true,
      asrPrewarmOk,
      asrPrewarm: asrLine,
      asrLoaded: !!(asr && asr.loaded),
      ocrPrewarmOk: ocrOk,
      ocrPrewarm: ocrLine,
      ocrReleaseOk,
      busyTrue,
      overlapOk,
      idleOk
    };
    console.log(JSON.stringify(result, null, 2));
    ok = asrPrewarmOk && ocrOk && ocrReleaseOk && busyTrue && overlapOk && idleOk;
  } catch (e) {
    console.log('ERR', e.message || e);
  }
  ws.close();
  process.exit(ok ? 0 : 1);
};
setTimeout(() => { console.log('TIMEOUT'); process.exit(1); }, 90000);