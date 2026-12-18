// Node.js CDP smoke test. Usage: node scripts/smoke/check_ui.js <webview-devtools-ws-url>
// Verifies app boot, branding/version/author, unified ASR card, routing functions and performance UI hooks.
const ws = new WebSocket(process.argv[2]);
let id = 0; const pending = new Map();
function send(method, params = {}) { return new Promise((res, rej) => { const i = ++id; pending.set(i, { res, rej }); ws.send(JSON.stringify({ id: i, method, params })); }); }
ws.onmessage = ev => { const m = JSON.parse(ev.data); if (m.id && pending.has(m.id)) { const p = pending.get(m.id); pending.delete(m.id); m.error ? p.rej(new Error(JSON.stringify(m.error))) : p.res(m.result); } };
async function ev(expr) { const r = await send('Runtime.evaluate', { expression: expr, returnByValue: true, awaitPromise: true }); if (r.exceptionDetails) throw new Error(JSON.stringify(r.exceptionDetails)); return r.result.value; }
const sleep = ms => new Promise(r => setTimeout(r, ms));
ws.onopen = async () => {
  let ok = false;
  try {
    for (let i = 0; i < 60; i++) {
      const ready = await ev('typeof Android !== "undefined" && typeof resolveAsrRoute === "function" && typeof settings === "object"');
      if (ready) break;
      await sleep(300);
    }
    await sleep(800);
    const state = JSON.parse(await ev(`JSON.stringify({
      title: document.title,
      brand: document.querySelector('#brandTitle') && document.querySelector('#brandTitle').textContent,
      version: document.querySelector('#aboutVersion') && document.querySelector('#aboutVersion').textContent,
      author: document.querySelector('#aboutAuthor') && document.querySelector('#aboutAuthor').textContent,
      asrCards: document.querySelectorAll('#asrEngineChips').length,
      chips: document.querySelectorAll('#asrEngineChips .chip').length,
      hasVoicePartial: !!document.querySelector('#voicePartial'),
      hasAsrPerf: !!document.querySelector('#asrPerf'),
      hasEnginePerf: !!document.querySelector('#enginePerf'),
      hasAboutMem: !!document.querySelector('#aboutMem'),
      docOcrTab: !!document.querySelector('#tab-doc'),
      docOcrNav: !!document.querySelector('.nav-item[data-tab="doc"]'),
      docOcrNavLabel: (document.querySelector('.nav-item[data-tab="doc"]') || {}).textContent || '',
      ocrNavGone: !document.querySelector('.nav-item[data-tab="ocr"]'),
      navCount: document.querySelectorAll('.nav-item').length,
      docPane: !!document.querySelector('#tab-doc #docPane'),
      ocrPane: !!document.querySelector('#tab-doc #ocrPane'),
      docSubTabs: document.querySelectorAll('#docSubTabs .sub-tab').length,
      ocrCard: !!document.querySelector('#ocrBadge') && !!document.querySelector('#btnOcrDownload'),
      ocrLangs: document.querySelectorAll('#ocrSourceLang option').length,
      ocrSave: !!document.querySelector('#btnOcrSaveTxt') && !!document.querySelector('#btnOcrSaveMd') && !!document.querySelector('#btnOcrSaveDocx'),
      ocrCam: !!document.querySelector('#btnOcrCamera') && typeof Android.captureOcrImage === 'function',
      qnnRow: !!document.querySelector('#asrModelParakeetQnn') && !!document.querySelector('#btnParakeetQnnImport') && !!document.querySelector('#btnParakeetQnnDelete'),
      qnnRowHidden: document.querySelector('#asrModelParakeetQnn') ? document.querySelector('#asrModelParakeetQnn').hidden : null,
      modelPackBtn: !!document.querySelector('.pack-import-card #btnImportModelPack') && typeof Android.importModelPack === 'function',
      modelPackStandalone: !!document.querySelector('.pack-import-card #btnImportModelPack') && !document.querySelector('.pack-import-card #btnImportModel'),
      ggufBackupBtn: !!document.querySelector('#btnImportModel'),
      ocrFn: typeof handleOcrResult === 'function' && typeof doOcrTranslate === 'function' && typeof isOcrViewActive === 'function',
      routes: {
        zh: resolveAsrRoute('zh-CN'), en: resolveAsrRoute('en'),
        fr: resolveAsrRoute('fr'), auto: resolveAsrRoute('')
      },
      models: models.length
    })`) );
    console.log(JSON.stringify(state, null, 2));
    ok = state.asrCards === 1 && state.chips === 3 && state.hasVoicePartial && state.hasAsrPerf &&
      state.hasEnginePerf && state.hasAboutMem && state.author && state.author.includes('略懂的大龙猫') &&
      state.docOcrTab && state.docOcrNav && state.docOcrNavLabel.includes('OCR') && state.ocrNavGone &&
      state.navCount === 6 && state.docPane && state.ocrPane && state.docSubTabs === 2 &&
      state.ocrCard && state.ocrLangs > 0 && state.ocrSave && state.ocrCam && state.ocrFn &&
      state.qnnRow && state.modelPackBtn && state.modelPackStandalone && state.ggufBackupBtn &&
      state.routes.fr === 'parakeet';
  } catch (e) { console.log('ERR', e.message); }
  ws.close();
  process.exit(ok ? 0 : 1);
};
setTimeout(() => { console.log('TIMEOUT'); process.exit(1); }, 45000);
