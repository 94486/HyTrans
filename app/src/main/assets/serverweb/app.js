'use strict';
// 局域网翻译 WebUI（由原生 LanServerService 以静态资源提供，也可用浏览器直接访问本机地址）。
// 服务免鉴权：打开页面直接加载 /v1/models，失败时提示确认 App 已开启局域网翻译服务。
// 翻译请求按 SSE 事件 delta/done/error 渲染。
(function () {
  const $ = (id) => document.getElementById(id);
  let caps = { maxTextChars: 4000, maxBatch: 8, sourceAuto: false, stream: true };
  let languages = [];
  let abortCtrl = null;
  let translating = false;

  function show(el, on) { el.classList.toggle('hidden', !on); }
  function errText(e) { return (e && e.message) ? e.message : String(e || '请求失败'); }

  async function api(path, opts) {
    const resp = await fetch(path, opts || {});
    if (!resp.ok) {
      let msg = '请求失败（HTTP ' + resp.status + '）';
      try {
        const j = await resp.json();
        if (j && j.error && j.error.message) msg = j.error.message;
      } catch (e2) {}
      const e = new Error(msg);
      e.status = resp.status;
      throw e;
    }
    return resp;
  }

  async function loadModels() {
    const resp = await api('/v1/models');
    const data = await resp.json();
    const model = data.data && data.data[0] ? data.data[0] : { id: 'model' };
    caps = Object.assign({ maxTextChars: 4000, maxBatch: 8, sourceAuto: false, stream: true }, data.capabilities || {});
    languages = Array.isArray(data.languages) ? data.languages : [];
    const variant = data.variant === 'voxnexus' ? 'VoxTrans' : 'HyTrans';
    $('pageTitle').textContent = variant + ' 局域网翻译';
    $('pageSub').textContent = '模型 ' + model.id + ' · ' + languages.length + ' 种目标语言';
    $('footInfo').textContent = variant + ' 离线翻译 · 文本仅经局域网传到本机模型';
    fillLanguages();
    updateCharCount();
    updateCopyState();
  }

  function fillLanguages() {
    const src = $('srcLang');
    const tgt = $('tgtLang');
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
    if (caps.sourceAuto) {
      src.value = 'auto';
    } else if (has('zh-CN')) {
      src.value = 'zh-CN';
    } else if (languages.length) {
      src.value = languages[0].code;
    }
    if (has('en')) tgt.value = 'en';
    else if (languages.length > 1) tgt.value = languages[1].code;
    else if (languages.length) tgt.value = languages[0].code;
  }

  function updateCharCount() {
    const n = ($('inputText').value || '').length;
    const max = caps.maxTextChars || 4000;
    $('charCount').textContent = n + ' / ' + max;
    $('charCount').style.color = n > max ? '#b91c1c' : '';
  }

  function setError(msg) {
    const el = $('errorMsg');
    el.textContent = msg || '';
    show(el, !!msg);
  }

  function updateCopyState() {
    const btn = $('btnCopy');
    if (btn) btn.disabled = !(($('outputText').textContent || '').trim());
  }

  async function copyOutput() {
    const text = $('outputText').textContent || '';
    if (!text) return;
    let ok = false;
    try {
      if (navigator.clipboard && window.isSecureContext) {
        await navigator.clipboard.writeText(text);
        ok = true;
      }
    } catch (e) {}
    if (!ok) {
      try {
        const ta = document.createElement('textarea');
        ta.value = text;
        ta.style.position = 'fixed'; ta.style.opacity = '0';
        document.body.appendChild(ta);
        ta.select();
        ok = document.execCommand('copy');
        document.body.removeChild(ta);
      } catch (e) {}
    }
    const btn = $('btnCopy');
    btn.textContent = ok ? '已复制' : '复制失败';
    setTimeout(() => { btn.textContent = '复制'; }, 1200);
  }

  async function translate() {
    if (translating) return;
    const text = $('inputText').value || '';
    if (!text.trim()) { setError('请输入要翻译的文本'); return; }
    const max = caps.maxTextChars || 4000;
    if (text.length > max) { setError('文本过长，最多 ' + max + ' 字符'); return; }
    const src = $('srcLang').value;
    const tgt = $('tgtLang').value;
    if (!tgt) { setError('请选择目标语言'); return; }
    if (!caps.sourceAuto && src === tgt) { setError('源语言与目标语言不能相同'); return; }
    setError('');
    $('outputText').textContent = '';
    translating = true;
    abortCtrl = new AbortController();
    $('btnTranslate').disabled = true;
    $('btnTranslate').textContent = '翻译中…';
    show($('btnStop'), true);
    updateCopyState();
    try {
      // source 为 "auto"（HyTrans）时由网关自动识别，其余为显式语种代码
      const body = { text: text, source: src, target: tgt, stream: true };
      const resp = await api('/v1/translate', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
        signal: abortCtrl.signal
      });
      if (!resp.body) throw new Error('当前浏览器不支持流式响应');
      const reader = resp.body.getReader();
      const decoder = new TextDecoder('utf-8');
      let buf = '';
      let eventName = '';
      let done = false;
      while (!done) {
        const r = await reader.read();
        if (r.done) break;
        buf += decoder.decode(r.value, { stream: true });
        let idx;
        while ((idx = buf.indexOf('\n\n')) >= 0) {
          const raw = buf.slice(0, idx);
          buf = buf.slice(idx + 2);
          const lines = raw.split('\n');
          let dataLine = '';
          for (const line of lines) {
            if (line.startsWith('event:')) eventName = line.slice(6).trim();
            else if (line.startsWith('data:')) dataLine += line.slice(5).trim();
          }
          if (!dataLine) continue;
          let obj;
          try { obj = JSON.parse(dataLine); } catch (e) { continue; }
          if (eventName === 'delta') {
            $('outputText').textContent += obj.text || '';
            updateCopyState();
          } else if (eventName === 'done') {
            if (obj.translation !== undefined) $('outputText').textContent = obj.translation;
            updateCopyState();
            done = true;
          } else if (eventName === 'error') {
            const m = obj.error && obj.error.message ? obj.error.message : '翻译失败';
            setError(m);
            done = true;
          }
        }
      }
    } catch (e) {
      if (e && e.name === 'AbortError') {
        // 用户停止：保留已输出内容
      } else {
        setError(errText(e));
      }
    } finally {
      translating = false;
      abortCtrl = null;
      $('btnTranslate').disabled = false;
      $('btnTranslate').textContent = '翻译';
      show($('btnStop'), false);
      updateCopyState();
    }
  }

  async function connect() {
    try {
      await loadModels();
      setError('');
    } catch (e) {
      setError('无法连接翻译服务：' + errText(e) + '（请确认 App 中已开启局域网翻译服务，且与本机在同一 Wi-Fi/热点）');
    }
  }

  async function boot() {
    $('btnTranslate').addEventListener('click', translate);
    $('btnStop').addEventListener('click', () => { if (abortCtrl) abortCtrl.abort(); });
    $('btnClear').addEventListener('click', () => {
      $('inputText').value = '';
      $('outputText').textContent = '';
      setError('');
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
        updateCharCount();
        updateCopyState();
      }
    });
    await connect();
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot);
  else boot();
})();
