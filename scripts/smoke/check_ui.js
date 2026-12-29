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
      brandLogo: document.querySelector('#brandLogo') && document.querySelector('#brandLogo').getAttribute('src'),
      aboutLogo: document.querySelector('#aboutLogo') && document.querySelector('#aboutLogo').getAttribute('src'),
      aboutBrand: document.querySelector('#aboutBrandName') && document.querySelector('#aboutBrandName').textContent,
      favicon: document.querySelector('#favicon') && document.querySelector('#favicon').getAttribute('href'),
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
      noHistory: !document.querySelector('#tab-history') && !document.querySelector('#historyList'),
      outViewChips: document.querySelectorAll('#outViewChips .chip[data-out-view]').length,
      docBilingual: document.querySelectorAll('#docExportModeChips .chip').length === 2 && !!document.querySelector('#btnDocExportDocx'),
      lanApiKey: !!document.querySelector('#lanApiKeyToggle') && !!document.querySelector('#lanKeyBox'),
      docPane: !!document.querySelector('#tab-doc #docPane'),
      ocrPane: !!document.querySelector('#tab-doc #ocrPane'),
      floatPane: !!document.querySelector('#tab-doc #floatPane'),
      floatTab: ((document.querySelector('#docSubTabs .sub-tab[data-subtab="float"]') || {}).textContent || '').includes('悬浮翻译'),
      floatLangCard: !!document.querySelector('#tab-doc #ocrLangCard #ocrSourceLang') && !!document.querySelector('#tab-doc #ocrLangCard #ocrTargetLang'),
      docSubTabs: document.querySelectorAll('#docSubTabs .sub-tab').length,
      ocrCard: !!document.querySelector('#ocrBadge') && !!document.querySelector('#btnOcrDownload'),
      ocrLangs: document.querySelectorAll('#ocrSourceLang option').length,
      ocrSave: !!document.querySelector('#btnOcrSaveTxt') && !!document.querySelector('#btnOcrSaveMd') && !!document.querySelector('#btnOcrSaveDocx'),
      ocrCam: !!document.querySelector('#btnOcrCamera') && typeof Android.captureOcrImage === 'function',
      floatCard: !!document.querySelector('#tab-doc #floatPane #floatTranslateCard') && !!document.querySelector('#floatTranslateSwitch') && !document.querySelector('#tab-doc #ocrPane #floatTranslateCard'),
      floatTheme: document.querySelectorAll('#tab-doc #floatPane #floatBgChips .chip[data-float-bg]').length === 2,
      lanFirst: document.querySelector('#tab-settings > .card') === document.querySelector('#lanServerCard'),
      appearanceSecond: document.querySelectorAll('#tab-settings > .card')[1] === document.querySelector('#themeChips').closest('.card'),
      floatFn: typeof onFloatSwitchToggle === 'function' && typeof onFloatBgSelect === 'function' && typeof refreshFloatStatus === 'function' && typeof Android.setFloatingTranslateEnabled === 'function' && typeof Android.getFloatingTranslateStatus === 'function' && typeof Android.setFloatingTranslateConfig === 'function' && typeof Android.setFloatingTranslateBgTheme === 'function',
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
      /^brand-mark-(h|v)\.svg$/.test(state.brandLogo || '') && state.aboutLogo === state.brandLogo &&
      state.favicon === state.brandLogo && state.aboutBrand && state.aboutBrand.includes(state.brand === 'VoxTrans' ? 'VoxTrans' : 'HyTrans') &&
      state.docOcrTab && state.docOcrNav && state.docOcrNavLabel.includes('OCR') && state.ocrNavGone &&
      state.navCount === 5 && state.noHistory && state.outViewChips === 2 && state.docBilingual && state.lanApiKey && state.docPane && state.ocrPane && state.floatPane && state.docSubTabs === 3 &&
      state.floatTab && state.floatLangCard &&
      state.ocrCard && state.ocrLangs > 0 && state.ocrSave && state.ocrCam && state.ocrFn &&
      state.floatCard && state.floatTheme && state.floatFn && state.lanFirst && state.appearanceSecond &&
      state.qnnRow && state.modelPackBtn && state.modelPackStandalone && state.ggufBackupBtn &&
      state.routes.fr === 'parakeet';
  } catch (e) { console.log('ERR', e.message); }
  ws.close();
  process.exit(ok ? 0 : 1);
};
setTimeout(() => { console.log('TIMEOUT'); process.exit(1); }, 45000);
