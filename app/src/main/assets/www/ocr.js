/* OCR 模块（PP-OCRv6 small）：状态、识别、翻译、导出逻辑，依赖 app.js 中的公共工具函数。 */
let ocrStatus = { ready: false, loaded: false, size: 0 };
let ocrTaskBusy = false;
let ocrPicking = false;
let ocrTranslating = false;
let ocrTranslateAbort = null;
let ocrResult = { name: '', source: '', translation: '' };

/* ================= OCR（PP-OCRv6 small） ================= */
function refreshOcrStatus() {
  if (!window.Android || typeof Android.getOcrStatus !== 'function') return;
  try {
    const raw = Android.getOcrStatus();
    if (raw) {
      ocrStatus = { ...ocrStatus, ...JSON.parse(raw) };
      renderOcrUI();
    }
  } catch (e) { /* ignore */ }
}
function renderOcrUI() {
  const badge = $('#ocrBadge');
  const detail = $('#ocrDetail');
  const ready = !!ocrStatus.ready;
  if (badge) {
    badge.dataset.state = ready ? 'ready' : 'stopped';
    badge.textContent = ready ? (ocrStatus.loaded ? '已加载' : '已就绪') : '未就绪';
  }
  if (detail) {
    detail.textContent = `PP-OCRv6 small · ${ready && ocrStatus.size ? fmtSize(ocrStatus.size) : '约 30 MB'} · 中英等 50 语言`;
  }
  const dl = $('#btnOcrDownload'), im = $('#btnOcrImport');
  if (dl) {
    dl.disabled = ocrTaskBusy;
    dl.textContent = ocrTaskBusy ? '处理中…' : (ready ? '重新下载' : '下载 OCR 模型');
  }
  if (im) im.disabled = ocrTaskBusy;
  const pick = $('#btnOcrPick');
  if (pick) pick.disabled = ocrPicking;
  const cam = $('#btnOcrCamera');
  if (cam) cam.disabled = ocrPicking;
  const tr = $('#btnOcrTranslate');
  if (tr) tr.disabled = ocrTranslating;
  const stop = $('#btnOcrStop');
  if (stop) stop.hidden = !ocrTranslating;
}
function updateOcrProgress(e) {
  ocrTaskBusy = true;
  renderOcrUI();
  const wrap = $('#ocrModelProgressWrap');
  const bar = $('#ocrModelProgressBar');
  const txt = $('#ocrModelProgressText');
  if (!wrap) return;
  wrap.hidden = false;
  const pct = e.progress >= 0 ? e.progress : 0;
  if (bar) bar.style.width = Math.max(0, Math.min(100, pct)) + '%';
  if (txt) txt.textContent = transferProgressText(e, 'ocr', 'OCR 模型');
}
function hideOcrModelProgress() {
  const wrap = $('#ocrModelProgressWrap');
  if (wrap) wrap.hidden = true;
}
function setOcrPageProgress(show, text) {
  const wrap = $('#ocrProgressWrap');
  const bar = $('#ocrProgressBar');
  const txt = $('#ocrProgressText');
  if (!wrap) return;
  wrap.hidden = !show;
  if (bar) bar.style.width = show ? '100%' : '0%';
  if (txt) txt.textContent = text || '';
}
function handleOcrResult(e) {
  ocrPicking = false;
  setOcrPageProgress(false, '');
  const preview = $('#ocrPreview');
  if (preview && e.preview) {
    preview.src = e.preview;
    const pw = $('#ocrPreviewWrap');
    if (pw) pw.hidden = false;
  }
  const name = e.name || '图片';
  const fn = $('#ocrFileName');
  if (fn) fn.textContent = name;
  const conf = e.avgConfidence ? Math.round(e.avgConfidence * 100) : 0;
  const sec = ((e.elapsedMs || 0) / 1000).toFixed(1);
  const meta = $('#ocrMeta');
  if (meta) meta.textContent = `${e.lineCount || 0} 行 · 置信度 ${conf}% · ${sec}s`;
  const src = e.text || '';
  const ta = $('#ocrSourceText');
  if (ta) ta.value = src;
  const sc = $('#ocrSourceCard');
  const rc = $('#ocrResultCard');
  const ot = $('#ocrOutputText');
  if (rc) rc.hidden = true;
  if (ot) ot.textContent = '';
  const sm = $('#ocrSourceMeta');
  if (sm) sm.textContent = `${e.width || 0}×${e.height || 0}`;
  ocrResult = { name: name, source: src, translation: '' };
  refreshOcrStatus();
  if (!src.trim()) {
    if (sc) sc.hidden = true;
    renderOcrUI();
    toast('未识别到文字，请靠近清晰文字重试或换一张图片', 3200);
    return;
  }
  if (sc) sc.hidden = false;
  renderOcrUI();
  // 用户已离开 OCR 页时不再自动启动翻译，避免后台空跑并占用 ocrTranslateAbort
  if (typeof isOcrViewActive === 'function' && !isOcrViewActive()) return;
  doOcrTranslate();
}
function handleOcrError(msg) {
  ocrPicking = false;
  setOcrPageProgress(false, '');
  const m = msg || 'OCR 处理失败';
  const meta = $('#ocrMeta');
  if (meta) meta.textContent = '识别失败';
  toast(m, 3600);
}
async function doOcrTranslate() {
  if (ocrTranslating) return;
  const ta = $('#ocrSourceText');
  const source = (ta ? ta.value : '').trim();
  if (!source) { toast('没有可翻译的文字'); return; }
  const srcEl = $('#ocrSourceLang'), tgtEl = $('#ocrTargetLang');
  const srcCode = srcEl ? srcEl.value : settings.source;
  const tgtCode = tgtEl ? tgtEl.value : settings.target;
  try {
    await ensureEngineReady();
  } catch (e) {
    toast(e.message || '引擎尚未就绪');
    return;
  }
  if (ocrTranslating) return;
  if (typeof isOcrViewActive === 'function' && !isOcrViewActive()) return;
  const abort = new AbortController();
  ocrTranslateAbort = abort;
  ocrTranslating = true;
  ocrResult.source = source;
  ocrResult.translation = '';
  const card = $('#ocrResultCard');
  if (card) card.hidden = false;
  const outText = $('#ocrOutputText');
  const outMeta = $('#ocrOutputMeta');
  if (outText) { outText.textContent = ''; outText.classList.add('streaming'); resetFollowScroll(outText); }
  if (outMeta) outMeta.textContent = '生成中…';
  renderOcrUI();
  const started = performance.now();
  let current = '';
  try {
    const res = await translateText(source, {
      srcCode, tgtCode,
      signal: abort.signal,
      onDelta: (piece, full) => {
        current = full;
        if (outText) { outText.textContent = full; followScrollBottom(outText); }
        if (outMeta) outMeta.textContent = '生成中… ' + ((performance.now() - started) / 1000).toFixed(1) + 's';
      }
    });
    current = (res && res.text) || current;
    const elapsed = (performance.now() - started) / 1000;
    if (outText) outText.textContent = current || '（模型未返回内容）';
    if (outMeta) outMeta.textContent = metaLine(elapsed, current, res);
    ocrResult.translation = current;
    lastTranslatePerf = {
      sec: elapsed,
      tokS: res && res.timings && res.timings.predicted_per_second ? Number(res.timings.predicted_per_second) : null,
      outChars: current.length
    };
    renderEnginePerf();
    if (current.trim()) {
      addHistory({ mode: 'ocr', name: ocrResult.name, src: source, tgt: ocrTargetLangInfo().zh, out: current });
    }
  } catch (e) {
    if (e && e.name === 'AbortError') {
      if (outText) outText.textContent = current;
      if (outMeta) outMeta.textContent = '已停止';
    } else {
      const msg = (e && e.message) ? e.message : String(e);
      if (outText) outText.textContent = current || ('翻译失败：' + msg);
      if (outMeta) outMeta.textContent = '出错';
      toast(msg);
    }
  } finally {
    ocrTranslating = false;
    if (ocrTranslateAbort === abort) ocrTranslateAbort = null;
    if (outText) outText.classList.remove('streaming');
    renderOcrUI();
  }
}
function stopOcrTranslate() {
  if (ocrTranslateAbort) {
    try { ocrTranslateAbort.abort(); } catch (e) { /* ignore */ }
  }
}
function ocrExportBase() {
  const raw = ocrResult.name || 'ocr';
  const base = raw.replace(/\.[^.]+$/, '') || 'ocr';
  return base + '_译文';
}
function ocrCurrentTranslation() {
  const out = ocrResult.translation || (($('#ocrOutputText') || {}).textContent || '').trim();
  return out;
}
function ocrSaveText(format) {
  if (!window.Android) { toast('请在 App 中使用'); return; }
  const source = ocrResult.source || (($('#ocrSourceText') || {}).value || '').trim();
  const translation = ocrCurrentTranslation();
  if (!translation.trim()) { toast('还没有译文可保存'); return; }
  const base = ocrExportBase();
  if (format === 'docx') {
    if (typeof Android.exportOcrDocx !== 'function') { toast('当前版本不支持 DOCX 导出'); return; }
    Android.exportOcrDocx(base + '.docx', source, translation);
  } else if (format === 'md') {
    const md = `# OCR 翻译\n\n## 原文\n\n${source}\n\n## 译文\n\n${translation}\n`;
    Android.exportText(base + '.md', md);
  } else {
    const txt = `原文：\n${source}\n\n译文：\n${translation}\n`;
    Android.exportText(base + '.txt', txt);
  }
}

