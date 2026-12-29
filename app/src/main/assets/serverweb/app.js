'use strict';
// 局域网翻译 WebUI（由原生 LanServerService 以静态资源提供，也可用浏览器访问本机地址）。
// 默认免鉴权；开启 API Key 访问保护后，通过 Authorization: Bearer 访问 /v1/*。
// 翻译请求按 SSE 事件 start/delta/done/error 渲染，本机占用/排队导致的 503/429 自动重试。
(function () {
  const $ = (id) => document.getElementById(id);
  const LS_KEY = 'hytrans.lan.key';
  const STYLE_LABELS = { general: '通用', legal: '法律合同', business: '商务公文', casual: '日常口语', academic: '学术论文' };
  const MAX_AUTO_RETRY = 2;

  let caps = { maxTextChars: 4000, maxBatch: 8, sourceAuto: false, stream: true, style: false, glossary: false, maxGlossary: 0, styles: [] };
  let languages = [];
  let modelId = '';
  let variant = 'hymt';
  let apiKey = '';
  let authRequired = false;
  let modelsReady = false;
  let abortCtrl = null;
  let translating = false;
  let healthTimer = null;

  function show(el, on) { if (el) el.classList.toggle('hidden', !on); }
  function errText(e) { return (e && e.message) ? e.message : String(e || '请求失败'); }

  // ---------------- API 访问 ----------------
  function authHeaders(extra) {
    const h = Object.assign({}, extra || {});
    if (apiKey) h.Authorization = 'Bearer ' + apiKey;
    return h;
  }

  function makeApiError(body, status, retryAfterSec, fallbackMsg) {
    const eo = body && body.error ? body.error : {};
    const e = new Error(eo.message || fallbackMsg || ('请求失败（HTTP ' + status + '）'));
    e.status = status;
    e.code = eo.code || '';
    e.retryable = eo.retryable !== undefined ? !!eo.retryable : (status === 429 || status === 503 || status === 504);
    e.retryAfterMs = Number(eo.retryAfterMs) || (retryAfterSec > 0 ? retryAfterSec * 1000 : (status === 429 ? 2000 : 1200));
    return e;
  }

  async function apiFetch(path, opts) {
    const o = Object.assign({}, opts || {});
    o.headers = authHeaders(o.headers || {});
    const resp = await fetch(path, o);
    if (!resp.ok) {
      let j = null;
      try { j = await resp.json(); } catch (e2) {}
      const ra = parseInt(resp.headers.get('Retry-After') || '0', 10);
      throw makeApiError(j, resp.status, isNaN(ra) ? 0 : ra);
    }
    return resp;
  }

  // ---------------- 状态与模型 ----------------
  function setPill(state, text) {
    const pill = $('statusPill');
    if (!pill) return;
    pill.classList.remove('ok', 'warn', 'bad', 'busy');
    if (state) pill.classList.add(state);
    $('statusText').textContent = text;
  }

  function applyHealth(j) {
    authRequired = !!j.authRequired;
    let state = 'ok', text = '模型就绪';
    if (authRequired && !apiKey) { state = 'warn'; text = '需要 API Key'; }
    else if (!j.ready) { state = 'warn'; text = '模型未就绪'; }
    else if (j.localBusy) { state = 'warn'; text = '本机占用中'; }
    else if ((j.queue || 0) > 0 || (j.active || 0) > 0) { state = 'busy'; text = '排队 ' + (j.queue || 0) + ' · 处理中'; }
    setPill(state, text);
  }

  async function refreshHealth() {
    try {
      const r = await fetch('/health', { cache: 'no-store' });
      if (!r.ok) throw new Error('HTTP ' + r.status);
      const j = await r.json();
      applyHealth(j);
      return j;
    } catch (e) {
      setPill('bad', '无法连接服务');
      throw e;
    }
  }

  async function loadModels() {
    const resp = await apiFetch('/v1/models');
    const data = await resp.json();
    const model = data.data && data.data[0] ? data.data[0] : { id: 'model' };
    modelId = model.id || '';
    variant = data.variant === 'voxnexus' ? 'voxnexus' : 'hymt';
    caps = Object.assign({
      maxTextChars: 4000, maxBatch: 8, sourceAuto: false, stream: true,
      style: false, glossary: false, maxGlossary: 0, styles: []
    }, data.capabilities || {});
    languages = Array.isArray(data.languages) ? data.languages : [];
    document.body.classList.toggle('vox', variant === 'voxnexus');
    const themeMeta = document.querySelector('meta[name="theme-color"]');
    if (themeMeta) themeMeta.setAttribute('content', variant === 'voxnexus' ? '#20527A' : '#0F7060');
    const title = variant === 'voxnexus' ? 'VoxTrans' : 'HyTrans';
    document.title = title + ' 局域网翻译';
    $('pageTitle').textContent = title + ' 局域网翻译';
    $('pageSub').textContent = '模型 ' + model.id + ' · ' + languages.length + ' 种目标语言';
    $('footInfo').textContent = title + ' 离线翻译 · 文本仅经局域网传到本机模型 · 不支持在线服务';
    modelsReady = true;
    fillLanguages();
    configureOptions();
    updateCharCount();
    updateCopyState();
    updateApiDocs();
    setBusyUI();
  }

  function fillLanguages() {
    const src = $('srcLang');
    const tgt = $('tgtLang');
    const prevSrc = src.value;
    const prevTgt = tgt.value;
    src.innerHTML = '';
    tgt.innerHTML = '';
    if (caps.sourceAuto) {
      const o = document.createElement('option');
      o.value = 'auto';
      o.textContent = '自动识别';
      src.appendChild(o);
    }
    for (const l of languages) {
      const o1 = document.createElement('option');
      o1.value = l.code; o1.textContent = l.name; src.appendChild(o1);
      const o2 = document.createElement('option');
      o2.value = l.code; o2.textContent = l.name; tgt.appendChild(o2);
    }
    const has = (c) => languages.some(l => l.code === c);
    if (caps.sourceAuto) src.value = 'auto';
    else if (prevSrc && has(prevSrc) && prevSrc !== 'auto') src.value = prevSrc;
    else if (has('zh-CN')) src.value = 'zh-CN';
    else if (languages.length) src.value = languages[0].code;
    if (prevTgt && has(prevTgt) && prevTgt !== src.value) tgt.value = prevTgt;
    else if (has('en') && src.value !== 'en') tgt.value = 'en';
    else if (languages.length > 1) tgt.value = languages.find(l => l.code !== src.value)?.code || languages[0].code;
    else if (languages.length) tgt.value = languages[0].code;
  }

  function hasStyleCap() {
    return !!(caps.style || (Array.isArray(caps.styles) && caps.styles.length > 0));
  }
  function hasGlossaryCap() {
    return !!(caps.glossary && (caps.maxGlossary === undefined || caps.maxGlossary > 0));
  }

  function configureOptions() {
    const adv = $('advOpts'), styleRow = $('styleRow'), glossaryRow = $('glossaryRow');
    const styleOk = hasStyleCap();
    const glossaryOk = hasGlossaryCap();
    show(adv, styleOk || glossaryOk);
    show(styleRow, styleOk);
    show(glossaryRow, glossaryOk);
    if (styleOk) {
      const sel = $('styleSel');
      const list = (Array.isArray(caps.styles) && caps.styles.length) ? caps.styles : ['general', 'legal', 'business', 'casual', 'academic'];
      sel.innerHTML = list.map(s => `<option value="${s}">${STYLE_LABELS[s] || s}</option>`).join('');
      sel.value = 'general';
    }
    if (glossaryOk) {
      const max = caps.maxGlossary || 40;
      $('glossaryText').placeholder = `每行一条：原文=译文（最多 ${max} 条）`;
    }
  }

  function updateCharCount() {
    const n = ($('inputText').value || '').length;
    const max = caps.maxTextChars || 4000;
    $('charCount').textContent = n + ' / ' + max;
    $('charCount').style.color = n > max ? 'var(--danger)' : '';
  }

  function setError(msg) {
    const el = $('errorMsg');
    el.textContent = msg || '';
    show(el, !!msg);
  }
  function setNotice(msg) {
    const el = $('noticeMsg');
    el.textContent = msg || '';
    show(el, !!msg);
  }

  function updateCopyState() {
    const btn = $('btnCopy');
    if (btn) btn.disabled = !(($('outputText').textContent || '').trim());
  }

  function setBusyUI() {
    const bt = $('btnTranslate');
    bt.disabled = translating || !modelsReady;
    bt.textContent = translating ? '翻译中…' : '翻译';
    show($('btnStop'), translating);
    if (!translating) $('outputText').classList.remove('streaming');
  }

  async function copyText(text) {
    if (!text) return false;
    try {
      if (navigator.clipboard && window.isSecureContext) {
        await navigator.clipboard.writeText(text);
        return true;
      }
    } catch (e) {}
    try {
      const ta = document.createElement('textarea');
      ta.value = text;
      ta.style.position = 'fixed'; ta.style.opacity = '0';
      document.body.appendChild(ta);
      ta.select();
      const ok = document.execCommand('copy');
      document.body.removeChild(ta);
      return ok;
    } catch (e) { return false; }
  }

  async function copyOutput() {
    const text = $('outputText').textContent || '';
    if (!text) return;
    const ok = await copyText(text);
    const btn = $('btnCopy');
    btn.textContent = ok ? '已复制' : '复制失败';
    setTimeout(() => { btn.textContent = '复制'; }, 1200);
  }

  // ---------------- 翻译选项 ----------------
  function parseGlossary() {
    if (!hasGlossaryCap()) return [];
    const raw = ($('glossaryText').value || '').replace(/\r/g, '');
    const lines = raw.split('\n').map(s => s.trim()).filter(Boolean);
    if (!lines.length) return [];
    const max = caps.maxGlossary || 40;
    if (lines.length > max) throw new Error('术语表最多 ' + max + ' 条');
    const out = [];
    for (let i = 0; i < lines.length; i++) {
      const line = lines[i];
      let idx = line.indexOf('=>');
      let sepLen = 2;
      if (idx < 0) { idx = line.indexOf('='); sepLen = 1; }
      if (idx < 0) { idx = line.indexOf('\t'); sepLen = 1; }
      if (idx <= 0) throw new Error(`术语表第 ${i + 1} 行格式错误：请写成 原文=译文`);
      const src = line.slice(0, idx).trim();
      const dst = line.slice(idx + sepLen).trim();
      if (!src || !dst) throw new Error(`术语表第 ${i + 1} 行格式错误：原文与译文都不能为空`);
      if (src.length > 64 || dst.length > 64) throw new Error(`术语表第 ${i + 1} 行过长（每项最多 64 字符）`);
      out.push({ src, dst });
    }
    return out;
  }

  function updateOutMeta() {
    const el = $('outMeta');
    if (!el) return;
    if (!modelId) { el.textContent = ''; return; }
    const s = $('srcLang').value, t = $('tgtLang').value;
    const nameOf = (c) => (languages.find(l => l.code === c) || {}).name || c;
    el.textContent = modelId + ' · ' + (s === 'auto' ? '自动识别' : nameOf(s)) + ' → ' + nameOf(t);
  }

  function sleep(ms, signal) {
    return new Promise((resolve, reject) => {
      const timer = setTimeout(resolve, ms);
      if (signal) {
        const onAbort = () => {
          clearTimeout(timer);
          const e = new Error('aborted');
          e.name = 'AbortError';
          reject(e);
        };
        if (signal.aborted) onAbort();
        else signal.addEventListener('abort', onAbort, { once: true });
      }
    });
  }

  // 读取 SSE 流；收到 error 事件时抛出带 code/retryable 错误，便于外层重试或提示。
  async function streamTranslate(body, signal, onDelta, onDone) {
    const resp = await apiFetch('/v1/translate', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
      signal: signal
    });
    if (!resp.body) throw new Error('当前浏览器不支持流式响应');
    const reader = resp.body.getReader();
    const decoder = new TextDecoder('utf-8');
    let buf = '';
    let gotDone = false;
    let streamErr = null;
    try {
      while (!gotDone && !streamErr) {
        const r = await reader.read();
        if (r.done) break;
        buf += decoder.decode(r.value, { stream: true });
        let idx;
        while ((idx = buf.indexOf('\n\n')) >= 0) {
          const raw = buf.slice(0, idx);
          buf = buf.slice(idx + 2);
          let eventName = '';
          let dataLine = '';
          for (const line of raw.split('\n')) {
            const l = line.replace(/\r$/, '');
            if (l.startsWith('event:')) eventName = l.slice(6).trim();
            else if (l.startsWith('data:')) dataLine += l.slice(5).trim();
          }
          if (!dataLine) continue;
          let obj;
          try { obj = JSON.parse(dataLine); } catch (e) { continue; }
          if (eventName === 'delta') {
            onDelta(obj.text || '');
          } else if (eventName === 'done') {
            gotDone = true;
            onDone(obj.translation);
          } else if (eventName === 'error') {
            const er = obj.error || {};
            const e = new Error(er.message || '翻译失败');
            e.code = er.code || '';
            e.status = er.retryable ? 503 : 502;
            e.retryable = !!er.retryable;
            e.retryAfterMs = Number(obj.retryAfterMs) || 1200;
            streamErr = e;
            break;
          }
        }
      }
    } catch (e) {
      if (e && e.name === 'AbortError') throw e;
      if (streamErr) throw streamErr;
      const err = new Error('连接中断：' + errText(e));
      err.retryable = true;
      err.retryAfterMs = 900;
      throw err;
    } finally {
      try { reader.releaseLock(); } catch (e2) {}
    }
    if (streamErr) {
      try { await reader.cancel(); } catch (e2) {}
      throw streamErr;
    }
    if (!gotDone) {
      const err = new Error('连接中断，未收到完成事件');
      err.retryable = true;
      err.retryAfterMs = 900;
      throw err;
    }
  }

  function friendlyBusyMessage(err) {
    if (err && (err.code === 'preempted_by_local' || err.code === 'busy')) {
      return '本机正在执行其他翻译任务，已自动重试仍繁忙，请稍后再试。';
    }
    return errText(err);
  }

  // ---------------- 翻译主流程 ----------------
  async function translate() {
    if (translating) return;
    if (!modelsReady) { setError('服务尚未连接，请确认 App 已开启局域网翻译服务'); return; }
    const text = $('inputText').value || '';
    if (!text.trim()) { setError('请输入要翻译的文本'); return; }
    const max = caps.maxTextChars || 4000;
    if (text.length > max) { setError('文本过长，最多 ' + max + ' 字符'); return; }
    const src = $('srcLang').value;
    const tgt = $('tgtLang').value;
    if (!tgt) { setError('请选择目标语言'); return; }
    if (!caps.sourceAuto && src === tgt) { setError('源语言与目标语言不能相同'); return; }
    let glossary = [];
    try { glossary = parseGlossary(); } catch (e) { setError(errText(e)); return; }
    const body = { text: text, source: src, target: tgt, stream: true };
    if (hasStyleCap()) {
      const st = $('styleSel').value;
      if (st && st !== 'general') body.style = st;
    }
    if (glossary.length) body.glossary = glossary;

    setError('');
    setNotice('');
    const out = $('outputText');
    out.textContent = '';
    out.classList.remove('streaming');
    $('outStatus').textContent = '准备中…';
    updateCopyState();
    updateOutMeta();
    translating = true;
    abortCtrl = new AbortController();
    setBusyUI();
    const started = performance.now();
    let outputStarted = false;
    let finished = false;

    try {
      for (let attempt = 0; attempt <= MAX_AUTO_RETRY; attempt++) {
        try {
          await streamTranslate(
            body,
            abortCtrl.signal,
            (piece) => {
              if (!piece) return;
              if (!outputStarted) {
                outputStarted = true;
                out.classList.add('streaming');
                $('outStatus').textContent = '生成中…';
              }
              out.textContent += piece;
              updateCopyState();
            },
            (finalText) => {
              outputStarted = true;
              if (typeof finalText === 'string') out.textContent = finalText;
              updateCopyState();
            }
          );
          const sec = ((performance.now() - started) / 1000).toFixed(1);
          $('outStatus').textContent = '完成 · ' + sec + 's';
          setNotice('');
          finished = true;
          break;
        } catch (e) {
          if (e && e.name === 'AbortError') {
            $('outStatus').textContent = outputStarted ? '已停止 · 保留已输出内容' : '已停止';
            finished = true;
            break;
          }
          if (e && e.status === 401) {
            $('outStatus').textContent = '需要重新验证';
            await requireAuth('API Key 无效或已更换，请重新输入');
            finished = true;
            break;
          }
          if (e && e.retryable && !outputStarted && attempt < MAX_AUTO_RETRY) {
            const wait = Math.max(500, e.retryAfterMs || 1200);
            setNotice(`本机正在翻译或排队中，${(wait / 1000).toFixed(1)}s 后自动重试（${attempt + 1}/${MAX_AUTO_RETRY}）…`);
            $('outStatus').textContent = '等待重试…';
            await sleep(wait, abortCtrl.signal);
            setNotice('');
            out.textContent = '';
            $('outStatus').textContent = '重试中…';
            continue;
          }
          if (e && (e.retryable || e.code === 'preempted_by_local' || e.code === 'busy')) {
            setError(friendlyBusyMessage(e));
          } else {
            setError(errText(e));
          }
          $('outStatus').textContent = outputStarted ? '已中断' : '翻译失败';
          finished = true;
          break;
        }
      }
    } catch (e) {
      if (!(e && e.name === 'AbortError')) setError(errText(e));
      $('outStatus').textContent = outputStarted ? '已停止 · 保留已输出内容' : '已停止';
    } finally {
      out.classList.remove('streaming');
      translating = false;
      abortCtrl = null;
      setBusyUI();
      updateCopyState();
      updateOutMeta();
    }
  }

  // ---------------- API Key 验证 ----------------
  async function requireAuth(msg) {
    modelsReady = false;
    apiKey = '';
    try { localStorage.removeItem(LS_KEY); } catch (e) {}
    show($('authCard'), true);
    const ae = $('authErr');
    ae.textContent = msg || '';
    show(ae, !!msg);
    setBusyUI();
    setTimeout(() => { try { $('authKey').focus(); } catch (e) {} }, 60);
  }

  async function onAuthSubmit(ev) {
    ev.preventDefault();
    const val = ($('authKey').value || '').trim();
    if (!val) {
      $('authErr').textContent = '请输入 API Key';
      show($('authErr'), true);
      return;
    }
    apiKey = val;
    try { localStorage.setItem(LS_KEY, apiKey); } catch (e) {}
    $('authKey').value = '';
    show($('authErr'), false);
    await connect();
    if (modelsReady) {
      show($('authCard'), false);
      $('inputText').focus();
    }
  }

  // ---------------- API 文档示例 ----------------
  function updateApiDocs() {
    const base = location.origin + '/v1';
    const has = (c) => languages.some(l => l.code === c);
    const srcEx = caps.sourceAuto ? 'auto' : (has('zh-CN') ? 'zh-CN' : ((languages[0] && languages[0].code) || 'zh-CN'));
    const tgtEx = has('en') ? 'en' : ((languages.find(l => l.code !== srcEx) || languages[0] || {}).code || 'en');
    const authLine = (authRequired || apiKey) ? '\n  -H "Authorization: Bearer <YOUR_API_KEY>"' : '';
    const ct = $('curlTranslate');
    if (ct) ct.textContent =
      `curl -s "${base}/translate" \\\n  -H "Content-Type: application/json"${authLine} \\\n` +
      `  -d '{"text":"你好，世界","source":"${srcEx}","target":"${tgtEx}","stream":false}'`;
    const cc = $('curlChat');
    if (cc) cc.textContent =
      `curl -s "${base}/chat/completions" \\\n  -H "Content-Type: application/json"${authLine} \\\n` +
      `  -d '{"model":"${modelId || 'voxnexus-mt'}","messages":[{"role":"system","content":"Translate to English"},{"role":"user","content":"你好，世界"}]}'`;
    const note = $('chatApiNote');
    if (note) {
      note.textContent = (versionIsVox() || caps.chatWrapper)
        ? 'VoxTrans 的 chat/completions 是翻译包装：提取 messages 中的 user 文本，按 system 指令（如 Translate to English）或非标准 target / source 字段确定语言，返回 OpenAI 兼容响应；仅用于翻译，不支持工具调用和多轮对话。'
        : 'HyTrans 的 chat/completions 直通本机模型生成，可用于对话或翻译；model 仅支持 ' + (modelId || 'hy-mt3') + '。错误对象与非流式/流式响应格式见 /openapi.json。';
    }
  }
  function versionIsVox() { return variant === 'voxnexus'; }

  // ---------------- 连接与启动 ----------------
  async function connect() {
    try {
      await refreshHealth();
      if (authRequired && !apiKey) {
        show($('authCard'), true);
        show($('authErr'), false);
        setBusyUI();
        return;
      }
      await loadModels();
      show($('authCard'), false);
      setError('');
      if (translating) setNotice('');
    } catch (e) {
      modelsReady = false;
      setBusyUI();
      if (e && e.status === 401) {
        await requireAuth('API Key 无效或已更换，请重新输入');
      } else {
        setError('无法连接翻译服务：' + errText(e) + '（请确认 App 中已开启局域网翻译服务，且与本机在同一 Wi-Fi/热点）');
        setPill('bad', '无法连接服务');
      }
    }
  }

  function consumeHashKey() {
    try { apiKey = localStorage.getItem(LS_KEY) || ''; } catch (e) { apiKey = ''; }
    const h = location.hash || '';
    if (h.startsWith('#key=')) {
      try { apiKey = decodeURIComponent(h.slice(5)); } catch (e) {}
      try { localStorage.setItem(LS_KEY, apiKey); } catch (e) {}
      try { history.replaceState(null, '', location.pathname + location.search); } catch (e) {}
    }
  }

  async function boot() {
    consumeHashKey();
    $('btnTranslate').addEventListener('click', translate);
    $('btnStop').addEventListener('click', () => { if (abortCtrl) abortCtrl.abort(); });
    $('btnClear').addEventListener('click', () => {
      $('inputText').value = '';
      $('outputText').textContent = '';
      $('outStatus').textContent = '';
      $('outMeta').textContent = '';
      setError('');
      setNotice('');
      updateCharCount();
      updateCopyState();
      $('inputText').focus();
    });
    $('btnCopy').addEventListener('click', copyOutput);
    $('inputText').addEventListener('input', updateCharCount);
    $('inputText').addEventListener('keydown', (e) => {
      if ((e.ctrlKey || e.metaKey) && e.key === 'Enter') { e.preventDefault(); translate(); }
    });
    $('btnSwap').addEventListener('click', () => {
      const s = $('srcLang').value;
      const t = $('tgtLang').value;
      const out = $('outputText').textContent;
      if (s !== 'auto' && t) {
        $('srcLang').value = t;
        $('tgtLang').value = s;
      }
      if (out) {
        $('inputText').value = out;
        $('outputText').textContent = '';
        $('outStatus').textContent = '';
        updateCharCount();
        updateCopyState();
      }
      updateOutMeta();
    });
    $('authForm').addEventListener('submit', onAuthSubmit);
    document.querySelectorAll('[data-copy-api]').forEach(btn => {
      btn.addEventListener('click', async () => {
        const el = $(btn.dataset.copyApi);
        const ok = await copyText(el ? el.textContent : '');
        const old = btn.textContent;
        btn.textContent = ok ? '已复制' : '复制失败';
        setTimeout(() => { btn.textContent = old; }, 1200);
      });
    });
    await connect();
    refreshHealth().catch(() => {});
    healthTimer = setInterval(() => {
      if (document.hidden) return;
      refreshHealth().then(j => {
        if (j.authRequired && !apiKey && !modelsReady) show($('authCard'), true);
      }).catch(() => {});
    }, 4000);
    updateOutMeta();
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot);
  else boot();
})();