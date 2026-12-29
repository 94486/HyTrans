'use strict';

// HyTrans / VoxTrans 前端逻辑（无框架、无构建链，纯原生 JS）。
// 分区导航：基础数据/状态/工具 → 主题/语言 → 页面切换 → 引擎与后端 → 模型管理 → 提示词/推理调用
// → 文本/文档翻译 → 历史/术语 → 对讲 → 原生事件 → 语音识别 → 局域网翻译服务 → 事件绑定 → 初始化。
// 与原生通信：调用 window.Android.*；原生主动推送统一进入 handleNativeEvent(e)。
// 双版本差异集中在 isVoxVariant() / applyVariantUI()；隐藏项由 CSS body.variant-voxnexus 控制。

/* ================= 基础数据 ================= */
const LANGUAGES = [
  { code: 'zh-CN', zh: '简体中文', tts: 'zh-CN' },
  { code: 'zh-TW', zh: '繁体中文', tts: 'zh-TW' },
  { code: 'yue', zh: '粤语', tts: 'zh-HK' },
  { code: 'en', zh: '英语', tts: 'en-US' },
  { code: 'ja', zh: '日语', tts: 'ja-JP' },
  { code: 'ko', zh: '韩语', tts: 'ko-KR' },
  { code: 'fr', zh: '法语', tts: 'fr-FR' },
  { code: 'de', zh: '德语', tts: 'de-DE' },
  { code: 'es', zh: '西班牙语', tts: 'es-ES' },
  { code: 'pt', zh: '葡萄牙语', tts: 'pt-BR' },
  { code: 'ru', zh: '俄语', tts: 'ru-RU' },
  { code: 'ar', zh: '阿拉伯语', tts: 'ar-SA' },
  { code: 'th', zh: '泰语', tts: 'th-TH' },
  { code: 'vi', zh: '越南语', tts: 'vi-VN' },
  { code: 'id', zh: '印度尼西亚语', tts: 'id-ID' },
  { code: 'ms', zh: '马来语', tts: 'ms-MY' },
  { code: 'tl', zh: '菲律宾语', tts: 'fil-PH' },
  { code: 'hi', zh: '印地语', tts: 'hi-IN' },
  { code: 'bn', zh: '孟加拉语', tts: 'bn-IN' },
  { code: 'ur', zh: '乌尔都语', tts: 'ur-PK' },
  { code: 'ta', zh: '泰米尔语', tts: 'ta-IN' },
  { code: 'te', zh: '泰卢固语', tts: 'te-IN' },
  { code: 'ml', zh: '马拉雅拉姆语', tts: 'ml-IN' },
  { code: 'mr', zh: '马拉地语', tts: 'mr-IN' },
  { code: 'gu', zh: '古吉拉特语', tts: 'gu-IN' },
  { code: 'pa', zh: '旁遮普语', tts: 'pa-IN' },
  { code: 'ne', zh: '尼泊尔语', tts: 'ne-NP' },
  { code: 'si', zh: '僧伽罗语', tts: 'si-LK' },
  { code: 'km', zh: '高棉语', tts: 'km-KH' },
  { code: 'lo', zh: '老挝语', tts: 'lo-LA' },
  { code: 'my', zh: '缅甸语', tts: 'my-MM' },
  { code: 'tr', zh: '土耳其语', tts: 'tr-TR' },
  { code: 'it', zh: '意大利语', tts: 'it-IT' },
  { code: 'nl', zh: '荷兰语', tts: 'nl-NL' },
  { code: 'pl', zh: '波兰语', tts: 'pl-PL' },
  { code: 'uk', zh: '乌克兰语', tts: 'uk-UA' },
  { code: 'cs', zh: '捷克语', tts: 'cs-CZ' },
  { code: 'sk', zh: '斯洛伐克语', tts: 'sk-SK' },
  { code: 'hu', zh: '匈牙利语', tts: 'hu-HU' },
  { code: 'ro', zh: '罗马尼亚语', tts: 'ro-RO' },
  { code: 'bg', zh: '保加利亚语', tts: 'bg-BG' },
  { code: 'el', zh: '希腊语', tts: 'el-GR' },
  { code: 'sv', zh: '瑞典语', tts: 'sv-SE' },
  { code: 'no', zh: '挪威语', tts: 'nb-NO' },
  { code: 'da', zh: '丹麦语', tts: 'da-DK' },
  { code: 'fi', zh: '芬兰语', tts: 'fi-FI' },
  { code: 'is', zh: '冰岛语', tts: 'is-IS' },
  { code: 'he', zh: '希伯来语', tts: 'he-IL' },
  { code: 'fa', zh: '波斯语', tts: 'fa-IR' },
  { code: 'ps', zh: '普什图语', tts: 'ps-AF' },
  { code: 'ku', zh: '库尔德语', tts: 'ku-TR' },
  { code: 'az', zh: '阿塞拜疆语', tts: 'az-AZ' },
  { code: 'kk', zh: '哈萨克语', tts: 'kk-KZ' },
  { code: 'uz', zh: '乌兹别克语', tts: 'uz-UZ' },
  { code: 'mn', zh: '蒙古语', tts: 'mn-MN' },
  { code: 'bo', zh: '藏语', tts: 'bo-CN' },
  { code: 'ug', zh: '维吾尔语', tts: 'ug-CN' },
  { code: 'sw', zh: '斯瓦希里语', tts: 'sw-KE' },
  { code: 'am', zh: '阿姆哈拉语', tts: 'am-ET' },
  { code: 'af', zh: '南非荷兰语', tts: 'af-ZA' },
  { code: 'ha', zh: '豪萨语', tts: 'ha-NG' },
  { code: 'yo', zh: '约鲁巴语', tts: 'yo-NG' },
  { code: 'zu', zh: '祖鲁语', tts: 'zu-ZA' },
  { code: 'sr', zh: '塞尔维亚语', tts: 'sr-RS' },
  { code: 'hr', zh: '克罗地亚语', tts: 'hr-HR' },
  { code: 'sl', zh: '斯洛文尼亚语', tts: 'sl-SI' },
  { code: 'lt', zh: '立陶宛语', tts: 'lt-LT' },
  { code: 'lv', zh: '拉脱维亚语', tts: 'lv-LV' },
  { code: 'et', zh: '爱沙尼亚语', tts: 'et-EE' },
  { code: 'be', zh: '白俄罗斯语', tts: 'be-BY' },
  { code: 'sq', zh: '阿尔巴尼亚语', tts: 'sq-AL' },
  { code: 'mk', zh: '马其顿语', tts: 'mk-MK' },
  { code: 'hy', zh: '亚美尼亚语', tts: 'hy-AM' },
  { code: 'ka', zh: '格鲁吉亚语', tts: 'ka-GE' },
  { code: 'mt', zh: '马耳他语', tts: 'mt-MT' },
  { code: 'ga', zh: '爱尔兰语', tts: 'ga-IE' },
  { code: 'cy', zh: '威尔士语', tts: 'cy-GB' },
  { code: 'lb', zh: '卢森堡语', tts: 'lb-LU' }
];

const STYLE_NAMES = { legal: '法律合同', business: '商务公文', casual: '日常口语', academic: '学术论文' };
const AUTO_GEN = { temperature: 0.7, topP: 0.6, topK: 20, repeatPenalty: 1.05, maxTokens: 2048 };
const DEFAULT_SETTINGS = {
  theme: 'auto', model: '', source: 'auto', target: 'en', style: 'general', customStyle: '',
  autoTranslateVoice: true, outView: 'translated',
  icLangA: 'zh-CN', icLangB: 'en', icAutoSpeak: true, engineBackend: 'auto', asrEngine: 'auto'
};
const VOX_CODE_MAP = { 'zh-CN': 'zh-Hans', 'zh-TW': 'zh-Hant', 'tl': 'fil' };
const VOX_SUPPORTED = new Set(['ar', 'bn', 'cs', 'de', 'en', 'es', 'fa', 'fr', 'gu', 'he', 'hi', 'id', 'it', 'ja', 'km', 'ko', 'mr', 'ms', 'my', 'nl', 'pl', 'pt', 'ru', 'ta', 'te', 'th', 'tr', 'uk', 'ur', 'vi', 'zh-CN', 'zh-TW', 'tl']);
function isVoxVariant() { return appVariant === 'voxnexus'; }
function languagesForVariant() {
  return isVoxVariant() ? LANGUAGES.filter(l => VOX_SUPPORTED.has(l.code)) : LANGUAGES;
}
function voxCode(code) { return VOX_CODE_MAP[code] || code; }
// VoxTrans 变体：替换品牌/标题/关于卡标题，隐藏术语/风格/加速后端/生成参数，
// 并把不受支持的语言回落到 zh-CN/en、强制 engineBackend=auto。
function applyVariantUI() {
  if (!isVoxVariant()) return;
  // variant-voxnexus 同时驱动样式隐藏与 #licenseMask 中 [data-only] 条目的版本过滤
  document.body.classList.add('variant-voxnexus');
  document.title = 'VoxTrans 离线翻译';
  const bt = $('#brandTitle');
  if (bt) bt.textContent = 'VoxTrans';
  const bs = $('#brandSub');
  if (bs) bs.textContent = '本地离线翻译 · VoxNexus-MT';
  const at = $('#aboutTitle');
  if (at) at.textContent = '关于 VoxTrans';
  const aboutName = $('#aboutBrandName');
  if (aboutName) aboutName.textContent = 'VoxTrans 离线翻译';
  const brandLogo = $('#brandLogo');
  if (brandLogo) brandLogo.src = 'brand-mark-v.svg';
  const aboutLogo = $('#aboutLogo');
  if (aboutLogo) aboutLogo.src = 'brand-mark-v.svg';
  const favicon = $('#favicon');
  if (favicon) favicon.href = 'brand-mark-v.svg';
  if (!VOX_SUPPORTED.has(settings.source)) settings.source = 'zh-CN';
  if (!VOX_SUPPORTED.has(settings.target)) settings.target = 'en';
  if (settings.target === settings.source) settings.target = settings.source === 'en' ? 'zh-CN' : 'en';
  if (!VOX_SUPPORTED.has(settings.icLangA)) settings.icLangA = 'zh-CN';
  if (!VOX_SUPPORTED.has(settings.icLangB)) settings.icLangB = 'en';
  if (settings.icLangA === settings.icLangB) settings.icLangB = settings.icLangA === 'en' ? 'zh-CN' : 'en';
  settings.engineBackend = 'auto';
  saveSettings();
}
const LS_SETTINGS = 'hytrans.settings.v1';
const LS_GLOSSARY = 'hytrans.glossary.v1';
// 旧版本曾把翻译记录写入 localStorage；现改为隐私优先的“仅本次会话保留”，启动时清理旧残留。
const LS_LEGACY_HISTORY = 'hytrans.history.v1';

/* ================= 状态 ================= */
let settings = { ...DEFAULT_SETTINGS };
let glossary = [];
let deviceInfo = null;
let models = [];
let engineStatus = { status: 'stopped', port: 0, error: '', model: '', threads: 4, ctx: 2048, alive: false, backend: 'cpu' };
let lanServer = null;
let lanRiskAcked = false;
let lanBusy = false;
let lanStopping = false;
let floatStatus = null;
let floatBusy = false;
let floatStopping = false;
let appVariant = 'hymt';
let currentModel = '';
let lastStatusJson = '';
let engineCaps = null;
let engineFallbackTried = false;
let activeTab = 'translate';
let docSubTab = 'doc';
let pendingPickTarget = 'translate';
let translating = false;
let translateAbort = null;
let currentResult = '';
let lastSourceText = '';
let docState = { name: '', text: '', kind: 'text', units: [], results: [], errors: {}, index: 0, running: false, abort: null, output: '', live: null, bilingualExport: false };
let toastTimer = null;
let pollTimer = null;
let asrStatus = { ready: false, loaded: false, state: 'idle', recording: false };
let parakeetStatus = { ready: false, cpuReady: false, loaded: false, size: 0, qnnSupported: false, qnnReady: false, qnnSize: 0, qnnContextReady: false, qnnReason: '', qnnLoaded: false, backend: '' };
let lastAsrPerf = null;
let lastTranslatePerf = null;
let engineLoadStartAt = 0;
let lastEngineLoadMs = null;
let runtimeInfo = null;
let asrTaskBusy = false;
let parakeetTaskBusy = false;
let transferState = { asr: null, parakeet: null, ocr: null };
let voicePanelOpen = false;
let voiceUiState = 'idle';
let voiceTimer = null;
let voiceStartAt = 0;
let voiceIgnoreResult = false;

/* 对讲模式状态 */
const IC_PLACEHOLDER = '点击麦克风说话';
const intercom = { phase: 'idle', side: null, abort: null, timer: null, startAt: 0, last: { A: '', B: '' } };

/* ================= 工具 ================= */
const $ = (s, root = document) => root.querySelector(s);
const $$ = (s, root = document) => Array.from(root.querySelectorAll(s));
const sleep = ms => new Promise(r => setTimeout(r, ms));
const esc = s => String(s == null ? '' : s)
  .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
  .replace(/"/g, '&quot;').replace(/'/g, '&#39;');

function loadJson(key, fallback) {
  try {
    const raw = localStorage.getItem(key);
    return raw ? JSON.parse(raw) : fallback;
  } catch (e) { return fallback; }
}
function saveJson(key, val) {
  try { localStorage.setItem(key, JSON.stringify(val)); return true; }
  catch (e) { console.warn('saveJson failed', key, e); return false; }
}
function saveSettings() { saveJson(LS_SETTINGS, settings); }
// 读取设置并做兼容迁移：旧版本无 autoModeV1 时把加速后端重置为 auto，非法取值回落到默认。
function loadSettings() {
  const s = loadJson(LS_SETTINGS, {});
  const prev = (s && typeof s === 'object') ? s : {};
  settings = { ...DEFAULT_SETTINGS, ...prev };
  if (!prev.autoModeV1) settings.engineBackend = 'auto';
  settings.autoModeV1 = true;
  if (!['auto', 'cpu', 'hexagon'].includes(settings.engineBackend)) settings.engineBackend = 'auto';
  if (!['auto', 'sensevoice', 'parakeet'].includes(settings.asrEngine)) settings.asrEngine = 'auto';
  saveSettings();
}
function loadStores() {
  const g = loadJson(LS_GLOSSARY, []);
  glossary = Array.isArray(g) ? g.filter(x => x && x.src && x.dst) : [];
  try { localStorage.removeItem(LS_LEGACY_HISTORY); } catch (e) { /* ignore */ }
}
function toast(msg, ms = 2200) {
  const el = $('#toast');
  if (!el) return;
  el.textContent = msg || '';
  el.classList.add('show');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove('show'), ms);
}
function fmtSize(bytes) {
  if (!bytes || bytes < 0) return '未知';
  const mb = bytes / 1048576;
  if (mb >= 1024) return (mb / 1024).toFixed(2) + ' GB';
  return mb.toFixed(0) + ' MB';
}
function fmtTime(ts) {
  const d = new Date(ts);
  const p = n => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`;
}
function basename(p) {
  if (!p) return '';
  const parts = String(p).split('/');
  return parts[parts.length - 1];
}
function getTargetLang() {
  return LANGUAGES.find(l => l.code === settings.target) || LANGUAGES.find(l => l.code === 'en');
}
function getSourceLang() {
  return LANGUAGES.find(l => l.code === settings.source) || null;
}

/* ================= 主题 ================= */
const darkQuery = window.matchMedia ? window.matchMedia('(prefers-color-scheme: dark)') : null;
function isDarkActive() {
  return settings.theme === 'dark' || (settings.theme === 'auto' && darkQuery && darkQuery.matches);
}
function applyTheme() {
  const dark = isDarkActive();
  document.documentElement.setAttribute('data-theme', dark ? 'dark' : 'light');
  const meta = $('meta[name="theme-color"]');
  const vox = isVoxVariant();
  if (meta) meta.setAttribute('content', vox ? '#0C2438' : '#07211C');
  $$('#themeChips .chip').forEach(b => b.classList.toggle('active', b.dataset.theme === settings.theme));
  const wv = $('#webviewBg');
  if (wv) {
    wv.style.background = dark
      ? (vox ? '#0A1118' : '#071411')
      : (vox ? '#F3F5F7' : '#F4F6F2');
  }
}
if (darkQuery && darkQuery.addEventListener) {
  darkQuery.addEventListener('change', () => { if (settings.theme === 'auto') applyTheme(); });
}

/* ================= 语言下拉 ================= */
function buildLanguageSelects() {
  const src = $('#sourceLang');
  const dst = $('#targetLang');
  if (!src || !dst) return;
  const langs = languagesForVariant();
  const autoOpt = isVoxVariant() ? '' : '<option value="auto">自动识别</option>';
  src.innerHTML = autoOpt + langs.map(l => `<option value="${l.code}">${esc(l.zh)}</option>`).join('');
  dst.innerHTML = langs.map(l => `<option value="${l.code}">${esc(l.zh)}</option>`).join('');
  syncLanguageUI();
}
function syncLanguageUI() {
  const src = $('#sourceLang'), dst = $('#targetLang');
  if (!src || !dst) return;
  const defSrc = isVoxVariant() ? 'zh-CN' : 'auto';
  if (!Array.from(src.options).some(o => o.value === settings.source)) settings.source = defSrc;
  if (!Array.from(dst.options).some(o => o.value === settings.target)) settings.target = 'en';
  if (isVoxVariant() && settings.target === settings.source) {
    settings.target = settings.source === 'en' ? 'zh-CN' : 'en';
  }
  src.value = settings.source;
  dst.value = settings.target;
  syncOcrLangUI();
}
function buildOcrLangSelects() {
  const src = $('#ocrSourceLang'), dst = $('#ocrTargetLang');
  if (!src || !dst) return;
  const langs = languagesForVariant();
  const autoOpt = isVoxVariant() ? '' : '<option value="auto">自动识别</option>';
  src.innerHTML = autoOpt + langs.map(l => `<option value="${l.code}">${esc(l.zh)}</option>`).join('');
  dst.innerHTML = langs.map(l => `<option value="${l.code}">${esc(l.zh)}</option>`).join('');
  syncOcrLangUI();
}
function syncOcrLangUI() {
  const src = $('#ocrSourceLang'), dst = $('#ocrTargetLang');
  if (!src || !dst) return;
  const defSrc = isVoxVariant() ? 'zh-CN' : 'auto';
  if (!Array.from(src.options).some(o => o.value === settings.source)) settings.source = defSrc;
  if (!Array.from(dst.options).some(o => o.value === settings.target)) settings.target = 'en';
  if (isVoxVariant() && settings.target === settings.source) settings.target = settings.source === 'en' ? 'zh-CN' : 'en';
  src.value = settings.source;
  dst.value = settings.target;
  floatPushConfig();
}
function ocrTargetLangInfo() {
  const code = ($('#ocrTargetLang') && $('#ocrTargetLang').value) || settings.target;
  return LANGUAGES.find(l => l.code === code) || LANGUAGES.find(l => l.code === 'en') || LANGUAGES[0];
}

/* ================= 页面切换 ================= */
function isOcrViewActive() {
  return activeTab === 'doc' && docSubTab === 'ocr';
}
function leaveOcrView() {
  stopOcrTranslate();
  if (window.Android && typeof Android.releaseOcrEngine === 'function') {
    try { Android.releaseOcrEngine(); } catch (e) { /* ignore */ }
  }
  ocrStatus.loaded = false;
  renderOcrUI();
}
function setDocSubTab(sub, opts = {}) {
  if (sub !== 'doc' && sub !== 'ocr' && sub !== 'float') sub = 'doc';
  if (docSubTab === 'ocr' && sub !== 'ocr') leaveOcrView();
  docSubTab = sub;
  $$('#docSubTabs .sub-tab').forEach(b => {
    const on = b.dataset.subtab === sub;
    b.classList.toggle('active', on);
    b.setAttribute('aria-selected', on ? 'true' : 'false');
  });
  const dp = $('#docPane'), op = $('#ocrPane'), fp = $('#floatPane'), lc = $('#ocrLangCard');
  if (dp) dp.hidden = sub !== 'doc';
  if (op) op.hidden = sub !== 'ocr';
  if (fp) fp.hidden = sub !== 'float';
  if (lc) lc.hidden = sub === 'doc';
  if (sub === 'ocr' && activeTab === 'doc' && !opts.silent) {
    refreshAsrStatus();
    refreshParakeetStatus();
    refreshOcrStatus();
    refreshFloatStatus();
    syncOcrLangUI();
    renderOcrUI();
    if (window.Android && typeof Android.prewarmOcr === 'function') {
      try { Android.prewarmOcr(); } catch (e) { /* ignore */ }
    }
  } else if (sub === 'float' && activeTab === 'doc' && !opts.silent) {
    refreshOcrStatus();
    syncOcrLangUI();
    refreshFloatStatus();
    renderFloatTranslate();
  }
}
function switchTab(name) {
  if (name === 'ocr') {
    if (activeTab !== 'doc') switchTab('doc');
    setDocSubTab('ocr');
    return;
  }
  const prev = activeTab;
  if (activeTab === 'intercom' && name !== 'intercom') icLeave();
  if (prev === 'doc' && docSubTab === 'ocr' && name !== 'doc') leaveOcrView();
  activeTab = name;
  if (name === 'intercom') prewarmIntercomLangs();
  $$('.tab').forEach(t => t.classList.toggle('active', t.id === 'tab-' + name));
  $$('.nav-item').forEach(b => b.classList.toggle('active', b.dataset.tab === name));
  const main = $('#main');
  if (main) main.scrollTop = 0;
  if (name === 'glossary') renderGlossary();
  if (name === 'settings') { renderModels(); setEngineUI(); renderEngineCapabilities(); refreshRuntimeInfo(); renderEnginePerf(); renderAsrPerf(); refreshOcrStatus(); renderOcrUI(); refreshLanStatus(); }
  if (name === 'doc') setDocSubTab(docSubTab);
}

/* ================= 引擎状态 ================= */
function setEngineUI() {
  const st = engineStatus.status || 'stopped';
  const pill = $('#enginePill');
  if (pill) pill.dataset.state = st;
  const pillText = st === 'ready' ? '本地引擎就绪' : st === 'loading' ? '模型加载中…' : st === 'error' ? '引擎异常' : '未加载模型';
  const pt = $('#enginePillText');
  if (pt) pt.textContent = pillText;

  const badge = $('#engineBadge');
  if (badge) {
    badge.dataset.state = st;
    badge.textContent = st === 'ready' ? '运行中' : st === 'loading' ? '加载中' : st === 'error' ? '异常' : '未启动';
  }
  const detail = $('#engineDetail');
  if (detail) {
    if (st === 'ready') {
      if (isVoxVariant()) {
        detail.textContent = `模型：${basename(engineStatus.model) || '—'}\n引擎：VoxNexus-MT · 本地离线`;
      } else {
        detail.textContent = `模型：${basename(engineStatus.model) || '—'}\n后端：${backendLabel(engineStatus.backend || settings.engineBackend)} · 服务：127.0.0.1:${engineStatus.port} · 线程 ${engineStatus.threads} · 上下文 ${engineStatus.ctx}`;
      }
    } else if (st === 'loading') {
      detail.textContent = `正在加载模型（${isVoxVariant() ? 'VoxNexus-MT' : backendLabel(settings.engineBackend)}）…`;
    } else if (st === 'error') {
      detail.textContent = '启动失败：' + (engineStatus.error || '未知错误');
    } else {
      detail.textContent = currentModel ? '模型尚未加载。点击“加载模型”启动本地推理引擎。' : '尚未选择模型，请先导入离线模型包或 GGUF 模型文件。';
    }
  }
  const btnStart = $('#btnEngineStart');
  const btnStop = $('#btnEngineStop');
  if (btnStart) btnStart.disabled = (st === 'loading' || st === 'ready' || !currentModel);
  if (btnStop) btnStop.disabled = (st === 'stopped' || st === 'error');
  const btnTx = $('#btnTranslate');
  if (btnTx && !translating) btnTx.disabled = false;
  updateModelGuide();
}

// 首页无模型/未加载引导条：仅在三态（无模型、模型未加载、引擎异常）显示，加载中与就绪时隐藏。
function updateModelGuide() {
  const el = $('#modelGuide');
  if (!el) return;
  const st = engineStatus.status || 'stopped';
  if (st === 'ready' || st === 'loading') { el.hidden = true; return; }
  let title, sub, act;
  if (st === 'error') {
    title = '推理引擎异常';
    sub = engineStatus.error ? '点击查看错误详情并重新加载模型' : '请到设置检查模型与引擎';
    act = '去查看 →';
  } else if (!currentModel) {
    title = '尚未导入离线模型包';
    sub = '导入后即可开始本地离线翻译';
    act = '去导入 →';
  } else {
    title = '模型尚未加载';
    sub = '加载本地模型后即可开始翻译';
    act = '去加载 →';
  }
  const t = $('#modelGuideTitle'), s = $('#modelGuideSub'), a = $('#modelGuideAct');
  if (t) t.textContent = title;
  if (s) s.textContent = sub;
  if (a) a.textContent = act;
  el.setAttribute('aria-label', title + '，' + act.replace(/\s*→$/, ''));
  el.hidden = false;
}

// 跳到设置页对应卡片：无模型去“离线模型包”，已有模型去“推理引擎”。
function goToModelSettings() {
  switchTab('settings');
  const target = currentModel ? $('#engineCard') : document.querySelector('.pack-import-card');
  if (!target) return;
  setTimeout(() => {
    try { target.scrollIntoView({ behavior: 'smooth', block: 'center' }); }
    catch (e) { target.scrollIntoView(); }
  }, 80);
}
async function refreshStatus() {
  if (!window.Android || typeof Android.getServerStatus !== 'function') return;
  try {
    const raw = Android.getServerStatus();
    if (raw && raw !== lastStatusJson) {
      lastStatusJson = raw;
      const s = JSON.parse(raw);
      engineStatus = { ...engineStatus, ...s };
      noteEngineReady();
      setEngineUI();
      maybeFallbackEngine();
    }
  } catch (e) { /* ignore */ }
}

/* ================= 加速能力 / 后端选择 ================= */
function backendLabel(b) {
  if (b === 'voxnexus') return 'VoxNexus-MT';
  return b === 'auto' ? '最优模式' : b === 'hexagon' ? 'Hexagon NPU' : 'CPU 通用';
}
function bestBackend() {
  const caps = engineCaps || {};
  return (caps.hexagon && caps.hexagon.available) ? 'hexagon' : 'cpu';
}
function resolveBackend(b) {
  return (!b || b === 'auto') ? bestBackend() : b;
}
function noteEngineReady() {
  if (engineStatus.status === 'ready' && engineLoadStartAt > 0) {
    lastEngineLoadMs = performance.now() - engineLoadStartAt;
    engineLoadStartAt = 0;
    renderEnginePerf();
  }
}
function renderEnginePerf() {
  const el = $('#enginePerf');
  if (!el) return;
  const parts = [];
  if (lastEngineLoadMs != null) parts.push(`加载 ${(lastEngineLoadMs / 1000).toFixed(2)}s`);
  if (lastTranslatePerf) {
    let line = `上次翻译 ${lastTranslatePerf.sec.toFixed(2)}s`;
    if (lastTranslatePerf.tokS) line += ` · ${lastTranslatePerf.tokS.toFixed(1)} tok/s`;
    else if (lastTranslatePerf.outChars) line += ` · ${lastTranslatePerf.outChars} 字`;
    parts.push(line);
  }
  if (!parts.length) { el.hidden = true; el.textContent = ''; return; }
  el.hidden = false;
  el.textContent = parts.join(' · ');
}
function renderAsrPerf() {
  const el = $('#asrPerf');
  if (!el) return;
  if (!lastAsrPerf) { el.hidden = true; el.textContent = ''; return; }
  const p = lastAsrPerf;
  const eng = p.engine === 'parakeet' ? (p.backend === 'qnn' ? 'Parakeet QNN' : 'Parakeet') : 'SenseVoice';
  let line = `上次识别：${eng}`;
  if (p.threads) line += ` · ${p.threads} 线程`;
  if (p.streamed) {
    line += ` · 分段实时 · 停止后 ${(p.elapsedMs / 1000).toFixed(1)}s`;
  } else {
    const sec = p.elapsedMs / 1000;
    line += ` · ${sec.toFixed(2)}s`;
    if (p.audioMs > 0) line += ` · RTF ${(sec / (p.audioMs / 1000)).toFixed(2)}`;
  }
  if (p.audioMs > 0) line += ` · 音频 ${(p.audioMs / 1000).toFixed(1)}s`;
  el.hidden = false;
  el.textContent = line;
}
function refreshRuntimeInfo() {
  if (!window.Android || typeof Android.getRuntimeInfo !== 'function') return;
  try {
    const raw = Android.getRuntimeInfo();
    if (raw) {
      runtimeInfo = JSON.parse(raw);
      const el = $('#aboutMem');
      if (el && runtimeInfo.pssMb) {
        el.hidden = false;
        el.textContent = `应用内存 ${fmtSize(runtimeInfo.pssMb * 1048576)} · 系统可用 ${fmtSize((runtimeInfo.availMemMb || 0) * 1048576)}`;
      }
    }
  } catch (e) { /* ignore */ }
}
function updateAsrTaskButtons() {
  const ad = $('#btnAsrDownload'), ai = $('#btnAsrImport');
  const pd = $('#btnParakeetDownload'), pi = $('#btnParakeetImport');
  if (ad) {
    ad.disabled = asrTaskBusy;
    ad.textContent = asrTaskBusy ? '处理中…' : (asrStatus.ready ? '重新下载' : '下载');
  }
  if (ai) ai.disabled = asrTaskBusy;
  if (pd) {
    pd.disabled = parakeetTaskBusy;
    const cpuReady = parakeetStatus.cpuReady !== undefined ? !!parakeetStatus.cpuReady : !!parakeetStatus.ready;
    pd.textContent = parakeetTaskBusy ? '处理中…' : (cpuReady ? '重新下载' : '下载');
  }
  if (pi) pi.disabled = parakeetTaskBusy;
  const qi = $('#btnParakeetQnnImport'), qd = $('#btnParakeetQnnDelete');
  if (qi) { qi.disabled = parakeetTaskBusy; qi.textContent = parakeetTaskBusy ? '处理中…' : (parakeetStatus.qnnReady ? '重新导入' : '导入 QNN'); }
  if (qd) qd.disabled = parakeetTaskBusy;
}
function transferProgressText(e, key, label) {
  const now = Date.now();
  let st = transferState[key];
  if (!st || st.stage !== e.stage || (e.copied || 0) < st.lastCopied) {
    st = { stage: e.stage, start: now, lastCopied: 0 };
    transferState[key] = st;
  }
  st.lastCopied = e.copied || 0;
  const pct = e.progress >= 0 ? e.progress : 0;
  const action = e.stage === 'download' ? '正在下载' : '正在导入';
  const size = e.copied ? ' · ' + fmtSize(e.copied) + (e.total > 0 ? ' / ' + fmtSize(e.total) : '') : '';
  let extra = '';
  if (e.stage === 'download' && e.copied > 0 && e.total > e.copied) {
    const elapsed = (now - st.start) / 1000;
    if (elapsed > 0.4) {
      const speed = e.copied / elapsed;
      const remain = Math.max(0, Math.ceil((e.total - e.copied) / speed));
      const eta = remain >= 60 ? `${Math.floor(remain / 60)}m${String(remain % 60).padStart(2, '0')}s` : `${remain}s`;
      extra = ` · ${fmtSize(speed)}/s · 剩余 ${eta}`;
    }
  }
  return `${action} ${e.name || label}${e.progress >= 0 ? '：' + pct + '%' : ''}${size}${extra}`;
}
function icUpdateEngineLabels() {
  ['A', 'B'].forEach(side => {
    const lang = side === 'A' ? settings.icLangA : settings.icLangB;
    const route = resolveAsrRoute(lang);
    const label = $('#icEngine' + side);
    if (label) {
      label.textContent = route === 'none' ? '不可用' : route === 'parakeet' ? (parakeetQnnPreferred() ? 'Parakeet QNN' : 'Parakeet') : 'SenseVoice';
      label.dataset.state = route === 'none' ? 'error' : 'ready';
      label.title = route === 'none' ? asrRouteMissingReason(lang) : label.textContent;
    }
    const mic = $('#icMic' + side);
    if (mic) {
      mic.disabled = route === 'none';
      mic.title = route === 'none' ? asrRouteMissingReason(lang) : '';
    }
  });
}
function autoTune() {
  const t = (engineCaps && engineCaps.tuned) || {};
  return {
    threads: Math.max(1, Math.min(8, Number(t.threads) || 4)),
    ctx: Math.max(512, Math.min(8192, Number(t.ctx) || 4096)),
    temperature: Number(t.temperature) || AUTO_GEN.temperature,
    topP: Number(t.topP) || AUTO_GEN.topP,
    topK: Number(t.topK) || AUTO_GEN.topK,
    repeatPenalty: Number(t.repeatPenalty) || AUTO_GEN.repeatPenalty,
    maxTokens: Number(t.maxTokens) || AUTO_GEN.maxTokens
  };
}
function renderAutoTune() {
  if (isVoxVariant()) return;
  const t = autoTune();
  const e = $('#engineTuning');
  if (e) e.textContent = `自动参数：线程 ${t.threads} · 上下文 ${t.ctx}`;
  const g = $('#genParams');
  if (g) g.textContent = `自动最优：Temperature ${t.temperature} · Top-p ${t.topP} · Top-k ${t.topK} · 重复惩罚 ${t.repeatPenalty} · 最大输出 ${t.maxTokens}`;
}
function backendReason(b) {
  const caps = engineCaps || {};
  if (b === 'hexagon') return (caps.hexagon && caps.hexagon.reason) || 'Hexagon NPU 不可用';
  return '';
}
function isBackendAvailable(b) {
  if (b === 'auto' || b === 'cpu') return true;
  if (!engineCaps) return false;
  if (b === 'hexagon') return !!(engineCaps.hexagon && engineCaps.hexagon.available);
  return false;
}
function renderEngineCapabilities() {
  const detail = $('#accelDetail');
  const badge = $('#accelBadge');
  const chips = $$('#backendChips .chip');
  const caps = engineCaps;
  const cur = settings.engineBackend || 'auto';
  if (isVoxVariant()) {
    if (badge) { badge.dataset.state = 'ready'; badge.textContent = 'VoxNexus-MT'; }
    if (detail) detail.textContent = '内置 VoxNexus-MT 离线引擎，自动选择最优 CPU 配置';
    chips.forEach(btn => { btn.disabled = true; btn.classList.toggle('active', btn.dataset.backend === 'auto'); });
    return;
  }
  renderAutoTune();
  if (badge) {
    badge.dataset.state = isBackendAvailable(cur) ? 'ready' : 'error';
    badge.textContent = backendLabel(cur);
  }
  if (!detail) return;
  if (!caps) {
    detail.textContent = '正在检测…';
    chips.forEach(btn => {
      const avail = btn.dataset.backend === 'auto' || btn.dataset.backend === 'cpu';
      btn.disabled = !avail;
      btn.classList.toggle('active', cur === btn.dataset.backend);
    });
    return;
  }
  const soc = `${caps.socManufacturer || ''} ${caps.socModel || ''}`.trim() || '未知';
  const actual = resolveBackend(cur);
  detail.textContent = `SoC：${soc}\n后端：${cur === 'auto' ? '自动（' + backendLabel(actual) + '）' : backendLabel(actual)}`;
  chips.forEach(btn => {
    const b = btn.dataset.backend;
    const ok = isBackendAvailable(b);
    btn.disabled = !ok;
    btn.title = ok ? '' : backendReason(b);
    btn.classList.toggle('active', cur === b);
  });
}
function loadEngineCapabilities() {
  if (!window.Android || typeof Android.getEngineCapabilities !== 'function') {
    engineCaps = {
      socManufacturer: '', socModel: '', gpuFamily: '', isQualcomm: false, isMediaTek: false,
      hexagon: { available: false, reason: '仅 Android App 内可用' }
    };
    renderEngineCapabilities();
    return;
  }
  try {
    engineCaps = JSON.parse(Android.getEngineCapabilities());
  } catch (e) {
    engineCaps = null;
    console.warn('getEngineCapabilities failed', e);
  }
  if (settings.engineBackend !== 'auto' && !isBackendAvailable(settings.engineBackend)) {
    settings.engineBackend = 'auto';
    saveSettings();
  }
  renderEngineCapabilities();
}
// 加速后端失败回退：HyTrans 每个加载周期只自动回退一次 CPU（engineFallbackTried 防抖），
// 并提示原因；VoxTrans 固定走自身引擎，不参与回退。
function fallbackEngineToCpu(reason) {
  if (isVoxVariant()) return false;
  if (settings.engineBackend === 'cpu' || engineFallbackTried) return false;
  const from = backendLabel(resolveBackend(settings.engineBackend));
  engineFallbackTried = true;
  settings.engineBackend = 'cpu';
  saveSettings();
  renderEngineCapabilities();
  const why = reason ? '：' + String(reason).replace(/\s+/g, ' ').slice(0, 80) : '';
  toast(`${from} 启动或运行失败，已自动回退 CPU 通用${why}`, 4200);
  if (currentModel) startEngine(currentModel, 'cpu');
  return true;
}
function maybeFallbackEngine() {
  if (isVoxVariant()) return false;
  if (engineStatus.status === 'error' && settings.engineBackend !== 'cpu' && !engineFallbackTried) {
    return fallbackEngineToCpu(engineStatus.error || '启动失败');
  }
  return false;
}

// 启动翻译引擎。VoxTrans 固定走 voxnexus 后端；HyTrans 按设置与能力选择 CPU/Hexagon，
// 所选后端不可用时回落到 CPU 并提示。
function startEngine(modelPath, backend) {
  if (!window.Android) { toast('请在 Android App 中使用本地引擎'); return; }
  if (!modelPath) { toast(isVoxVariant() ? '请先导入 VoxTrans-FullPack 模型包（或 VoxNexus GGUF）' : '请先导入 HyTrans-FullPack 模型包（或 Hy-MT3 GGUF）'); return; }
  engineLoadStartAt = performance.now();
  lastEngineLoadMs = null;
  lastTranslatePerf = null;
  renderEnginePerf();
  settings.model = modelPath;
  if (isVoxVariant()) {
    engineFallbackTried = false;
    saveSettings();
    currentModel = modelPath;
    lastStatusJson = '';
    engineStatus = {
      status: 'loading', port: 0, error: '', model: modelPath,
      threads: 1, ctx: 512, alive: true, backend: 'voxnexus'
    };
    setEngineUI();
    renderModels();
    try {
      Android.startServer(modelPath, 1, 512, JSON.stringify({ backend: 'voxnexus' }));
    } catch (e) {
      engineStatus.status = 'error';
      engineStatus.error = String(e);
      setEngineUI();
    }
    return;
  }
  const req = backend || settings.engineBackend || 'auto';
  settings.engineBackend = ['auto', 'cpu', 'hexagon'].includes(req) ? req : 'auto';
  let useBackend = resolveBackend(settings.engineBackend);
  if (!isBackendAvailable(useBackend)) {
    toast(`${backendLabel(useBackend)} 不可用，已使用 CPU 通用`, 2800);
    useBackend = 'cpu';
  }
  if (useBackend !== 'cpu') engineFallbackTried = false;
  saveSettings();
  currentModel = modelPath;
  lastStatusJson = '';
  const tune = autoTune();
  engineStatus = {
    status: 'loading', port: 0, error: '', model: modelPath,
    threads: tune.threads, ctx: tune.ctx, alive: true, backend: useBackend
  };
  setEngineUI();
  renderEngineCapabilities();
  renderModels();
  try {
    Android.startServer(modelPath, tune.threads, tune.ctx, JSON.stringify({ backend: useBackend }));
  } catch (e) {
    engineStatus.status = 'error';
    engineStatus.error = String(e);
    setEngineUI();
    maybeFallbackEngine();
  }
}
// 等待引擎就绪并返回端口。未加载模型时跳到设置页并抛错；HyTrans 启动失败且未回退过时自动切 CPU 重试一次。
async function ensureEngineReady() {
  if (engineStatus.status === 'ready' && engineStatus.port) return engineStatus.port;
  if (!currentModel) {
    switchTab('settings');
    throw new Error(isVoxVariant() ? '请先在「设置」中导入 VoxTrans-FullPack 模型包（或 VoxNexus GGUF）' : '请先在「设置」中导入 HyTrans-FullPack 模型包（或 Hy-MT3 GGUF）');
  }
  if (engineStatus.status !== 'loading') {
    startEngine(currentModel);
  }
  const t0 = Date.now();
  while (Date.now() - t0 < 120000) {
    await sleep(350);
    await refreshStatus();
    if (engineStatus.status === 'ready' && engineStatus.port) return engineStatus.port;
    if (engineStatus.status === 'error') {
      if (!isVoxVariant() && settings.engineBackend !== 'cpu' && !engineFallbackTried) {
        fallbackEngineToCpu(engineStatus.error || '启动失败');
        continue;
      }
      throw new Error(engineStatus.error || '引擎启动失败');
    }
  }
  throw new Error('等待本地引擎启动超时，请到设置页查看引擎状态');
}

/* ================= 模型管理 ================= */
function renderModels() {
  const list = $('#modelList');
  const empty = $('#modelEmpty');
  if (!list) return;
  if (!models || !models.length) {
    list.innerHTML = '';
    if (empty) {
      empty.hidden = false;
      empty.textContent = isVoxVariant()
        ? '尚未导入模型（请点击上方「导入离线模型包」选择 VoxTrans-FullPack）'
        : '尚未导入模型（请点击上方「导入离线模型包」选择 HyTrans-FullPack）';
    }
    return;
  }
  if (empty) empty.hidden = true;
  list.innerHTML = models.map(m => {
    const active = currentModel && m.path === currentModel;
    const loaded = engineStatus.status === 'ready' && engineStatus.model === m.path;
    return `<div class="model-item ${active ? 'active' : ''}" data-path="${esc(m.path)}">
      <div class="model-radio"></div>
      <div class="model-info">
        <div class="model-name">${esc(m.name)}</div>
        <div class="model-meta">${fmtSize(m.size)} · ${loaded ? '当前使用 · 已加载' : active ? '当前使用' : '未加载'}</div>
      </div>
      <div class="model-actions">
        <button class="icon-btn" data-model-act="load" type="button">加载</button>
        <button class="icon-btn" data-model-act="del" type="button">删除</button>
      </div>
    </div>`;
  }).join('');
}

/* ================= 提示词 ================= */
function getStyleName() {
  if (settings.style === 'custom') return (settings.customStyle || '自然流畅').trim() || '自然流畅';
  return STYLE_NAMES[settings.style] || '';
}
// HyTrans 提示词：目标语言 + 术语表参考（最多 40 条）+ 翻译风格；VoxTrans 不使用此函数。
function buildPrompt(text, targetCode) {
  const override = targetCode ? LANGUAGES.find(l => l.code === targetCode) : null;
  const target = (override || getTargetLang()).zh;
  let preface = '';
  if (glossary.length) {
    const lines = glossary.slice(0, 40).map(t => `${t.src} 翻译成 ${t.dst}`).join('\n');
    preface = `参考下面的翻译：\n${lines}\n\n`;
  }
  if (settings.style !== 'general') {
    const sn = getStyleName();
    return `${preface}请将以下文本翻译为${target}。\n注意翻译的风格要严格符合【${sn}】。\n\n${text}`;
  }
  return `${preface}将以下文本翻译为${target}，注意只需要输出翻译后的结果，不要额外解释：\n\n${text}`;
}

/* ================= 推理调用 ================= */
// VoxNexus CLI 一次只处理单行文本：按标点把长行切成 ≤maxLen 的片段，找不到标点则硬切。
function splitVoxLine(line, maxLen = 120) {
  const out = [];
  let rest = String(line || '').trim();
  if (!rest) return out;
  while (rest.length > maxLen) {
    let cut = -1;
    for (let i = Math.min(maxLen, rest.length) - 1; i >= 12; i--) {
      if ('。！？!?；;，,、. '.includes(rest[i])) { cut = i + 1; break; }
    }
    if (cut <= 0) cut = maxLen;
    const head = rest.slice(0, cut).trim();
    if (head) out.push(head);
    rest = rest.slice(cut).trim();
  }
  if (rest) out.push(rest);
  return out;
}
function makeAbortError() {
  const e = new Error('Aborted');
  e.name = 'AbortError';
  return e;
}
function prewarmAsrLang(lang) {
  if (!window.Android || typeof Android.prewarmAsr !== 'function') return;
  try { Android.prewarmAsr(lang || ''); } catch (e) { /* ignore */ }
}
function prewarmIntercomLangs() {
  syncAsrEngineNative();
  prewarmAsrLang(settings.icLangA);
  prewarmAsrLang(settings.icLangB);
}
// 翻译忙碌引用计数：仅 0→1 / 1→0 时通知原生，供并发线程预算与局域网网关让位使用。
let translationBusyDepth = 0;
function translationBusyEnter() {
  translationBusyDepth++;
  if (translationBusyDepth === 1 && window.Android && typeof Android.setTranslationBusy === 'function') {
    try { Android.setTranslationBusy(true); } catch (e) { /* ignore */ }
  }
}
function translationBusyLeave() {
  translationBusyDepth = Math.max(0, translationBusyDepth - 1);
  if (translationBusyDepth === 0 && window.Android && typeof Android.setTranslationBusy === 'function') {
    try { Android.setTranslationBusy(false); } catch (e) { /* ignore */ }
  }
}
// VoxTrans 翻译：逐行按 splitVoxLine 切片，同步调用 Android.voxTranslate；返回「过长」类错误时
// 二分片段重试，每个片段完成即通过 opts.onDelta 推送，实现伪流式输出。
async function voxTranslateText(text, opts = {}) {
  await ensureEngineReady();
  if (!window.Android || typeof Android.voxTranslate !== 'function') {
    throw new Error('当前版本不支持 VoxNexus 引擎');
  }
  const srcCode = opts.srcCode || (settings.source !== 'auto' ? settings.source : 'zh-CN');
  const tgtCode = opts.tgtCode || settings.target;
  const vs = voxCode(srcCode), vt = voxCode(tgtCode);
  translationBusyEnter();
  try {
  const join = ['zh-CN', 'zh-TW', 'yue', 'ja'].includes(tgtCode) ? '' : ' ';
  const signal = opts.signal;
  const checkAbort = () => { if (signal && signal.aborted) throw makeAbortError(); };
  const callOne = async (piece) => {
    checkAbort();
    let r;
    try {
      r = JSON.parse(Android.voxTranslate(piece, vs, vt));
    } catch (e) {
      throw new Error('VoxNexus 引擎调用失败：' + (e && e.message ? e.message : e));
    }
    if (!r || !r.ok) {
      const msg = (r && r.error) || '翻译失败';
      if (/too long|token|length|exceed|长度|过长|超过/i.test(msg) && piece.length > 24) {
        const mid = Math.floor(piece.length / 2);
        const a = await callOne(piece.slice(0, mid));
        const b = await callOne(piece.slice(mid));
        return a + join + b;
      }
      throw new Error(msg);
    }
    return String(r.text || '').replace(/\r?\n+/g, ' ').trim();
  };
  const lines = String(text == null ? '' : text).replace(/\r\n?/g, '\n').split('\n').map(x => x.trim()).filter(Boolean);
  let full = '';
  const emit = (piece) => {
    if (!piece) return;
    full += piece;
    if (opts.onDelta) opts.onDelta(piece, full);
  };
  let firstLine = true;
  for (const line of lines) {
    checkAbort();
    if (!firstLine) emit('\n');
    firstLine = false;
    const pieces = splitVoxLine(line);
    for (let i = 0; i < pieces.length; i++) {
      checkAbort();
      const outText = await callOne(pieces[i]);
      checkAbort();
      if (i > 0) emit(join);
      emit(outText);
      await sleep(0);
    }
  }
  return { text: full, timings: null, usage: null };
  } finally {
    translationBusyLeave();
  }
}
// 统一翻译入口：文本/文档/对讲均经此处；HyTrans 走 llama-server SSE，VoxTrans 走 CLI 切片。
// opts.prompt 供对讲等场景直接传入提示词；opts.srcCode/tgtCode 主要给 VoxTrans 使用。
async function translateText(text, opts = {}) {
  if (isVoxVariant()) return voxTranslateText(text, opts);
  return streamChat(opts.prompt || buildPrompt(text, opts.tgtCode), opts);
}

// HyTrans 流式推理：POST 本机 llama-server /v1/chat/completions（SSE），逐块回调 onDelta，
// 结束时返回 {text, timings, usage}。
async function streamChat(prompt, opts = {}) {
  const port = await ensureEngineReady();
  const tune = autoTune();
  const body = {
    model: 'hy-mt3',
    messages: [{ role: 'user', content: prompt }],
    temperature: tune.temperature,
    top_p: tune.topP,
    top_k: tune.topK,
    repeat_penalty: tune.repeatPenalty,
    max_tokens: tune.maxTokens,
    stream: true,
    stream_options: { include_usage: true }
  };
  let resp;
  translationBusyEnter();
  try {
    try {
      resp = await fetch(`http://127.0.0.1:${port}/v1/chat/completions`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
        signal: opts.signal
      });
    } catch (e) {
      if (e && e.name === 'AbortError') throw e;
      throw new Error('无法连接本地推理引擎：' + (e && e.message ? e.message : e));
    }
    if (!resp.ok) {
      let detail = '';
      try { detail = (await resp.text()).slice(0, 240); } catch (e2) { /* ignore */ }
      throw new Error(`推理请求失败（HTTP ${resp.status}）${detail ? '：' + detail : ''}`);
    }
    if (!resp.body) throw new Error('当前 WebView 不支持流式响应');
    const reader = resp.body.getReader();
    const decoder = new TextDecoder('utf-8');
    let buffer = '';
    let full = '';
    let timings = null;
    let usage = null;
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      let idx;
      while ((idx = buffer.indexOf('\n')) >= 0) {
        const line = buffer.slice(0, idx).trim();
        buffer = buffer.slice(idx + 1);
        if (!line.startsWith('data:')) continue;
        const data = line.slice(5).trim();
        if (!data || data === '[DONE]') continue;
        let j;
        try { j = JSON.parse(data); } catch (e) { continue; }
        if (j.timings) timings = j.timings;
        if (j.usage) usage = j.usage;
        const choice = j.choices && j.choices[0];
        if (choice) {
          const delta = choice.delta || {};
          const piece = (typeof delta.content === 'string') ? delta.content : '';
          if (piece) {
            full += piece;
            if (opts.onDelta) opts.onDelta(piece, full);
          }
        }
      }
    }
    return { text: full, timings, usage };
  } finally {
    translationBusyLeave();
  }
}

/* ================= 文本翻译 ================= */
function updateCharCount() {
  const ta = $('#inputText');
  const el = $('#charCount');
  if (!ta || !el) return;
  el.textContent = ta.value.length + ' 字';
  ta.style.height = 'auto';
  ta.style.height = Math.min(260, Math.max(112, ta.scrollHeight)) + 'px';
}
function metaLine(elapsedSec, text, res) {
  const parts = [elapsedSec.toFixed(1) + 's'];
  if (res && res.timings && res.timings.predicted_per_second) {
    parts.push(Number(res.timings.predicted_per_second).toFixed(1) + ' tok/s');
  } else if (res && res.usage && res.usage.completion_tokens) {
    parts.push(res.usage.completion_tokens + ' tokens');
  } else if (text) {
    parts.push(text.length + ' 字');
  }
  return parts.join(' · ');
}
// 流式输出跟随：容器在底部时自动跟随；用户上滑后停止跟随，并显示「回到底部」按钮。
function jumpButtonFor(el) {
  if (!el) return null;
  if (el.id === 'outputText') return $('#btnOutputBottom');
  if (el.id === 'docOutput') return $('#btnDocBottom');
  if (el.id === 'ocrOutputText') return $('#btnOcrBottom');
  return null;
}
function updateJumpButton(el) {
  const btn = jumpButtonFor(el);
  if (!el || !btn) return;
  const atBottom = (el.scrollHeight - el.scrollTop - el.clientHeight) <= 24;
  btn.hidden = atBottom || el.scrollHeight <= el.clientHeight + 4;
}
function bindFollowScroll(el) {
  if (!el || el.dataset.followBound) return;
  el.dataset.followBound = '1';
  el.addEventListener('scroll', () => {
    el.dataset.follow = (el.scrollHeight - el.scrollTop - el.clientHeight) <= 24 ? '1' : '0';
    updateJumpButton(el);
  }, { passive: true });
}
function resetFollowScroll(el) {
  if (!el) return;
  bindFollowScroll(el);
  el.dataset.follow = '1';
  el.scrollTop = 0;
  updateJumpButton(el);
}
function followScrollBottom(el) {
  if (!el) return;
  bindFollowScroll(el);
  if (el.dataset.follow !== '0') el.scrollTop = el.scrollHeight;
  updateJumpButton(el);
}
// 文本翻译入口：流式渲染译文；中途停止保留已生成内容；完成后写入历史与性能统计。
async function doTranslate() {
  if (translating) return;
  const ta = $('#inputText');
  const text = ta ? ta.value.trim() : '';
  if (!text) { toast('请输入要翻译的文字'); return; }
  if (text.length > 12000) { toast('文本较长，建议到「文档」页分段翻译'); }
  const btn = $('#btnTranslate');
  const btnStop = $('#btnStop');
  const outCard = $('#outputCard');
  const outText = $('#outputText');
  const outMeta = $('#outputMeta');
  try {
    await ensureEngineReady();
  } catch (e) {
    toast(e.message || '引擎尚未就绪');
    return;
  }
  translateAbort = new AbortController();
  translating = true;
  currentResult = '';
  lastSourceText = text;
  const bi = $('#outputBilingual');
  if (bi) { bi.hidden = true; bi.innerHTML = ''; }
  if (outText) outText.hidden = false;
  if (outCard) {
    outCard.hidden = false;
    const r = outCard.getBoundingClientRect();
    if (r.bottom > window.innerHeight - 80) outCard.scrollIntoView({ block: 'nearest' });
  }
  if (outText) { outText.textContent = ''; outText.classList.add('streaming'); resetFollowScroll(outText); }
  if (outMeta) outMeta.textContent = '生成中…';
  if (btn) btn.disabled = true;
  if (btnStop) btnStop.hidden = false;
  if (window.Android && Android.setKeepAwake) { try { Android.setKeepAwake(true); } catch (e) { /* ignore */ } }
  const started = performance.now();
  let finalRes = null;
  try {
    const res = await translateText(text, {
      signal: translateAbort.signal,
      onDelta: (piece, full) => {
        currentResult = full;
        if (outText) { outText.textContent = full; followScrollBottom(outText); }
        if (outMeta) outMeta.textContent = '生成中… ' + ((performance.now() - started) / 1000).toFixed(1) + 's';
      }
    });
    finalRes = res;
    if (res.text) currentResult = res.text;
    const elapsedSec = (performance.now() - started) / 1000;
    lastTranslatePerf = {
      sec: elapsedSec,
      tokS: res && res.timings && res.timings.predicted_per_second ? Number(res.timings.predicted_per_second) : null,
      outChars: currentResult.length
    };
    renderEnginePerf();
    if (outText) outText.textContent = currentResult || '（模型未返回内容）';
    if (outMeta) outMeta.textContent = metaLine(elapsedSec, currentResult, res);
    renderOutputView();
  } catch (e) {
    if (e && e.name === 'AbortError') {
      if (outText) outText.textContent = currentResult;
      if (outMeta) outMeta.textContent = '已停止 · ' + ((performance.now() - started) / 1000).toFixed(1) + 's';
      renderOutputView();
    } else {
      const msg = (e && e.message) ? e.message : String(e);
      if (outText) outText.textContent = currentResult || ('翻译失败：' + msg);
      if (outMeta) outMeta.textContent = '出错';
      toast(msg);
    }
  } finally {
    translating = false;
    translateAbort = null;
    if (outText) outText.classList.remove('streaming');
    if (btn) btn.disabled = false;
    if (btnStop) btnStop.hidden = true;
    if (window.Android && Android.setKeepAwake) { try { Android.setKeepAwake(false); } catch (e) { /* ignore */ } }
  }
}
function stopTranslate() {
  if (translateAbort) {
    try { translateAbort.abort(); } catch (e) { /* ignore */ }
  }
}

/* ================= 原文/译文对照视图 ================= */
// 分句：按换行分段，段内按句末标点（。！？!?）切分并保留标点；不做词级对齐。
function splitBilingualSegments(text) {
  const clean = String(text || '').replace(/\r\n/g, '\n').replace(/\r/g, '\n').trim();
  if (!clean) return [];
  const out = [];
  for (const para of clean.split(/\n+/)) {
    const p = para.trim();
    if (!p) continue;
    const parts = p.match(/[^。！？!?]+[。！？!?]*/g) || [p];
    for (const s of parts) {
      const v = s.trim();
      if (v) out.push(v);
    }
  }
  return out;
}
function splitParagraphs(text) {
  return String(text || '').replace(/\r\n/g, '\n').replace(/\r/g, '\n')
    .split(/\n+/).map(s => s.trim()).filter(Boolean);
}
// 把目标段按比例分桶给每个源段，空桶合并到前一个，确保译文不丢失。
function proportionalPairs(srcSegs, tgtSegs) {
  const n = srcSegs.length, m = tgtSegs.length;
  const pairs = [];
  for (let i = 0; i < n; i++) {
    const a = Math.floor(i * m / n);
    const b = Math.max(a + 1, Math.floor((i + 1) * m / n));
    const tgt = tgtSegs.slice(a, Math.min(m, b)).join(' ');
    if (tgt) pairs.push({ src: srcSegs[i], tgt });
    else if (pairs.length) pairs[pairs.length - 1].src += '\n' + srcSegs[i];
    else pairs.push({ src: srcSegs[i], tgt: srcSegs[i] });
  }
  return pairs;
}
/**
 * 对齐原文与译文：句数一致优先逐句配对；其次段落数一致逐段配对；
 * 数量不一致时按段落/句子比例归并（近似对齐，不丢文本），否则整段对照。
 */
function alignBilingualPairs(source, target) {
  const s = String(source || '').trim();
  const t = String(target || '').trim();
  if (!s || !t) return [];
  const sSent = splitBilingualSegments(s);
  const tSent = splitBilingualSegments(t);
  if (sSent.length > 1 && sSent.length === tSent.length) {
    return sSent.map((seg, i) => ({ src: seg, tgt: tSent[i] }));
  }
  const sPara = splitParagraphs(s);
  const tPara = splitParagraphs(t);
  if (sPara.length > 1 && sPara.length === tPara.length) {
    return sPara.map((seg, i) => ({ src: seg, tgt: tPara[i] }));
  }
  if (sPara.length > 1 && tPara.length > 1) return proportionalPairs(sPara, tPara);
  if (sSent.length > 1 && tSent.length > 1) return proportionalPairs(sSent, tSent);
  return [{ src: s, tgt: t }];
}
function renderOutputView() {
  const ot = $('#outputText');
  const bi = $('#outputBilingual');
  if (!ot || !bi) return;
  const wantBi = settings.outView === 'bilingual' && currentResult.trim() && lastSourceText.trim();
  $$('#outViewChips .chip').forEach(b => {
    const on = b.dataset.outView === (wantBi ? 'bilingual' : 'translated');
    b.classList.toggle('active', on);
    b.setAttribute('aria-pressed', on ? 'true' : 'false');
  });
  if (!wantBi) {
    bi.hidden = true;
    bi.innerHTML = '';
    ot.hidden = false;
    return;
  }
  const pairs = alignBilingualPairs(lastSourceText, currentResult);
  bi.innerHTML = pairs.map((p, i) => `<div class="bilingual-row">
    <span class="bi-num">${i + 1}</span>
    <div class="bi-body">
      <div class="bi-src">${esc(p.src)}</div>
      <div class="bi-tgt">${esc(p.tgt)}</div>
    </div>
  </div>`).join('');
  ot.hidden = true;
  bi.hidden = false;
  const jump = $('#btnOutputBottom');
  if (jump) jump.hidden = true;
}

/* ================= 术语表 ================= */
function renderGlossary() {
  const list = $('#glossaryList');
  const empty = $('#glossaryEmpty');
  const count = $('#glossaryCount');
  if (count) count.textContent = glossary.length + ' 条';
  if (!list) return;
  if (!glossary.length) {
    list.innerHTML = '';
    if (empty) empty.hidden = false;
  } else {
    if (empty) empty.hidden = true;
    list.innerHTML = glossary.map((t, i) => `<div class="list-card term-card">
      <div class="term-pair"><span class="term-src">${esc(t.src)}</span><span class="term-arrow">→</span><span class="term-dst">${esc(t.dst)}</span></div>
      <button class="term-del" data-term-del="${i}" type="button" aria-label="删除术语">×</button>
    </div>`).join('');
  }
  updateGlossaryHint();
}
function updateGlossaryHint() {
  const el = $('#glossaryHint');
  if (!el) return;
  if (!glossary.length) {
    el.hidden = true;
    el.textContent = '';
    return;
  }
  el.hidden = false;
  const preview = glossary.slice(0, 3).map(t => `${t.src}→${t.dst}`).join('，');
  el.textContent = `已启用 ${glossary.length} 条术语（${preview}${glossary.length > 3 ? '…' : ''}）`;
}
function addTerm() {
  const s = $('#termSrc'), d = $('#termDst');
  if (!s || !d) return;
  const src = s.value.trim(), dst = d.value.trim();
  if (!src || !dst) { toast('请同时填写原文术语和译法'); return; }
  const idx = glossary.findIndex(t => t.src === src);
  if (idx >= 0) glossary[idx].dst = dst;
  else glossary.unshift({ src, dst });
  if (glossary.length > 200) glossary = glossary.slice(0, 200);
  saveJson(LS_GLOSSARY, glossary);
  s.value = ''; d.value = '';
  renderGlossary();
  floatPushConfig();
  toast('已添加术语');
  s.focus();
}

/* ================= 文档翻译 ================= */
// 文档分块：优先按空行分段、再按句末标点切分，保证每块 ≤ maxLen 字符；
// 尾部过短的块尽量并入上一块，减少引擎调用次数。
function splitChunks(text, maxLen = 1100) {
  const clean = String(text || '').replace(/\r\n/g, '\n').replace(/\r/g, '\n');
  const paras = clean.split(/\n{2,}/).map(s => s.trim()).filter(Boolean);
  const items = [];
  for (const p of paras) {
    if (p.length <= maxLen) { items.push(p); continue; }
    const parts = p.match(/[^。！？!?.;；\n]+[。！？!?.;；\n]*/g) || [p];
    let buf = '';
    for (const part of parts) {
      if (buf && (buf + part).length > maxLen) { items.push(buf); buf = ''; }
      if (part.length > maxLen) {
        if (buf) { items.push(buf); buf = ''; }
        for (let i = 0; i < part.length; i += maxLen) {
          const seg = part.slice(i, i + maxLen).trim();
          if (seg) items.push(seg);
        }
      } else {
        buf += part;
      }
    }
    if (buf) items.push(buf);
  }
  const merged = [];
  for (const it of items) {
    if (merged.length) {
      const last = merged[merged.length - 1];
      if (last.length + 2 + it.length <= maxLen && last.length < maxLen * 0.65) {
        merged[merged.length - 1] = last + '\n\n' + it;
        continue;
      }
    }
    merged.push(it);
  }
  return merged;
}
// 文档按「非空行 = 段落」切分为翻译单元；超长段落内部再细分片，保证 DOCX 回写与原文段落一一对应。
function buildDocUnits(text) {
  const clean = String(text || '').replace(/\r\n/g, '\n').replace(/\r/g, '\n');
  const units = [];
  for (const raw of clean.split('\n')) {
    const src = raw.replace(/[ \t\u00A0]+$/g, '').trim();
    if (!src) continue;
    const parts = src.length > 1100 ? splitChunks(src, 1100) : [src];
    units.push({ src, parts });
  }
  return units;
}
let lastDocNotifyAt = 0;
function notifyDocTask(on, text) {
  if (!window.Android || !Android.setDocForeground) return;
  const now = Date.now();
  if (on && now - lastDocNotifyAt < 800) return;
  lastDocNotifyAt = on ? now : 0;
  try { Android.setDocForeground(on, text || ''); } catch (e) { /* ignore */ }
}
function setDocFile(name, text, kind) {
  docState = {
    name, text, kind: kind || 'text', units: buildDocUnits(text), results: [], errors: {},
    index: 0, running: false, abort: null, output: '', live: null, bilingualExport: false
  };
  const fn = $('#docFileName');
  if (fn) fn.textContent = name || '尚未选择';
  const info = $('#docInfo');
  if (info) info.hidden = !(docState.units.length > 0);
  const cc = $('#docCharCount');
  if (cc) cc.textContent = `共 ${text.length} 字`;
  const ck = $('#docChunkCount');
  if (ck) ck.textContent = `${docState.units.length} 段`;
  const pw = $('#docProgressWrap');
  if (pw) pw.hidden = true;
  const rc = $('#docResultCard');
  if (rc) rc.hidden = true;
  const out = $('#docOutput');
  if (out) out.textContent = '';
  syncDocExportModeChips();
  if (!docState.units.length) toast('文档内容为空或无法读取');
}
function syncDocExportModeChips() {
  const wrap = $('#docExportModeChips');
  if (!wrap) return;
  const mode = docState.bilingualExport ? 'bilingual' : 'translated';
  wrap.querySelectorAll('.chip').forEach(b => {
    const on = b.dataset.docExportMode === mode;
    b.classList.toggle('active', on);
    b.setAttribute('aria-pressed', on ? 'true' : 'false');
  });
}
function renderDocOutput() {
  const units = docState.units || [];
  const out = [];
  for (let i = 0; i < units.length; i++) {
    let piece = docState.results[i];
    if ((piece == null || piece === '') && i === docState.index && docState.running && docState.live != null) piece = docState.live;
    if (piece != null && piece !== '') out.push(piece);
    else if (docState.errors && docState.errors[i]) out.push(`[第 ${i + 1} 段翻译失败：${docState.errors[i]}]`);
  }
  docState.output = out.join('\n\n');
  const el = $('#docOutput');
  if (el) el.textContent = docState.output;
}
// 按导出模式生成纯文本内容（仅译文 / 双语对照）
function buildDocPlainOutput(bilingual) {
  const units = docState.units || [];
  const out = [];
  for (let i = 0; i < units.length; i++) {
    const t = (docState.results[i] || '').trim();
    if (!t) {
      if (docState.errors && docState.errors[i]) out.push(`[第 ${i + 1} 段翻译失败：${docState.errors[i]}]`);
      else if (bilingual) out.push(units[i].src);
      continue;
    }
    out.push(bilingual ? `${units[i].src}\n${t}` : t);
  }
  return out.join('\n\n');
}
function buildDocPairs() {
  return (docState.units || []).map((u, i) => ({ src: u.src, tgt: (docState.results[i] || '').trim() }));
}
// 逐段顺序翻译；单段失败自动重试一次，仍失败则记录该段并继续，不中断整体流程。
async function translateDocUnit(unit, index) {
  let lastErr = null;
  for (let attempt = 0; attempt < 2; attempt++) {
    if (!docState.running) { const a = new Error('aborted'); a.name = 'AbortError'; throw a; }
    let acc = '';
    try {
      for (let p = 0; p < unit.parts.length; p++) {
        const res = await translateText(unit.parts[p], {
          signal: docState.abort.signal,
          onDelta: (piece, full) => {
            docState.live = (acc + full).trim();
            renderDocOutput();
            followScrollBottom($('#docOutput'));
          }
        });
        acc = (acc + (res.text || '')).trim();
      }
      return acc;
    } catch (e) {
      if (e && e.name === 'AbortError') {
        if (acc) docState.results[index] = acc;
        throw e;
      }
      lastErr = e;
      if (attempt === 0 && docState.running) {
        updateDocProgress(index, docState.units.length, `第 ${index + 1} 段失败，正在重试…`);
        await new Promise(r => setTimeout(r, 500));
      }
    }
  }
  throw lastErr || new Error('翻译失败');
}
// 逐段顺序翻译并实时刷新译文；大文档通过前台任务服务在后台持续运行。
async function startDocTranslate() {
  if (docState.running) return;
  if (!docState.units.length) { toast('请先选择文档'); return; }
  const btn = $('#btnDocTranslate');
  const btnStop = $('#btnDocStop');
  const rc = $('#docResultCard');
  const dob0 = $('#docOutput');
  if (dob0) { dob0.textContent = ''; resetFollowScroll(dob0); }
  try {
    await ensureEngineReady();
  } catch (e) { toast(e.message || '引擎尚未就绪'); return; }
  docState.running = true;
  docState.results = new Array(docState.units.length);
  docState.errors = {};
  docState.output = '';
  docState.index = 0;
  docState.live = null;
  docState.abort = new AbortController();
  if (rc) rc.hidden = false;
  if (btn) btn.disabled = true;
  if (btnStop) btnStop.hidden = false;
  const pw = $('#docProgressWrap');
  if (pw) pw.hidden = false;
  if (window.Android && Android.setKeepAwake) { try { Android.setKeepAwake(true); } catch (e) { /* ignore */ } }
  notifyDocTask(true, '准备翻译文档…');
  const units = docState.units;
  let completed = 0, failed = 0;
  for (let i = 0; i < units.length; i++) {
    if (!docState.running) break;
    docState.index = i;
    docState.live = '';
    const ptext = `正在翻译第 ${i + 1} / ${units.length} 段…`;
    updateDocProgress(i, units.length, ptext);
    notifyDocTask(true, `${ptext}（${Math.round(i * 100 / units.length)}%）`);
    try {
      docState.results[i] = await translateDocUnit(units[i], i) || docState.live || '';
      completed++;
    } catch (e) {
      if (e && e.name === 'AbortError') {
        docState.running = false;
        break;
      }
      failed++;
      docState.errors[i] = e && e.message ? e.message : String(e);
      toast(`第 ${i + 1} 段失败（已跳过，继续后续）`, 2400);
    }
    docState.live = null;
    renderDocOutput();
    updateDocProgress(i + 1, units.length, `已完成 ${i + 1} / ${units.length} 段`);
  }
  const wasAborted = !docState.running;
  docState.running = false;
  docState.live = null;
  renderDocOutput();
  if (btn) btn.disabled = false;
  if (btnStop) btnStop.hidden = true;
  if (window.Android && Android.setKeepAwake) { try { Android.setKeepAwake(false); } catch (e) { /* ignore */ } }
  notifyDocTask(false, '');
  const summary = wasAborted
    ? `已停止，完成 ${completed} / ${units.length} 段`
    : (failed ? `翻译完成 ${completed} 段，${failed} 段失败` : `翻译完成，共 ${units.length} 段`);
  updateDocProgress(completed, units.length, summary);
  toast(wasAborted ? '已停止文档翻译' : (failed ? `文档翻译完成，${failed} 段失败` : '文档翻译完成'));
}
function updateDocProgress(done, total, text) {
  const bar = $('#docProgress');
  const label = $('#docProgressText');
  if (bar) bar.style.width = (total ? Math.min(100, Math.round(done * 100 / total)) : 0) + '%';
  if (label) label.textContent = text || '';
}
function stopDocTranslate() {
  if (docState.running) {
    docState.running = false;
    if (docState.abort) { try { docState.abort.abort(); } catch (e) { /* ignore */ } }
  }
  notifyDocTask(false, '');
}
function clearDoc() {
  if (docState.running) stopDocTranslate();
  notifyDocTask(false, '');
  docState = { name: '', text: '', kind: 'text', units: [], results: [], errors: {}, index: 0, running: false, abort: null, output: '', live: null, bilingualExport: false };
  const fn = $('#docFileName'); if (fn) fn.textContent = '尚未选择';
  const info = $('#docInfo'); if (info) info.hidden = true;
  const rc = $('#docResultCard'); if (rc) rc.hidden = true;
  const out = $('#docOutput'); if (out) out.textContent = '';
  const pw = $('#docProgressWrap'); if (pw) pw.hidden = true;
  syncDocExportModeChips();
}

/* ================= 导入 / 导出进度 ================= */
function showImportProgress(progress, copied, total, name) {
  const wrap = $('#importProgress');
  const bar = $('#importProgressBar');
  const txt = $('#importProgressText');
  if (!wrap) return;
  wrap.hidden = false;
  const pct = progress >= 0 ? progress : (total > 0 ? Math.round(copied * 100 / total) : 0);
  if (bar) bar.style.width = Math.max(0, Math.min(100, pct)) + '%';
  if (txt) {
    const c = copied ? ' · ' + fmtSize(copied) : '';
    const t = total && total > 0 ? ' / ' + fmtSize(total) : '';
    txt.textContent = `正在导入 ${name || '模型'}：${pct}%${c}${t}`;
  }
}
function hideImportProgress() {
  const wrap = $('#importProgress');
  if (wrap) wrap.hidden = true;
}

// 对讲分屏：A=我（下屏），B=对方（上屏，旋转 180°）。
// 状态 intercom.phase：idle → requesting（申请麦克风）→ recording → transcribing（识别）→ translating（翻译）→ idle；
// 每次录音有 epoch 令牌，取消或切换后迟到的 asrResult/asrError 会被丢弃，避免串到新一轮。
/* ================= 对讲模式（面对面翻译） ================= */
function icLang(code) { return LANGUAGES.find(l => l.code === code) || LANGUAGES[0]; }
function icSideLang(side) { return icLang(side === 'A' ? settings.icLangA : settings.icLangB); }
function icOther(side) { return side === 'A' ? 'B' : 'A'; }
function icPanel(side) { return $('#icPanel' + side); }
function icSetText(side, text, opts = {}) {
  const el = $('#icText' + side);
  if (!el) return;
  el.classList.toggle('streaming', !!opts.streaming);
  if (text) {
    el.textContent = text;
    followScrollBottom(el);
  } else {
    if (opts.streaming) el.innerHTML = '<span class="ic-placeholder">正在翻译…</span>';
    else if (opts.placeholder) el.innerHTML = `<span class="ic-placeholder">${esc(opts.placeholder)}</span>`;
    else el.textContent = '';
    resetFollowScroll(el);
  }
}
function icSetSrc(side, text) {
  const el = $('#icSrc' + side);
  if (!el) return;
  el.hidden = !text;
  el.textContent = text || '';
}
function icSetStatus(side, text) {
  const el = $('#icStatus' + side);
  if (el) el.textContent = text || '';
}
function icUpdateReplay(side) {
  const btn = $('#icReplay' + side);
  if (btn) btn.hidden = !(intercom.last[side] || '').trim();
}
function icResetPanels() {
  ['A', 'B'].forEach(side => {
    intercom.last[side] = '';
    icSetText(side, '', { placeholder: IC_PLACEHOLDER });
    icSetSrc(side, '');
    icSetStatus(side, '待机');
    icUpdateReplay(side);
  });
}
function icClearTimer() {
  if (intercom.timer) { clearInterval(intercom.timer); intercom.timer = null; }
}
function icApplyPhaseUI() {
  ['A', 'B'].forEach(side => {
    const p = icPanel(side);
    if (!p) return;
    const active = intercom.side === side;
    p.classList.toggle('recording', active && intercom.phase === 'recording');
    p.classList.toggle('busy', active && (intercom.phase === 'requesting' || intercom.phase === 'transcribing'));
  });
  try {
    if (window.Android && Android.setKeepAwake) {
      Android.setKeepAwake(activeTab === 'intercom' && intercom.phase !== 'idle');
    }
  } catch (e) { /* ignore */ }
}
function icResetPhase() {
  icClearTimer();
  intercom.phase = 'idle';
  intercom.side = null;
  icApplyPhaseUI();
}
function icStartTimer(side) {
  icClearTimer();
  intercom.startAt = Date.now();
  const tick = () => {
    if (intercom.phase !== 'recording' || intercom.side !== side) return;
    const sec = Math.floor((Date.now() - intercom.startAt) / 1000);
    icSetStatus(side, `正在聆听… 00:${String(sec).padStart(2, '0')} · 停顿自动结束`);
  };
  tick();
  intercom.timer = setInterval(tick, 250);
}
function icFillLangSelects() {
  const opts = languagesForVariant().map(l => `<option value="${l.code}">${esc(l.zh)}</option>`).join('');
  ['icLangA', 'icLangB'].forEach(id => { const el = $('#' + id); if (el) el.innerHTML = opts; });
  icSyncLangUI();
}
function icSyncLangUI() {
  const langs = languagesForVariant();
  if (!langs.some(l => l.code === settings.icLangA)) settings.icLangA = 'zh-CN';
  if (!langs.some(l => l.code === settings.icLangB)) settings.icLangB = 'en';
  if (settings.icLangA === settings.icLangB) {
    settings.icLangB = settings.icLangA === 'en' ? 'zh-CN' : 'en';
  }
  const a = $('#icLangA'), b = $('#icLangB');
  if (a) a.value = settings.icLangA;
  if (b) b.value = settings.icLangB;
  if (typeof icUpdateEngineLabels === 'function') icUpdateEngineLabels();
}
function icInterrupt() {
  icClearTimer();
  if (intercom.phase === 'recording' || intercom.phase === 'requesting' || intercom.phase === 'transcribing') {
    try { if (window.Android && Android.cancelIntercomInput) Android.cancelIntercomInput(); } catch (e) { /* ignore */ }
  }
  if (intercom.abort) {
    try { intercom.abort.abort(); } catch (e) { /* ignore */ }
    intercom.abort = null;
  }
  intercom.phase = 'idle';
  intercom.side = null;
  icApplyPhaseUI();
  $$('.ic-text.streaming').forEach(el => el.classList.remove('streaming'));
}
function icSetLang(side, code) {
  const other = icOther(side);
  const prev = side === 'A' ? settings.icLangA : settings.icLangB;
  const otherCode = other === 'A' ? settings.icLangA : settings.icLangB;
  if (!code || code === prev) return;
  if (code === otherCode) {
    // 选择了与对方相同的语言：自动把对方切到原来的语言
    if (side === 'A') { settings.icLangA = code; settings.icLangB = prev; }
    else { settings.icLangB = code; settings.icLangA = prev; }
    toast('已自动交换双方语言');
  } else if (side === 'A') settings.icLangA = code;
  else settings.icLangB = code;
  if (settings.icLangA === settings.icLangB) {
    settings.icLangB = settings.icLangA === 'en' ? 'zh-CN' : 'en';
  }
  saveSettings();
  icInterrupt();
  icResetPanels();
  icSyncLangUI();
  if (activeTab === 'intercom') prewarmIntercomLangs();
  toast(`我：${icLang(settings.icLangA).zh} ↔ 对方：${icLang(settings.icLangB).zh}`);
}
function icSwapLangs() {
  const a = settings.icLangA;
  settings.icLangA = settings.icLangB;
  settings.icLangB = a;
  saveSettings();
  icInterrupt();
  icResetPanels();
  icSyncLangUI();
  if (activeTab === 'intercom') prewarmIntercomLangs();
  toast('已交换双方语言');
}
function icLeave() {
  icInterrupt();
  intercom.last.A = '';
  intercom.last.B = '';
  icUpdateReplay('A');
  icUpdateReplay('B');
  icSetStatus('A', '待机');
  icSetStatus('B', '待机');
}
function icStartRecording(side) {
  if (!window.Android || typeof Android.startIntercomInput !== 'function') {
    toast('当前版本不支持对讲模式，请更新 App');
    return;
  }
  const langHint = side === 'A' ? settings.icLangA : settings.icLangB;
  if (resolveAsrRoute(langHint) === 'none') {
    toast(asrRouteMissingReason(langHint));
    switchTab('settings');
    return;
  }
  try { Android.stopSpeak(); } catch (e) { /* ignore */ }
  intercom.phase = 'requesting';
  intercom.side = side;
  icSetStatus(side, '正在准备麦克风…');
  icSetSrc(side, '');
  icApplyPhaseUI();
  try {
    if (typeof Android.setAsrEngine === 'function') Android.setAsrEngine(settings.asrEngine || 'auto');
    if (typeof Android.setAsrLang === 'function') Android.setAsrLang(langHint);
    prewarmAsrLang(langHint);
    Android.startIntercomInput(side);
  } catch (e) { icFail(side, String(e)); }
}
function icFail(side, msg) {
  icClearTimer();
  icResetPhase();
  icSetStatus(side, msg || '语音识别失败');
  toast(msg || '语音识别失败', 2800);
}
function icMicTap(side) {
  if (!window.Android || typeof Android.startIntercomInput !== 'function') {
    toast('当前版本不支持对讲模式，请更新 App');
    return;
  }
  if (intercom.phase === 'recording') {
    if (intercom.side === side) {
      icClearTimer();
      intercom.phase = 'transcribing';
      icApplyPhaseUI();
      icSetStatus(side, '正在识别语音…');
      try { Android.stopIntercomInput(); } catch (e) { icFail(side, String(e)); }
    } else {
      toast('正在聆听对方说话，请稍候');
    }
    return;
  }
  if (intercom.phase === 'translating') {
    icInterrupt();
    icSetStatus('A', '待机'); icSetStatus('B', '待机');
  } else if (intercom.phase !== 'idle') {
    toast('正在处理上一句，请稍候');
    return;
  }
  icStartRecording(side);
}
function icReplay(side) {
  const text = (intercom.last[side] || '').trim();
  if (!text || !window.Android) return;
  try {
    Android.stopSpeak();
    Android.speak(text, icSideLang(side).tts);
  } catch (e) { /* ignore */ }
}
function buildIntercomPrompt(text, srcCode, dstCode) {
  const src = icLang(srcCode), dst = icLang(dstCode);
  let preface = '';
  if (glossary.length) {
    const lines = glossary.slice(0, 40).map(t => `${t.src} 翻译成 ${t.dst}`).join('\n');
    preface = `参考下面的翻译：\n${lines}\n\n`;
  }
  return `${preface}这是面对面对话的口语翻译场景。请将以下${src.zh}文本翻译为${dst.zh}，要求自然、地道、口语化、简洁，只输出译文，不要解释：\n\n${text}`;
}
function handleIntercomAsrState(state, side) {
  const sd = side || intercom.side;
  if (state === 'requesting') {
    intercom.phase = 'requesting';
    if (sd) intercom.side = sd;
    icApplyPhaseUI();
    if (sd) icSetStatus(sd, '请在系统弹窗中允许使用麦克风…');
  } else if (state === 'recording') {
    intercom.phase = 'recording';
    if (sd) intercom.side = sd;
    icApplyPhaseUI();
    if (sd) icStartTimer(sd);
  } else if (state === 'loading') {
    intercom.phase = 'transcribing';
    icClearTimer();
    icApplyPhaseUI();
    if (intercom.side) icSetStatus(intercom.side, '首次使用，正在加载语音模型…');
  } else if (state === 'processing') {
    intercom.phase = 'transcribing';
    icClearTimer();
    icApplyPhaseUI();
    if (intercom.side) icSetStatus(intercom.side, '正在识别语音…');
  } else if (state === 'idle') {
    if (intercom.phase === 'requesting' || intercom.phase === 'recording') {
      icClearTimer();
      if (intercom.side) icSetStatus(intercom.side, '待机');
      icResetPhase();
    }
  }
}
function handleIntercomAsrError(error, side) {
  if (intercom.phase === 'idle') return;
  icClearTimer();
  const sd = side || intercom.side || 'A';
  const msg = error || '语音识别失败';
  icResetPhase();
  icSetStatus(sd, msg);
  toast(msg, 3000);
}
function handleIntercomAsrResult(e) {
  // 取消/离开对讲后迟到的识别结果必须丢弃（原生 voiceEpoch 已拦截，这里做前端兜底）
  if (intercom.phase === 'idle' || intercom.phase === 'translating') return;
  icClearTimer();
  const side = e.side || intercom.side || 'A';
  const other = icOther(side);
  const text = (e.text || '').trim();
  if (!text) {
    icResetPhase();
    icSetStatus(side, '没听清，请再说一次');
    toast('没有识别到文字，请靠近麦克风重试');
    return;
  }
  const sec = ((e.elapsedMs || 0) / 1000).toFixed(1);
  lastAsrPerf = { engine: e.engine || 'sensevoice', backend: e.backend || '', elapsedMs: e.elapsedMs || 0, audioMs: e.audioMs || 0, streamed: !!e.streamed, threads: e.threads || 0 };
  renderAsrPerf();
  refreshAsrStatus();
  refreshParakeetStatus();
  intercom.phase = 'translating';
  intercom.side = side;
  icApplyPhaseUI();
  intercom.last[side] = text;
  icSetText(side, text);
  icSetSrc(side, '');
  icUpdateReplay(side);
  icSetStatus(side, `已识别 · ${sec}s · 正在翻译…`);
  intercom.last[other] = '';
  icUpdateReplay(other);
  icSetText(other, '', { streaming: true });
  icSetSrc(other, '');
  icSetStatus(other, '正在翻译…');
  translateIntercomTurn(side, text);
}
async function translateIntercomTurn(speaker, text) {
  const listener = icOther(speaker);
  const srcCode = speaker === 'A' ? settings.icLangA : settings.icLangB;
  const dstCode = listener === 'A' ? settings.icLangA : settings.icLangB;
  const dst = icLang(dstCode);
  const abort = new AbortController();
  intercom.abort = abort;
  const started = performance.now();
  let full = '';
  try {
    const res = await translateText(text, {
      srcCode, tgtCode: dstCode,
      prompt: buildIntercomPrompt(text, srcCode, dstCode),
      signal: abort.signal,
      onDelta: (piece, all) => {
        if (intercom.abort !== abort) return;
        full = all;
        icSetText(listener, all, { streaming: true });
      }
    });
    if (intercom.abort !== abort) return;
    intercom.abort = null;
    const out = ((res && res.text) || full || '').trim();
    icSetText(listener, out || '（模型未返回译文）');
    intercom.last[listener] = out;
    icUpdateReplay(listener);
    icSetSrc(listener, '原文：' + text);
    icSetSrc(speaker, out ? `译文（${dst.zh}）：${out}` : '');
    const sec = (performance.now() - started) / 1000;
    icSetStatus(speaker, out ? `已翻译 → ${dst.zh} · ${sec.toFixed(1)}s` : '未获得译文');
    icSetStatus(listener, out ? `完成 · ${sec.toFixed(1)}s` : '翻译失败');
    icResetPhase();
    if (out) {
      if (settings.icAutoSpeak) {
        try { Android.speak(out, dst.tts); } catch (e) { /* ignore */ }
      }
    }
  } catch (err) {
    if (err && err.name === 'AbortError') return;
    if (intercom.abort !== abort) return;
    intercom.abort = null;
    intercom.last[listener] = '';
    icUpdateReplay(listener);
    icResetPhase();
    icSetText(listener, '', { placeholder: '翻译失败，请重试' });
    icSetStatus(listener, '翻译失败');
    icSetStatus(speaker, '翻译失败');
    toast((err && err.message) ? err.message : String(err), 3200);
  }
}
function initIntercom() {
  icFillLangSelects();
  const auto = $('#icAutoSpeak');
  if (auto) auto.checked = settings.icAutoSpeak !== false;
  icResetPanels();
}

/* OCR 相关状态与函数位于 ocr.js */

// 原生事件总入口：按 e.type 更新对应状态并刷新 UI；字段约定见 docs/ARCHITECTURE.md 第 8 节。
/* ================= 原生事件 ================= */
window.onNativeEvent = function (e) {
  if (!e || !e.type) return;
  switch (e.type) {
    case 'serverStatus': {
      const s = e.data || {};
      engineStatus = { ...engineStatus, ...s };
      lastStatusJson = JSON.stringify(s);
      noteEngineReady();
      setEngineUI();
      maybeFallbackEngine();
      if (engineStatus.status === 'ready' && models.length) renderModels();
      break;
    }
    case 'lanServerStatus': {
      lanServer = e.data || null;
      renderLanServer();
      break;
    }
    case 'floatingTranslateStatus': {
      onFloatingStatusEvent(e.data || null);
      break;
    }
    case 'modelImportProgress':
      showImportProgress(e.progress, e.copied, e.total, e.name);
      break;
    case 'modelImported': {
      hideImportProgress();
      const existed = models.some(m => m.name === e.name);
      models = e.models || [];
      if (deviceInfo) deviceInfo.models = models;
      currentModel = e.path;
      settings.model = e.path;
      saveSettings();
      renderModels();
      toast((existed ? '模型已更新：' : '模型已导入：') + e.name);
      startEngine(e.path);
      break;
    }
    case 'modelImportError':
      hideImportProgress();
      toast('导入失败：' + (e.error || '未知错误'), 3500);
      break;
    case 'modelPackImported': {
      hideImportProgress();
      if (Array.isArray(e.models)) {
        models = e.models;
        if (deviceInfo) deviceInfo.models = models;
      }
      if (e.asr) { asrStatus = { ...asrStatus, ...e.asr }; renderAsrUI(); }
      if (e.ocr) { ocrStatus = { ...ocrStatus, ...e.ocr }; renderOcrUI(); }
      if (e.parakeet) { parakeetStatus = { ...parakeetStatus, ...e.parakeet }; renderParakeetUI(); }
      renderModels();
      let packMsg = '模型包已导入：' + (e.displayName || e.packId || '');
      if (e.skipped) packMsg += `（跳过 ${e.skipped} 个不适用当前设备的文件）`;
      toast(packMsg, 3500);
      const tp = e.translationPath || '';
      if (tp) {
        currentModel = tp;
        settings.model = tp;
        saveSettings();
        renderModels();
        startEngine(tp);
      }
      refreshParakeetStatus();
      refreshRuntimeInfo();
      break;
    }
    case 'modelPackError':
      hideImportProgress();
      toast((e.error === '已取消选择') ? '已取消导入模型包' : ('导入模型包失败：' + (e.error || '未知错误')), 4500);
      break;
    case 'modelDeleted': {
      const wasCurrent = currentModel === e.path;
      models = e.models || [];
      if (deviceInfo) deviceInfo.models = models;
      if (wasCurrent) {
        currentModel = models.length ? models[0].path : '';
        settings.model = currentModel;
        saveSettings();
      }
      renderModels();
      setEngineUI();
      if (wasCurrent) toast(models.length ? `模型已删除，已选中 ${models[0].name}（未加载）` : '模型已删除', 3000);
      else toast('模型已删除');
      break;
    }
    case 'fileText':
      handleFileText(e);
      break;
    case 'fileTextError':
      toast('读取文件失败：' + (e.error || ''), 3000);
      break;
    case 'exported':
      toast('已导出：' + (e.name || ''));
      break;
    case 'exportError':
      toast('导出失败：' + (e.error || ''));
      break;
    case 'sharedText':
      if (e.text) {
        const ta = $('#inputText');
        if (ta) ta.value = e.text;
        updateCharCount();
        switchTab('translate');
        toast('已接收分享的文本');
      }
      break;
    case 'asrPartial':
      if (e.mode === 'intercom') handleIntercomAsrPartial(e);
      else handleAsrPartial(e);
      break;
    case 'asrState':
      if (e.mode === 'intercom') handleIntercomAsrState(e.state || 'idle', e.side || intercom.side);
      else handleAsrState(e.state || 'idle');
      break;
    case 'asrResult':
      if (e.mode === 'intercom') handleIntercomAsrResult(e);
      else handleAsrResult(e);
      break;
    case 'asrError':
      asrTaskBusy = false;
      transferState.asr = null;
      updateAsrTaskButtons();
      if (e.mode === 'intercom') handleIntercomAsrError(e.error || '语音识别失败', e.side);
      else handleAsrError(e.error || '语音识别失败');
      break;
    case 'asrProgress':
      updateAsrProgress(e);
      break;
    case 'asrReady':
      if (e.silent) {
        if (e.status) { asrStatus = { ...asrStatus, ...e.status }; renderAsrUI(); }
        break;
      }
      asrTaskBusy = false;
      transferState.asr = null;
      hideAsrProgress();
      updateAsrTaskButtons();
      if (e.status) { asrStatus = { ...asrStatus, ...e.status }; renderAsrUI(); }
      refreshAsrStatus();
      toast('语音模型已就绪');
      if (voicePanelOpen && voiceUiState === 'idle') {
        const err = $('#voiceError');
        if (err) err.hidden = true;
      }
      break;
    case 'parakeetProgress':
      updateParakeetProgress(e);
      break;
    case 'parakeetReady':
      if (e.silent) {
        if (e.status) { parakeetStatus = { ...parakeetStatus, ...e.status }; }
        renderParakeetUI();
        break;
      }
      parakeetTaskBusy = false;
      transferState.parakeet = null;
      hideParakeetProgress();
      updateAsrTaskButtons();
      if (e.status) { parakeetStatus = { ...parakeetStatus, ...e.status }; }
      refreshParakeetStatus();
      renderParakeetUI();
      toast('外语语音模型已就绪');
      break;
    case 'parakeetError':
      parakeetTaskBusy = false;
      transferState.parakeet = null;
      hideParakeetProgress();
      updateAsrTaskButtons();
      refreshParakeetStatus();
      {
        let msg = e.error || '外语语音模型处理失败';
        if (msg.includes('下载')) msg += '（可改用「导入 GGUF」本地导入）';
        toast(msg, 3800);
      }
      break;
    case 'ocrProgress':
      updateOcrProgress(e);
      break;
    case 'ocrReady':
      if (e.silent) {
        if (e.status) { ocrStatus = { ...ocrStatus, ...e.status }; }
        renderOcrUI();
        break;
      }
      ocrTaskBusy = false;
      transferState.ocr = null;
      hideOcrModelProgress();
      refreshOcrStatus();
      renderOcrUI();
      toast('OCR 模型已就绪');
      break;
    case 'ocrError':
      ocrTaskBusy = false;
      transferState.ocr = null;
      hideOcrModelProgress();
      refreshOcrStatus();
      renderOcrUI();
      {
        let msg = e.error || 'OCR 处理失败';
        if (msg.includes('模型下载失败')) msg += '（可改用「导入模型文件」）';
        if (ocrPicking || isOcrViewActive()) handleOcrError(msg);
        else toast(msg, 3800);
      }
      break;
    case 'ocrState': {
      const state = e.state || 'idle';
      if (state === 'loading') setOcrPageProgress(true, '正在加载 OCR 模型…');
      else if (state === 'recognizing') setOcrPageProgress(true, '正在识别图片文字…');
      else if (state === 'idle') {
        ocrPicking = false;
        ocrTaskBusy = false;
        transferState.ocr = null;
        setOcrPageProgress(false, '');
        hideOcrModelProgress();
        renderOcrUI();
      }
      break;
    }
    case 'ocrResult':
      handleOcrResult(e);
      break;
    default:
      break;
  }
};

// 语音识别：SenseVoice（中/英/日/韩/粤）与 Parakeet（25 种欧洲语言）按语种自动路由；
// 路由表由原生 assets/asr_routes.txt 经 getAsrRoutingConfig() 注入，下面的集合仅作兜底默认值。
// Parakeet QNN（骁龙 HTP v75）仅在 VoxTrans 可用，失败时自动回退 CPU。
/* ================= 语音识别（SenseVoice / Parakeet） ================= */
let PARAKEET_LANGS = new Set(['bg', 'hr', 'cs', 'da', 'nl', 'en', 'et', 'fi', 'fr', 'de', 'el', 'hu', 'it', 'lv', 'lt', 'mt', 'pl', 'pt', 'ro', 'sk', 'sl', 'es', 'sv', 'ru', 'uk']);
let SENSE_LANGS = new Set(['zh-CN', 'zh-TW', 'yue', 'en', 'ja', 'ko']);
function applyAsrRoutingConfig() {
  if (!window.Android || typeof Android.getAsrRoutingConfig !== 'function') return;
  try {
    const txt = Android.getAsrRoutingConfig() || '';
    for (const raw of txt.split(/\r?\n/)) {
      const line = raw.trim();
      if (!line || line.startsWith('#')) continue;
      const eq = line.indexOf('=');
      if (eq <= 0) continue;
      const key = line.slice(0, eq).trim().toLowerCase();
      const list = line.slice(eq + 1).split(',').map(x => x.trim()).filter(Boolean);
      if (!list.length) continue;
      if (key === 'sense') { SENSE_LANGS = new Set(list); }
      else if (key === 'parakeet') { PARAKEET_LANGS = new Set(list); }
    }
  } catch (e) { /* keep defaults */ }
}
function parakeetReady() {
  return !!(parakeetStatus && (parakeetStatus.ready || parakeetStatus.cpuReady || (parakeetStatus.qnnSupported && parakeetStatus.qnnReady)));
}
function parakeetQnnPreferred() {
  if (!(parakeetStatus && parakeetStatus.qnnSupported && parakeetStatus.qnnReady)) return false;
  return !(parakeetStatus.loaded && parakeetStatus.backend === 'cpu');
}
function resolveAsrRoute(lang) {
  const p = parakeetReady();
  const sVoice = !!asrStatus.ready;
  const mode = settings.asrEngine || 'auto';
  const l = lang || '';
  const sSup = SENSE_LANGS.has(l);
  const pSup = PARAKEET_LANGS.has(l);
  if (mode === 'parakeet') {
    if (p && pSup) return 'parakeet';
    if (sVoice && sSup) return 'sensevoice';
    return 'none';
  }
  if (mode === 'sensevoice') {
    if (sVoice && sSup) return 'sensevoice';
    if (p && pSup) return 'parakeet';
    return 'none';
  }
  if (!l) return sVoice ? 'sensevoice' : (p ? 'parakeet' : 'none');
  if (sVoice && sSup) return 'sensevoice';
  if (p && pSup) return 'parakeet';
  return 'none';
}
function asrRouteMissingReason(lang) {
  const l = lang || '';
  const mode = settings.asrEngine || 'auto';
  const sSup = SENSE_LANGS.has(l);
  const pSup = PARAKEET_LANGS.has(l);
  if (mode === 'parakeet' && l && !pSup && sSup) return 'Parakeet 不支持当前语言，请改用 SenseVoice 或切换源语言';
  if (mode === 'sensevoice' && l && !sSup && pSup) return 'SenseVoice 不支持当前语言，请改用 Parakeet 或切换源语言';
  if (l && pSup && !sSup && !parakeetReady()) return '当前语言需要 Parakeet 外语语音模型，请先在设置页下载或导入';
  if ((!l || sSup) && !asrStatus.ready) return '请先在设置页下载或导入 SenseVoice 语音模型';
  if (l && !sSup && !pSup) return '当前语言暂不支持离线语音识别';
  return '没有可用的语音模型，或当前语言不受所选引擎支持';
}
function syncAsrEngineNative() {
  if (window.Android && typeof Android.setAsrEngine === 'function') {
    try { Android.setAsrEngine(settings.asrEngine || 'auto'); } catch (e) { /* ignore */ }
  }
}
function refreshParakeetStatus() {
  if (!window.Android || typeof Android.getParakeetStatus !== 'function') return;
  try {
    const raw = Android.getParakeetStatus();
    if (raw) {
      parakeetStatus = { ...parakeetStatus, ...JSON.parse(raw) };
      if (!parakeetReady() && settings.asrEngine === 'parakeet') {
        settings.asrEngine = 'auto';
        saveSettings();
        syncAsrEngineNative();
      }
      renderParakeetUI();
    }
  } catch (e) { /* ignore */ }
}
function renderParakeetUI() {
  const badge = $('#parakeetBadge');
  const detail = $('#parakeetDetail');
  const ready = parakeetReady();
  const cpuReady = parakeetStatus.cpuReady !== undefined ? !!parakeetStatus.cpuReady : !!parakeetStatus.ready;
  if (badge) {
    badge.dataset.state = cpuReady ? 'ready' : 'stopped';
    badge.textContent = cpuReady ? (parakeetStatus.loaded && parakeetStatus.backend !== 'qnn' ? '已加载' : '已就绪') : '未就绪';
  }
  if (detail) {
    detail.textContent = `Q4_K_M · ${cpuReady ? fmtSize(parakeetStatus.size) : '约 463 MB'} · 25 种欧洲语言`;
  }
  const qnnRow = $('#asrModelParakeetQnn');
  const qnnSupported = !!parakeetStatus.qnnSupported;
  if (qnnRow) qnnRow.hidden = !qnnSupported;
  if (qnnSupported) {
    const qReady = !!parakeetStatus.qnnReady;
    const qBadge = $('#parakeetQnnBadge');
    const qDetail = $('#parakeetQnnDetail');
    if (qBadge) {
      qBadge.dataset.state = qReady ? 'ready' : 'stopped';
      qBadge.textContent = qReady ? (parakeetStatus.qnnLoaded ? '已加载' : (cpuReady ? '已就绪' : '已就绪·无兜底')) : '未就绪';
    }
    if (qDetail) {
      if (qReady) {
        const cache = parakeetStatus.qnnContextReady ? 'NPU 缓存已生成' : '首次加载约 30 秒';
        const fb = cpuReady ? '' : ' · 未装 CPU 兜底模型';
        qDetail.textContent = `QNN · ${fmtSize(parakeetStatus.qnnSize)} · ${cache}${fb} · 勿与 HyTrans Hexagon 同用`;
      } else {
        qDetail.textContent = `QNN · 约 596 MB · ${parakeetStatus.qnnReason || '导入 libencoder.so 等 4 个文件（建议保留 CPU 兜底模型）'}`;
      }
    }
    const qi = $('#btnParakeetQnnImport'), qd = $('#btnParakeetQnnDelete');
    if (qi) { qi.disabled = parakeetTaskBusy; qi.textContent = parakeetTaskBusy ? '处理中…' : (qReady ? '重新导入' : '导入 QNN'); }
    if (qd) {
      qd.hidden = !qReady;
      qd.disabled = parakeetTaskBusy;
      if (qd.dataset.confirm !== '1') qd.textContent = '删除';
    }
  }
  const senseOk = !!asrStatus.ready;
  if (!senseOk && settings.asrEngine === 'sensevoice') {
    settings.asrEngine = 'auto';
    saveSettings();
    syncAsrEngineNative();
  }
  if (!ready && settings.asrEngine === 'parakeet') {
    settings.asrEngine = 'auto';
    saveSettings();
    syncAsrEngineNative();
  }
  const cur = settings.asrEngine || 'auto';
  $$('#asrEngineChips .chip').forEach(btn => {
    const mode = btn.dataset.asrEngine;
    btn.classList.toggle('active', cur === mode);
    if (mode === 'parakeet') {
      btn.disabled = !ready;
      btn.title = ready ? '' : '请先下载或导入 Parakeet 模型';
    } else if (mode === 'sensevoice') {
      btn.disabled = !senseOk;
      btn.title = senseOk ? '' : '请先下载或导入 SenseVoice 模型';
    } else {
      btn.disabled = false;
      btn.title = '';
    }
  });
  const route = resolveAsrRoute(settings.source === 'auto' ? '' : settings.source);
  const routeBadge = $('#asrRouteBadge');
  if (routeBadge) {
    let label;
    const paraLabel = parakeetQnnPreferred() ? 'Parakeet QNN' : 'Parakeet';
    if (cur === 'auto') {
      label = route === 'sensevoice' ? '自动 · SenseVoice' : route === 'parakeet' ? '自动 · ' + paraLabel : '自动';
    } else {
      label = cur === 'parakeet' ? paraLabel : 'SenseVoice';
    }
    routeBadge.textContent = label;
    routeBadge.dataset.state = route === 'none' ? 'stopped' : 'ready';
  }
  const engDetail = $('#asrEngineDetail');
  if (engDetail) {
    const paraText = parakeetQnnPreferred()
      ? (cpuReady ? 'Parakeet（骁龙 QNN NPU 优先，CPU 兜底）' : 'Parakeet（骁龙 QNN NPU，未装 CPU 兜底模型）')
      : (qnnSupported ? 'Parakeet（CPU，可导入 QNN 模型启用 NPU）' : 'Parakeet（CPU）');
    engDetail.textContent = cur === 'auto'
      ? '自动：中/英/日韩粤 SenseVoice，其他欧洲语言 ' + paraText
      : cur === 'parakeet'
        ? paraText + '：25 种欧洲语言（不支持中/日/韩）'
        : 'SenseVoice：中/英/日/韩/粤';
  }
  const rowSense = $('#asrModelSense');
  const rowPara = $('#asrModelParakeet');
  const rowQnn = $('#asrModelParakeetQnn');
  if (rowSense) rowSense.classList.toggle('active', route === 'sensevoice');
  if (rowPara) rowPara.classList.toggle('active', route === 'parakeet' && !parakeetQnnPreferred());
  if (rowQnn) rowQnn.classList.toggle('active', route === 'parakeet' && parakeetQnnPreferred());
  updateAsrTaskButtons();
  if (typeof icUpdateEngineLabels === 'function') icUpdateEngineLabels();
}
function updateParakeetProgress(e) {
  parakeetTaskBusy = true;
  updateAsrTaskButtons();
  const wrap = $('#parakeetProgressWrap');
  const bar = $('#parakeetProgressBar');
  const txt = $('#parakeetProgressText');
  if (!wrap) return;
  wrap.hidden = false;
  const pct = e.progress >= 0 ? e.progress : 0;
  if (bar) bar.style.width = Math.max(0, Math.min(100, pct)) + '%';
  if (txt) txt.textContent = transferProgressText(e, 'parakeet', 'Parakeet 模型');
}
function hideParakeetProgress() {
  const wrap = $('#parakeetProgressWrap');
  if (wrap) wrap.hidden = true;
}
function refreshAsrStatus() {
  if (!window.Android || typeof Android.getAsrStatus !== 'function') return;
  try {
    const raw = Android.getAsrStatus();
    if (raw) {
      asrStatus = { ...asrStatus, ...JSON.parse(raw) };
      renderAsrUI();
    }
  } catch (e) { /* ignore */ }
}
function renderAsrUI() {
  const badge = $('#asrBadge');
  const detail = $('#asrDetail');
  const ready = !!asrStatus.ready;
  if (badge) {
    badge.dataset.state = ready ? 'ready' : 'stopped';
    badge.textContent = ready ? (asrStatus.loaded ? '已加载' : '已就绪') : '未就绪';
  }
  if (detail) {
    detail.textContent = `int8 · ${ready ? fmtSize(asrStatus.modelSize) : '约 229 MB'} · 中/英/日/韩/粤`;
  }
  updateAsrTaskButtons();
  renderParakeetUI();
}
function updateAsrProgress(e) {
  asrTaskBusy = true;
  updateAsrTaskButtons();
  const wrap = $('#asrProgressWrap');
  const bar = $('#asrProgressBar');
  const txt = $('#asrProgressText');
  if (!wrap) return;
  wrap.hidden = false;
  const pct = e.progress >= 0 ? e.progress : 0;
  if (bar) bar.style.width = Math.max(0, Math.min(100, pct)) + '%';
  if (txt) txt.textContent = transferProgressText(e, 'asr', '语音模型');
}
function hideAsrProgress() {
  const wrap = $('#asrProgressWrap');
  if (wrap) wrap.hidden = true;
}
function clearVoiceTimer() {
  if (voiceTimer) { clearInterval(voiceTimer); voiceTimer = null; }
}
function startVoiceTimer() {
  clearVoiceTimer();
  voiceStartAt = Date.now();
  const tick = () => {
    if (!voicePanelOpen || voiceUiState !== 'recording') return;
    const sec = Math.floor((Date.now() - voiceStartAt) / 1000);
    const st = $('#voiceStatus');
    if (st) st.textContent = `正在聆听… 00:${String(sec).padStart(2, '0')}（点击麦克风结束）`;
    if (sec >= 60) {
      voiceUiState = 'processing';
      setMicClass('busy');
      if (window.Android) Android.stopVoiceInput();
    }
  };
  tick();
  voiceTimer = setInterval(tick, 250);
}
function setMicClass(cls) {
  const mic = $('#micBtn');
  if (mic) mic.className = 'mic-btn' + (cls ? ' ' + cls : '');
}
function setVoiceStatus(text) {
  const st = $('#voiceStatus');
  if (st) st.textContent = text;
}
function showVoiceError(msg) {
  const err = $('#voiceError');
  if (!err) return;
  if (msg) { err.hidden = false; err.textContent = msg; }
  else { err.hidden = true; err.textContent = ''; }
}
function setVoicePartial(text) {
  const el = $('#voicePartial');
  if (!el) return;
  if (text) {
    el.hidden = false;
    el.textContent = text;
    followScrollBottom(el);
  } else {
    el.hidden = true;
    el.textContent = '';
  }
}
function handleAsrPartial(e) {
  if (!voicePanelOpen) return;
  const text = (e.text || '').trim();
  if (!text) return;
  setVoicePartial(text);
  setVoiceStatus(voiceUiState === 'recording'
    ? `正在聆听… 已转写 ${text.length} 字`
    : `正在识别… 已转写 ${text.length} 字`);
}
function handleIntercomAsrPartial(e) {
  if (intercom.phase === 'idle') return;
  const side = e.side || intercom.side;
  const text = (e.text || '').trim();
  if (!side || !text) return;
  icSetText(side, text, { streaming: true });
  icSetStatus(side, '正在识别…');
}
function openVoicePanel() {
  if (!window.Android) { toast('请在 Android App 中使用语音输入'); return; }
  const langHint = settings.source === 'auto' ? '' : settings.source;
  const route = resolveAsrRoute(langHint);
  if (route === 'none') {
    toast(asrRouteMissingReason(langHint));
    switchTab('settings');
    return;
  }
  const engLabel = $('#voiceEngineLabel');
  if (engLabel) engLabel.textContent = route === 'parakeet' ? (parakeetQnnPreferred() ? 'Parakeet TDT 0.6B v3 · QNN NPU' : 'Parakeet TDT 0.6B v3 · CPU') : 'SenseVoice-Small';
  voicePanelOpen = true;
  voiceIgnoreResult = false;
  voiceUiState = 'starting';
  setVoicePartial('');
  const mask = $('#voiceMask');
  if (mask) mask.hidden = false;
  showVoiceError('');
  setMicClass('busy');
  setVoiceStatus('正在请求麦克风权限…');
  try {
    if (typeof Android.setAsrEngine === 'function') Android.setAsrEngine(settings.asrEngine || 'auto');
    if (typeof Android.setAsrLang === 'function') Android.setAsrLang(langHint);
    prewarmAsrLang(langHint);
    Android.startVoiceInput();
  } catch (e) { handleAsrError(String(e)); }
}
function closeVoicePanel(silent) {
  const wasActive = (voiceUiState === 'recording' || voiceUiState === 'starting');
  voicePanelOpen = false;
  clearVoiceTimer();
  const mask = $('#voiceMask');
  if (mask) mask.hidden = true;
  showVoiceError('');
  if (!silent) {
    voiceIgnoreResult = true;
    if (window.Android && (wasActive || voiceUiState === 'processing')) {
      try { Android.cancelVoiceInput(); } catch (e) { /* ignore */ }
    }
  }
  voiceUiState = 'idle';
  setMicClass('');
  setVoicePartial('');
  setVoiceStatus('点击麦克风开始说话');
}
function toggleVoiceMic() {
  if (!voicePanelOpen) return;
  if (voiceUiState === 'recording') {
    voiceUiState = 'processing';
    clearVoiceTimer();
    setMicClass('busy');
    setVoiceStatus('正在结束录音并识别…');
    if (window.Android) Android.stopVoiceInput();
  } else if (voiceUiState === 'idle' || voiceUiState === 'error') {
    voiceUiState = 'starting';
    showVoiceError('');
    setMicClass('busy');
    setVoiceStatus('正在准备麦克风…');
    if (window.Android) Android.startVoiceInput();
  }
}
function handleAsrState(state) {
  if (state === 'recording') {
    voiceUiState = 'recording';
    setMicClass('recording');
    startVoiceTimer();
  } else if (state === 'loading') {
    voiceUiState = 'processing';
    clearVoiceTimer();
    setMicClass('busy');
    if (voicePanelOpen) setVoiceStatus('首次使用，正在加载语音模型…');
  } else if (state === 'processing') {
    voiceUiState = 'processing';
    clearVoiceTimer();
    setMicClass('busy');
    if (voicePanelOpen) setVoiceStatus('正在识别语音…');
  } else if (state === 'requesting') {
    voiceUiState = 'starting';
    setMicClass('busy');
    if (voicePanelOpen) setVoiceStatus('请在系统弹窗中允许使用麦克风…');
  } else if (state === 'idle') {
    if (voiceUiState === 'processing' || voiceUiState === 'starting') {
      voiceUiState = 'idle';
      setMicClass('');
      if (voicePanelOpen) setVoiceStatus('点击麦克风开始说话');
    }
  }
}
function handleAsrResult(e) {
  clearVoiceTimer();
  if (voiceIgnoreResult) { voiceIgnoreResult = false; return; }
  const text = (e.text || '').trim();
  voicePanelOpen = false;
  const mask = $('#voiceMask');
  if (mask) mask.hidden = true;
  voiceUiState = 'idle';
  setMicClass('');
  setVoicePartial('');
  setVoiceStatus('点击麦克风开始说话');
  if (!text) {
    toast('没有识别到文字，请靠近麦克风重试');
    return;
  }
  const ta = $('#inputText');
  if (ta) ta.value = text;
  updateCharCount();
  switchTab('translate');
  const sec = ((e.elapsedMs || 0) / 1000).toFixed(1);
  const engName = e.engine === 'parakeet' ? (e.backend === 'qnn' ? 'Parakeet QNN' : 'Parakeet') : 'SenseVoice';
  lastAsrPerf = { engine: e.engine || 'sensevoice', backend: e.backend || '', elapsedMs: e.elapsedMs || 0, audioMs: e.audioMs || 0, streamed: !!e.streamed, threads: e.threads || 0 };
  renderAsrPerf();
  refreshAsrStatus();
  refreshParakeetStatus();
  toast(`语音识别完成（${engName} · ${sec}s）`);
  if (settings.autoTranslateVoice) setTimeout(() => { doTranslate(); }, 150);
}
function handleAsrError(msg) {
  clearVoiceTimer();
  let text = msg || '语音识别失败';
  if (text.includes('模型下载失败')) text += '（可改用「导入」本地导入）';
  if (!voicePanelOpen) {
    // 语音面板已关闭（取消/已离开）时迟到的错误：只复位状态，不弹 toast、不进入 error 态
    voiceIgnoreResult = false;
    voiceUiState = 'idle';
    setVoicePartial('');
    setMicClass('');
    return;
  }
  if (voiceIgnoreResult) { voiceIgnoreResult = false; return; }
  voiceUiState = 'error';
  setVoicePartial('');
  setMicClass('');
  setVoiceStatus('未能完成识别');
  showVoiceError(text);
  toast(text, 3200);
}
function handleFileText(e) {
  const text = e.text || '';
  if (pendingPickTarget === 'doc') {
    pendingPickTarget = 'translate';
    setDocFile(e.name || '文档', text, e.kind || 'text');
    switchTab('doc');
    setDocSubTab('doc');
    if (text) toast('已读取：' + (e.name || '文档') + '，共 ' + text.length + ' 字');
    return;
  }
  pendingPickTarget = 'translate';
  const ta = $('#inputText');
  if (!ta) return;
  ta.value = text;
  updateCharCount();
  switchTab('translate');
  if (window.Android && Android.setKeepAwake) { /* noop */ }
  if (text.length > 5000) toast('文本较长（' + text.length + ' 字），建议改用「文档/OCR」页分段翻译', 3000);
  else toast('已导入：' + (e.name || '文本'));
}

// 局域网翻译服务：开关、端口与地址展示、示例命令复制（免鉴权，仅同一局域网可访问）。
// 真实 HTTP 服务由原生 LanServerService 提供，本段经 Android.getLanServerStatus / setLanServerEnabled 等接口同步状态。

/* ================= 悬浮翻译（文档/OCR 页「悬浮翻译」子页） ================= */
// 悬浮球由原生 FloatingTranslateService 提供：单击识别并翻译屏幕文字、再次单击重新翻译、双击显示/隐藏译文、长按打开设置。
// 开关放在文档/OCR 页的「悬浮翻译」子页（与图片 OCR 平级）；语言/风格/术语表与当前设置保持同步，经 Android.setFloatingTranslateConfig 写入；
// 译文底色（浅色/深色，全屏统一）经 Android.setFloatingTranslateBgTheme 写入，与长按悬浮球设置面板双向同步。
function floatPushConfig() {
  if (!window.Android || typeof Android.setFloatingTranslateConfig !== 'function') return;
  try {
    const src = settings.source || 'auto';
    const tgt = settings.target || 'en';
    let style = 'general';
    if (settings.style && settings.style !== 'general') {
      style = (typeof getStyleName === 'function' ? getStyleName() : settings.style) || 'general';
    }
    const g = (glossary || []).filter(x => x && x.src && x.dst).slice(0, 40).map(x => ({ src: x.src, dst: x.dst }));
    Android.setFloatingTranslateConfig(src, tgt, style, JSON.stringify(g));
  } catch (e) { /* ignore */ }
}
function refreshFloatStatus() {
  if (!window.Android || typeof Android.getFloatingTranslateStatus !== 'function') return;
  try {
    const raw = Android.getFloatingTranslateStatus();
    if (raw) { floatStatus = JSON.parse(raw); renderFloatTranslate(); }
  } catch (e) { /* ignore */ }
}
function renderFloatTranslate() {
  const card = $('#floatTranslateCard');
  if (!card) return;
  const s = floatStatus || {};
  const sw = $('#floatTranslateSwitch'), st = $('#floatTranslateStatus'), err = $('#floatTranslateError');
  const bgTheme = s.bgTheme === 'dark' ? 'dark' : 'light';
  $$('#floatBgChips .chip').forEach(b => {
    const on = b.dataset.floatBg === bgTheme;
    b.classList.toggle('active', on);
    b.setAttribute('aria-pressed', on ? 'true' : 'false');
  });
  const on = !!(s.enabled || s.running || s.starting);
  if (floatStopping) {
    if (!on) floatStopping = false;
    else {
      if (sw) { sw.checked = false; sw.disabled = true; }
      if (st) st.textContent = '正在停止悬浮翻译…';
      return;
    }
  }
  if (floatBusy) {
    if (on || s.error) floatBusy = false;
    else {
      if (sw) { sw.checked = true; sw.disabled = true; }
      if (st) st.textContent = '正在准备翻译引擎并申请权限…';
      return;
    }
  }
  if (sw) { sw.checked = on; sw.disabled = false; }
  let text = '未开启 · 单击悬浮球识别并翻译屏幕文字';
  if (s.starting) text = '正在启动悬浮翻译…';
  else if (s.running) {
    if (s.translating) text = '运行中 · 正在识别/翻译…';
    else if (s.hasTranslation) {
      text = `运行中 · 已翻译 ${s.count || 0} 处 · 译文${s.visible ? '已显示' : '已隐藏'}（双击悬浮球切换）`;
      const trunc = Number(s.truncated) || 0;
      if (trunc > 0) text += ` · ${trunc} 处未完整显示，长按悬浮球查看全文`;
    }
    else text = '运行中 · 单击悬浮球翻译，双击显示/隐藏译文';
    if (s.engineReady === false) text += ' · 翻译引擎未就绪';
  }
  if (st) st.textContent = text;
  if (err) {
    const msg = s.error || '';
    err.textContent = msg;
    err.hidden = !msg;
  }
}
function onFloatBgSelect(theme) {
  const next = theme === 'dark' ? 'dark' : 'light';
  if (!window.Android || typeof Android.setFloatingTranslateBgTheme !== 'function') {
    toast('请在 App 中打开此页面'); return;
  }
  try {
    Android.setFloatingTranslateBgTheme(next);
  } catch (e) {
    toast('设置失败：' + e); return;
  }
  floatStatus = Object.assign({}, floatStatus || {}, { bgTheme: next });
  renderFloatTranslate();
  refreshFloatStatus();
}
async function onFloatSwitchToggle(checked) {
  if (!window.Android || typeof Android.setFloatingTranslateEnabled !== 'function') {
    toast('请在 App 中打开此页面'); renderFloatTranslate(); return;
  }
  const sw = $('#floatTranslateSwitch');
  const st = $('#floatTranslateStatus');
  if (!checked) {
    floatStopping = true;
    if (sw) sw.disabled = true;
    if (st) st.textContent = '正在停止悬浮翻译…';
    Android.setFloatingTranslateEnabled(false);
    setTimeout(() => { if (floatStopping) { floatStopping = false; refreshFloatStatus(); } }, 3000);
    return;
  }
  if (!currentModel) { toast('请先在设置页导入并加载翻译模型'); renderFloatTranslate(); return; }
  if (!ocrStatus || !ocrStatus.ready) { toast('请先下载或导入 PP-OCRv6 OCR 模型'); renderFloatTranslate(); return; }
  floatBusy = true;
  if (sw) sw.disabled = true;
  if (st) st.textContent = '正在准备翻译引擎…';
  try {
    await ensureEngineReady();
  } catch (e) {
    floatBusy = false;
    toast((e && e.message) ? e.message : '翻译引擎未就绪');
    renderFloatTranslate();
    return;
  }
  floatPushConfig();
  try { Android.setFloatingTranslateEnabled(true); }
  catch (e) { floatBusy = false; toast('开启失败：' + e); renderFloatTranslate(); return; }
  renderFloatTranslate();
  // 权限弹窗/录屏授权期间等待原生状态事件；超时后恢复可操作状态
  setTimeout(() => { if (floatBusy) { floatBusy = false; refreshFloatStatus(); } }, 20000);
}
function bindFloatEvents() {
  const sw = $('#floatTranslateSwitch');
  if (sw) sw.addEventListener('change', () => onFloatSwitchToggle(sw.checked));
  const chips = $('#floatBgChips');
  if (chips) chips.addEventListener('click', ev => {
    const btn = ev.target && ev.target.closest ? ev.target.closest('.chip[data-float-bg]') : null;
    if (btn) onFloatBgSelect(btn.dataset.floatBg);
  });
}
function onFloatingStatusEvent(data) {
  floatStatus = data || null;
  renderFloatTranslate();
}

/* ================= 局域网翻译服务 ================= */
function lanPrimaryInfo() {
  const s = lanServer || {};
  const addrs = Array.isArray(s.addresses) ? s.addresses : [];
  const first = addrs[0] || null;
  return {
    webui: s.webui || (first && first.webui) || '',
    apiBase: s.apiBase || (first && first.apiBase) || '',
    addresses: addrs
  };
}
function refreshLanStatus() {
  if (!window.Android || typeof Android.getLanServerStatus !== 'function') return;
  try {
    const raw = Android.getLanServerStatus();
    if (raw) { lanServer = JSON.parse(raw); renderLanServer(); }
  } catch (e) { /* ignore */ }
}
function lanCopy(text, label) {
  if (!text) { toast('暂无可复制内容'); return; }
  if (window.Android && typeof Android.copyText === 'function') { Android.copyText(text); return; }
  try {
    if (navigator.clipboard) navigator.clipboard.writeText(text);
    toast('已复制' + (label || ''));
  } catch (e) { toast('复制失败，请长按手动复制'); }
}
function renderLanServer() {
  const card = $('#lanServerCard');
  if (!card) return;
  const s = lanServer || {};
  const addrs = Array.isArray(s.addresses) ? s.addresses : [];
  const status = $('#lanStatus'), errEl = $('#lanError'), body = $('#lanBody'), sw = $('#lanServerSwitch');
  const on = !!(s.enabled || s.running || s.starting);
  if (lanStopping) {
    if (!on) lanStopping = false;
    else {
      if (sw) { sw.checked = false; sw.disabled = true; }
      if (status) status.textContent = '正在停止服务…';
      return;
    }
  }
  if (lanBusy) {
    if (on || (s.error && !s.starting)) {
      lanBusy = false;
    } else {
      if (sw) { sw.checked = true; sw.disabled = true; }
      if (status) status.textContent = '正在准备，请稍候…';
      return;
    }
  }
  if (sw) {
    sw.checked = on;
    if (!on && !addrs.length) { sw.disabled = true; sw.title = '请先连接 Wi-Fi 或开启热点'; }
    else { sw.disabled = false; sw.title = '一个开关同时提供 WebUI 与 API'; }
  }
  let text = '未开启 · 一个开关同时提供 WebUI 与 API';
  if (s.starting) text = '正在启动…';
  else if (s.running) {
    const st = s.stats || {};
    text = `运行中 · 端口 ${s.port} · 请求 ${st.requests || 0} · 队列 ${st.queued || 0}`;
    if (!addrs.length) text += ' · 未检测到局域网地址';
    if (s.engineReady === false) text += ' · 引擎未就绪';
  } else if (!addrs.length) {
    text = '未开启 · 未检测到局域网地址，请先连接 Wi-Fi 或开启热点';
  }
  if (status) status.textContent = text;
  if (errEl) {
    const err = s.error || '';
    errEl.textContent = err;
    errEl.hidden = !err;
  }
  if (body) body.hidden = !(s.running || s.starting || s.enabled);
  const p = lanPrimaryInfo();
  const keyEnabled = !!(s.apiKeyEnabled && s.apiKey);
  const withKey = (url) => (url && keyEnabled) ? url + '#key=' + encodeURIComponent(s.apiKey) : url;
  const webEl = $('#lanWebui'), apiEl = $('#lanApi'), curlEl = $('#lanCurl');
  if (webEl) webEl.textContent = withKey(p.webui) || '—';
  if (apiEl) apiEl.textContent = p.apiBase || '—';
  if (curlEl) {
    const base = p.apiBase || 'http://<设备IP>:<端口>/v1';
    const auth = keyEnabled ? ` -H "Authorization: Bearer ${s.apiKey}"` : '';
    curlEl.textContent = `curl -s "${base}/translate" -H "Content-Type: application/json"${auth} -d '{"text":"你好","target":"en"}'`;
  }
  const keyToggle = $('#lanApiKeyToggle');
  if (keyToggle) keyToggle.checked = !!s.apiKeyEnabled;
  const keyBox = $('#lanKeyBox');
  if (keyBox) keyBox.hidden = !s.apiKeyEnabled;
  const keyVal = $('#lanApiKeyVal');
  if (keyVal) keyVal.textContent = s.apiKeyEnabled ? (s.apiKey || '—') : '—';
  const portEl = $('#lanPort');
  if (portEl) {
    if (document.activeElement !== portEl) portEl.value = (s.port || (appVariant === 'voxnexus' ? 8081 : 8080));
    portEl.disabled = !!on;
  }
  const idleEl = $('#lanIdleToggle');
  if (idleEl) idleEl.checked = (s.idleStopMin === undefined ? 30 : s.idleStopMin) > 0;
  const addrBox = $('#lanAddresses');
  if (addrBox) {
    if (addrs.length > 1) {
      addrBox.hidden = false;
      addrBox.innerHTML = '';
      addrs.forEach((a) => {
        const row = document.createElement('div');
        row.className = 'lan-addr';
        const label = document.createElement('span');
        label.textContent = `${a.label || a.iface} · `;
        const web = document.createElement('code');
        web.textContent = a.webui;
        const b1 = document.createElement('button');
        b1.type = 'button'; b1.className = 'text-btn'; b1.textContent = '复制 WebUI';
        b1.addEventListener('click', () => lanCopy(withKey(a.webui), ' WebUI 地址'));
        const b2 = document.createElement('button');
        b2.type = 'button'; b2.className = 'text-btn'; b2.textContent = '复制 API';
        b2.addEventListener('click', () => lanCopy(a.apiBase, ' API 地址'));
        row.appendChild(label); row.appendChild(web); row.appendChild(b1); row.appendChild(b2);
        addrBox.appendChild(row);
      });
    } else {
      addrBox.hidden = true;
      addrBox.innerHTML = '';
    }
  }
}
// 通用确认弹窗（开启服务前风险确认等）
function lanAskConfirm(title, text, okLabel, onOk) {
  const mask = $('#lanConfirmMask');
  if (!mask) { if (onOk) onOk(); return; }
  $('#lanConfirmTitle').textContent = title;
  $('#lanConfirmText').textContent = text;
  $('#btnLanConfirmOk').textContent = okLabel || '确认';
  mask.hidden = false;
  window.__lanConfirmAction = onOk;
  window.__lanConfirmCancel = () => { mask.hidden = true; renderLanServer(); };
}
async function onLanSwitchToggle(checked) {
  if (!window.Android || typeof Android.setLanServerEnabled !== 'function') {
    toast('请在 App 中打开此页面'); renderLanServer(); return;
  }
  const sw = $('#lanServerSwitch');
  if (!checked) {
    lanStopping = true;
    if (sw) sw.disabled = true;
    const stEl = $('#lanStatus');
    if (stEl) stEl.textContent = '正在停止服务…';
    Android.setLanServerEnabled(false);
    setTimeout(() => { if (lanStopping) { lanStopping = false; refreshLanStatus(); } }, 3000);
    return;
  }
  if (!currentModel) {
    toast('请先在设置页导入并加载翻译模型');
    renderLanServer();
    return;
  }
  lanBusy = true;
  if (sw) sw.disabled = true;
  const stEl = $('#lanStatus');
  if (stEl) stEl.textContent = '正在准备翻译引擎…';
  try {
    await ensureEngineReady();
  } catch (e) {
    lanBusy = false;
    toast((e && e.message) ? e.message : '翻译引擎未就绪');
    renderLanServer();
    return;
  }
  lanBusy = false;
  if (stEl) stEl.textContent = '正在开启服务…';
  const doEnable = () => {
    lanBusy = true;
    try { Android.setLanServerEnabled(true); }
    catch (e) { lanBusy = false; toast('开启失败：' + e); renderLanServer(); return; }
    setTimeout(() => { if (lanBusy) { lanBusy = false; refreshLanStatus(); } }, 2500);
  };
  if (!lanRiskAcked) {
    lanAskConfirm(
      '开启局域网翻译服务',
      '开启后，同一 Wi-Fi 或热点内的其他设备可通过浏览器（WebUI）与 API 访问本机翻译服务。当前为 HTTP 明文传输，请仅在可信局域网使用，切勿在公共 Wi-Fi 开启。可在下方开启「访问保护（API Key）」限制未授权访问。',
      '确认开启',
      () => { lanRiskAcked = true; doEnable(); }
    );
  } else {
    doEnable();
  }
}
function bindLanEvents() {
  const sw = $('#lanServerSwitch');
  if (sw) sw.addEventListener('change', () => onLanSwitchToggle(sw.checked));
  const bindClick = (id, fn) => { const el = $(id); if (el) el.addEventListener('click', fn); };
  bindClick('#btnCopyLanWebui', () => {
    const s = lanServer || {};
    const p = lanPrimaryInfo();
    const url = (s.apiKeyEnabled && s.apiKey && p.webui) ? p.webui + '#key=' + encodeURIComponent(s.apiKey) : p.webui;
    lanCopy(url, ' WebUI 地址');
  });
  bindClick('#btnCopyLanApi', () => lanCopy(lanPrimaryInfo().apiBase, ' API 地址'));
  bindClick('#btnCopyLanCurl', () => lanCopy(($('#lanCurl') && $('#lanCurl').textContent) || '', '示例命令'));
  const keyToggle = $('#lanApiKeyToggle');
  if (keyToggle) keyToggle.addEventListener('change', () => {
    if (!window.Android || typeof Android.setLanApiKeyEnabled !== 'function') {
      toast('请在 App 中操作'); renderLanServer(); return;
    }
    try {
      const r = JSON.parse(Android.setLanApiKeyEnabled(keyToggle.checked));
      if (!r || !r.ok) { toast((r && r.error) || '设置失败'); renderLanServer(); return; }
      toast(r.enabled ? '已开启访问保护，/v1/* 需要 API Key' : '已关闭访问保护，局域网免密钥直连');
      refreshLanStatus();
    } catch (e) { toast('设置失败：' + e); renderLanServer(); }
  });
  bindClick('#btnLanKeyCopy', () => lanCopy((lanServer && lanServer.apiKey) || '', ' API Key'));
  bindClick('#btnLanKeyRegen', () => {
    if (!window.Android || typeof Android.regenerateLanApiKey !== 'function') { toast('请在 App 中操作'); return; }
    lanAskConfirm('重新生成 API Key', '生成后旧密钥立即失效，已保存旧密钥的客户端/WebUI 需要重新填写新密钥。', '重新生成', () => {
      try {
        const r = JSON.parse(Android.regenerateLanApiKey());
        if (!r || !r.ok) { toast((r && r.error) || '生成失败'); return; }
        toast('已生成新的 API Key');
        refreshLanStatus();
      } catch (e) { toast('生成失败：' + e); }
    });
  });
  const portEl = $('#lanPort');
  if (portEl) portEl.addEventListener('change', () => {
    if (!window.Android || typeof Android.setLanServerPort !== 'function') return;
    const p = parseInt(portEl.value, 10);
    if (!(p >= 1024 && p <= 65535)) { toast('端口范围为 1024–65535'); renderLanServer(); return; }
    try {
      const r = JSON.parse(Android.setLanServerPort(p));
      if (!r || !r.ok) { toast((r && r.error) || '修改端口失败'); renderLanServer(); return; }
      toast('端口已改为 ' + r.port);
      refreshLanStatus();
    } catch (e) { toast('修改端口失败：' + e); renderLanServer(); }
  });
  const idleEl = $('#lanIdleToggle');
  if (idleEl) idleEl.addEventListener('change', () => {
    if (!window.Android || typeof Android.setLanIdleStopMin !== 'function') return;
    try { Android.setLanIdleStopMin(idleEl.checked ? 30 : 0); refreshLanStatus(); } catch (e) { /* ignore */ }
  });
  const mask = $('#lanConfirmMask');
  if (mask) {
    bindClick('#btnLanConfirmCancel', () => { mask.hidden = true; if (window.__lanConfirmCancel) window.__lanConfirmCancel(); });
    mask.addEventListener('click', ev => {
      if (ev.target === ev.currentTarget) { mask.hidden = true; if (window.__lanConfirmCancel) window.__lanConfirmCancel(); }
    });
    bindClick('#btnLanConfirmOk', () => {
      mask.hidden = true;
      const fn = window.__lanConfirmAction;
      window.__lanConfirmAction = null;
      if (fn) fn();
    });
  }
}

/* ================= 事件绑定 ================= */
// 集中绑定全部 DOM 事件（导航、各页按钮、弹窗遮罩关闭等）。
function bindEvents() {
  // 底部导航
  $('#bottomNav').addEventListener('click', ev => {
    const btn = ev.target.closest('.nav-item');
    if (btn && btn.dataset.tab) switchTab(btn.dataset.tab);
  });
  const docSubTabs = $('#docSubTabs');
  if (docSubTabs) docSubTabs.addEventListener('click', ev => {
    const btn = ev.target.closest('.sub-tab');
    if (!btn) return;
    setDocSubTab(btn.dataset.subtab);
  });
  // 引擎 pill 与首页引导条：跳到设置页对应卡片
  $('#enginePill').addEventListener('click', goToModelSettings);
  const modelGuide = $('#modelGuide');
  if (modelGuide) modelGuide.addEventListener('click', goToModelSettings);

  // 语言
  $('#sourceLang').addEventListener('change', e => { settings.source = e.target.value; saveSettings(); renderParakeetUI(); syncOcrLangUI(); });
  $('#targetLang').addEventListener('change', e => { settings.target = e.target.value; saveSettings(); syncOcrLangUI(); });
  $('#btnSwap').addEventListener('click', () => {
    if (settings.source === 'auto') { toast('源语言为自动识别，无法互换'); return; }
    const s = settings.source;
    settings.source = settings.target;
    settings.target = s === 'zh-CN' ? 'en' : s;
    syncLanguageUI();
    saveSettings();
  });

  // 输入
  const ta = $('#inputText');
  ta.addEventListener('input', updateCharCount);
  $('#btnClearInput').addEventListener('click', () => {
    ta.value = '';
    updateCharCount();
    currentResult = '';
    lastSourceText = '';
    const oc = $('#outputCard');
    if (oc) oc.hidden = true;
    const ot = $('#outputText');
    if (ot) { ot.textContent = ''; ot.hidden = false; }
    const bi = $('#outputBilingual');
    if (bi) { bi.hidden = true; bi.innerHTML = ''; }
  });
  $('#btnPickText').addEventListener('click', () => {
    pendingPickTarget = 'translate';
    if (window.Android) Android.pickTextFile(); else toast('请在 App 中使用');
  });
  $('#btnVoice').addEventListener('click', openVoicePanel);
  $('#micBtn').addEventListener('click', toggleVoiceMic);
  $('#btnVoiceClose').addEventListener('click', () => closeVoicePanel(false));
  $('#voiceMask').addEventListener('click', ev => {
    if (ev.target === ev.currentTarget) closeVoicePanel(false);
  });

  // 风格
  $('#styleChips').addEventListener('click', ev => {
    const btn = ev.target.closest('.chip');
    if (!btn) return;
    settings.style = btn.dataset.style;
    saveSettings();
    applyStyleUI();
    floatPushConfig();
  });
  const cs = $('#customStyle');
  cs.addEventListener('input', () => { settings.customStyle = cs.value; saveSettings(); floatPushConfig(); });
  cs.addEventListener('change', () => { settings.customStyle = cs.value; saveSettings(); floatPushConfig(); });

  // 翻译按钮
  $('#btnTranslate').addEventListener('click', doTranslate);
  $('#btnStop').addEventListener('click', stopTranslate);

  // 输出视图：仅译文 / 原文对照（对照按句或段对齐，数量不一致时按比例归并）
  const outView = $('#outViewChips');
  if (outView) outView.addEventListener('click', ev => {
    const btn = ev.target.closest('.chip');
    if (!btn) return;
    settings.outView = btn.dataset.outView === 'bilingual' ? 'bilingual' : 'translated';
    saveSettings();
    renderOutputView();
  });

  // 输出操作
  document.querySelector('.output-actions').addEventListener('click', ev => {
    const btn = ev.target.closest('[data-out]');
    if (!btn) return;
    const text = $('#outputText').textContent || '';
    const act = btn.dataset.out;
    if (act === 'copy') { if (window.Android) Android.copyText(text); else { try { navigator.clipboard.writeText(text); toast('已复制'); } catch (e) { toast('复制失败'); } } }
    else if (act === 'share') { if (window.Android) Android.shareText(text); }
    else if (act === 'speak') { if (window.Android) Android.speak(text, getTargetLang().tts); }
    else if (act === 'stopSpeak') { if (window.Android) Android.stopSpeak(); }
  });

  // 文档
  $('#btnDocPick').addEventListener('click', () => {
    pendingPickTarget = 'doc';
    if (window.Android) Android.pickTextFile(); else toast('请在 App 中使用');
  });
  $('#btnDocTranslate').addEventListener('click', startDocTranslate);
  $('#btnDocStop').addEventListener('click', stopDocTranslate);
  $('#btnDocClear').addEventListener('click', clearDoc);
  $('#btnDocCopy').addEventListener('click', () => {
    if (!window.Android) return;
    Android.copyText(buildDocPlainOutput(docState.bilingualExport) || docState.output || '');
  });
  $('#btnDocShare').addEventListener('click', () => {
    if (!window.Android) return;
    Android.shareText(buildDocPlainOutput(docState.bilingualExport) || docState.output || '');
  });
  const docExportWrap = $('#docExportModeChips');
  if (docExportWrap) docExportWrap.addEventListener('click', ev => {
    const btn = ev.target.closest('.chip');
    if (!btn) return;
    docState.bilingualExport = btn.dataset.docExportMode === 'bilingual';
    syncDocExportModeChips();
  });
  $('#btnDocExport').addEventListener('click', () => {
    const content = buildDocPlainOutput(docState.bilingualExport);
    if (!content.trim()) { toast('还没有译文可导出'); return; }
    if (!window.Android) { toast('请在 App 中使用'); return; }
    const base = (docState.name || '文档').replace(/\.[^.]+$/, '');
    const suffix = docState.bilingualExport ? '_双语' : '_译文';
    const fname = `${base}${suffix}_${getTargetLang().zh}.txt`;
    Android.exportText(fname, content);
  });
  $('#btnDocExportDocx').addEventListener('click', () => {
    const pairs = buildDocPairs();
    if (!pairs.some(p => p.tgt)) { toast('还没有译文可导出'); return; }
    if (!window.Android) { toast('请在 App 中使用'); return; }
    const base = (docState.name || '文档').replace(/\.[^.]+$/, '');
    const suffix = docState.bilingualExport ? '_双语' : '_译文';
    const fname = `${base}${suffix}_${getTargetLang().zh}.docx`;
    if (Android.exportDocx) {
      Android.exportDocx(fname, JSON.stringify(pairs), !!docState.bilingualExport);
    } else {
      toast('当前版本不支持导出 DOCX');
    }
  });

  // 术语
  $('#btnAddTerm').addEventListener('click', addTerm);
  $('#termDst').addEventListener('keydown', ev => { if (ev.key === 'Enter') { ev.preventDefault(); addTerm(); } });
  $('#glossaryList').addEventListener('click', ev => {
    const btn = ev.target.closest('[data-term-del]');
    if (!btn) return;
    const i = Number(btn.dataset.termDel);
    if (isNaN(i)) return;
    glossary.splice(i, 1);
    saveJson(LS_GLOSSARY, glossary);
    renderGlossary();
    floatPushConfig();
  });

  // 输出视图切换（仅译文 / 原文对照）在下方绑定；翻译记录不再落盘（仅本次会话保留）。

  // 设置：模型
  $('#btnImportModel').addEventListener('click', () => {
    const ta = $('#importProgress');
    if (ta) ta.hidden = false;
    const txt = $('#importProgressText');
    if (txt) txt.textContent = '正在打开文件选择器…';
    const bar = $('#importProgressBar');
    if (bar) bar.style.width = '0%';
    if (window.Android) Android.importModel(); else toast('请在 App 中使用');
  });
  $('#btnImportModelPack').addEventListener('click', () => {
    if (!window.Android || typeof Android.importModelPack !== 'function') { toast('请在 App 中使用'); return; }
    const ta = $('#importProgress');
    if (ta) ta.hidden = false;
    const txt = $('#importProgressText');
    if (txt) txt.textContent = '请选择对应 App 的离线模型包 zip（HyTrans-FullPack / VoxTrans-FullPack）…';
    const bar = $('#importProgressBar');
    if (bar) bar.style.width = '0%';
    try { Android.importModelPack(); } catch (e) { toast('无法打开文件选择器：' + e); }
  });
  $('#modelList').addEventListener('click', ev => {
    const item = ev.target.closest('.model-item');
    if (!item) return;
    const path = item.dataset.path;
    const btn = ev.target.closest('[data-model-act]');
    if (!btn) {
      currentModel = path;
      settings.model = path;
      saveSettings();
      renderModels();
      return;
    }
    const act = btn.dataset.modelAct;
    if (act === 'load') {
      startEngine(path);
      toast('正在加载模型…');
    } else if (act === 'del') {
      if (btn.dataset.confirm === '1') {
        btn.dataset.confirm = '0';
        if (window.Android) Android.deleteModel(path);
      } else {
        btn.dataset.confirm = '1';
        btn.textContent = '确认删除';
        setTimeout(() => {
          if (btn) { btn.dataset.confirm = '0'; btn.textContent = '删除'; }
        }, 2500);
        toast('再点一次确认删除');
      }
    }
  });
  $('#btnAsrDownload').addEventListener('click', () => {
    if (!window.Android) { toast('请在 App 中使用'); return; }
    const wrap = $('#asrProgressWrap');
    if (wrap) wrap.hidden = false;
    const bar = $('#asrProgressBar');
    if (bar) bar.style.width = '0%';
    const txt = $('#asrProgressText');
    if (txt) txt.textContent = '准备下载 SenseVoice 语音模型（约 229MB）…';
    asrTaskBusy = true;
    transferState.asr = null;
    updateAsrTaskButtons();
    try { Android.downloadAsrModel(); } catch (e) { asrTaskBusy = false; updateAsrTaskButtons(); toast('无法开始下载：' + e); }
  });
  $('#btnAsrImport').addEventListener('click', () => {
    if (!window.Android) { toast('请在 App 中使用'); return; }
    const wrap = $('#asrProgressWrap');
    if (wrap) wrap.hidden = false;
    const txt = $('#asrProgressText');
    if (txt) txt.textContent = '请同时选中 model.int8.onnx 与 tokens.txt…';
    try { Android.importAsrModel(); } catch (e) { toast('无法打开文件选择器：' + e); }
  });
  $('#setAutoTranslateVoice').addEventListener('change', e => {
    settings.autoTranslateVoice = !!e.target.checked;
    saveSettings();
  });

  $('#asrEngineChips').addEventListener('click', ev => {
    const btn = ev.target.closest('.chip');
    if (!btn || btn.disabled) return;
    const mode = btn.dataset.asrEngine;
    if (!['auto', 'sensevoice', 'parakeet'].includes(mode)) return;
    if (mode === 'parakeet' && !parakeetReady()) {
      toast('请先下载或导入 Parakeet 模型');
      return;
    }
    if (mode === 'sensevoice' && !asrStatus.ready) {
      toast('请先下载或导入 SenseVoice 模型');
      return;
    }
    settings.asrEngine = mode;
    saveSettings();
    syncAsrEngineNative();
    renderParakeetUI();
    toast(mode === 'auto' ? '语音识别：自动选择引擎' : mode === 'parakeet' ? '语音识别：Parakeet（欧洲语言）' : '语音识别：SenseVoice');
  });
  $('#btnParakeetImport').addEventListener('click', () => {
    if (!window.Android) { toast('请在 App 中使用'); return; }
    const wrap = $('#parakeetProgressWrap');
    if (wrap) wrap.hidden = false;
    const bar = $('#parakeetProgressBar');
    if (bar) bar.style.width = '0%';
    const txt = $('#parakeetProgressText');
    if (txt) txt.textContent = '请选择 Parakeet GGUF 模型文件（约 463 MB）…';
    try { Android.importParakeetModel(); } catch (e) { toast('无法打开文件选择器：' + e); }
  });
  $('#btnParakeetQnnImport').addEventListener('click', () => {
    if (!window.Android || typeof Android.importParakeetQnnModel !== 'function') { toast('请在 App 中使用'); return; }
    const wrap = $('#parakeetProgressWrap');
    if (wrap) wrap.hidden = false;
    const bar = $('#parakeetProgressBar');
    if (bar) bar.style.width = '0%';
    const txt = $('#parakeetProgressText');
    if (txt) txt.textContent = '请选择 QNN 模型文件：libencoder.so、libdecoder.so、libjoiner.so、tokens.txt（可多选）…';
    try { Android.importParakeetQnnModel(); } catch (e) { toast('无法打开文件选择器：' + e); }
  });
  $('#btnParakeetQnnDelete').addEventListener('click', () => {
    if (!window.Android || typeof Android.deleteParakeetQnnModel !== 'function') { toast('请在 App 中使用'); return; }
    const btn = $('#btnParakeetQnnDelete');
    if (btn.dataset.confirm !== '1') {
      btn.dataset.confirm = '1';
      btn.textContent = '再点一次';
      setTimeout(() => { if (btn && btn.dataset.confirm === '1') { btn.dataset.confirm = '0'; btn.textContent = '删除'; } }, 2500);
      return;
    }
    btn.dataset.confirm = '0';
    btn.textContent = '删除';
    try { Android.deleteParakeetQnnModel(); } catch (e) { toast('删除失败：' + e); }
  });
  $('#btnParakeetDownload').addEventListener('click', () => {
    if (!window.Android) { toast('请在 App 中使用'); return; }
    const wrap = $('#parakeetProgressWrap');
    if (wrap) wrap.hidden = false;
    const bar = $('#parakeetProgressBar');
    if (bar) bar.style.width = '0%';
    const txt = $('#parakeetProgressText');
    if (txt) txt.textContent = '准备下载 Parakeet 外语语音模型（约 463 MB）…';
    parakeetTaskBusy = true;
    transferState.parakeet = null;
    updateAsrTaskButtons();
    try { Android.downloadParakeetModel(); } catch (e) { parakeetTaskBusy = false; updateAsrTaskButtons(); toast('无法开始下载：' + e); }
  });

  $('#btnEngineStart').addEventListener('click', () => {
    if (!currentModel) { toast('请先导入离线模型包或 GGUF 模型文件'); return; }
    startEngine(currentModel);
  });
  $('#btnEngineStop').addEventListener('click', () => {
    if (window.Android) Android.stopServer();
    engineStatus = { ...engineStatus, status: 'stopped', port: 0, alive: false };
    setEngineUI();
  });

  // 加速后端选择（最优模式 / CPU 通用 / Hexagon NPU）
  $('#backendChips').addEventListener('click', ev => {
    const btn = ev.target.closest('.chip');
    if (!btn || btn.disabled) return;
    const b = btn.dataset.backend;
    if ((settings.engineBackend || 'auto') === b) return;
    if (!isBackendAvailable(b)) {
      toast(btn.title || (backendLabel(b) + ' 不可用'), 3000);
      return;
    }
    engineFallbackTried = false;
    settings.engineBackend = b;
    saveSettings();
    renderEngineCapabilities();
    if (currentModel) {
      toast(`已切换为${backendLabel(b)}，正在重启本地引擎…`);
      startEngine(currentModel, b);
    } else {
      toast(`已选择${backendLabel(b)}（导入模型后生效）`);
    }
  });

  // 主题
  $('#themeChips').addEventListener('click', ev => {
    const btn = ev.target.closest('.chip');
    if (!btn) return;
    settings.theme = btn.dataset.theme;
    saveSettings();
    applyTheme();
  });

  // 输出回到底部
  [['#btnOutputBottom', '#outputText'], ['#btnDocBottom', '#docOutput'], ['#btnOcrBottom', '#ocrOutputText']].forEach(([b, o]) => {
    const btn = $(b), el = $(o);
    if (!btn || !el) return;
    btn.addEventListener('click', () => {
      bindFollowScroll(el);
      el.dataset.follow = '1';
      el.scrollTop = el.scrollHeight;
      updateJumpButton(el);
    });
  });
  // 关于卡片：打开开源地址、复制诊断信息、打开/关闭开源鸣谢弹窗
  $('#aboutRepo').addEventListener('click', () => {
    if (window.Android && typeof Android.openUrl === 'function') Android.openUrl('https://github.com/94486/HyTrans');
  });
  $('#btnDiag').addEventListener('click', () => {
    if (!window.Android || typeof Android.getDiagnostics !== 'function') { toast('请在 App 中使用'); return; }
    try {
      const text = Android.getDiagnostics();
      if (typeof Android.copyText === 'function') Android.copyText(text);
      else toast('诊断信息已生成');
    } catch (e) { toast('生成诊断信息失败：' + e); }
  });
  $('#btnLicenses').addEventListener('click', () => { const m = $('#licenseMask'); if (m) m.hidden = false; });
  $('#btnLicenseClose').addEventListener('click', () => { const m = $('#licenseMask'); if (m) m.hidden = true; });
  $('#licenseMask').addEventListener('click', ev => { if (ev.target && ev.target.id === 'licenseMask') ev.target.hidden = true; });

  // OCR
  $('#ocrSourceLang').addEventListener('change', e => { settings.source = e.target.value; saveSettings(); syncLanguageUI(); });
  $('#ocrTargetLang').addEventListener('change', e => { settings.target = e.target.value; saveSettings(); syncLanguageUI(); });
  $('#btnOcrPick').addEventListener('click', () => {
    if (!window.Android || typeof Android.pickOcrImage !== 'function') { toast('请在 App 中使用'); return; }
    if (!ocrStatus.ready) { toast('请先在设置页下载或导入 PP-OCRv6 OCR 模型'); switchTab('settings'); return; }
    if (ocrPicking) return;
    ocrPicking = true;
    renderOcrUI();
    setOcrPageProgress(true, '正在读取图片…');
    try { Android.pickOcrImage(); } catch (e) { ocrPicking = false; setOcrPageProgress(false, ''); renderOcrUI(); toast('无法打开图片选择器：' + e); }
  });
  $('#btnOcrCamera').addEventListener('click', () => {
    if (!window.Android || typeof Android.captureOcrImage !== 'function') { toast('请在 App 中使用'); return; }
    if (!ocrStatus.ready) { toast('请先在设置页下载或导入 PP-OCRv6 OCR 模型'); switchTab('settings'); return; }
    if (ocrPicking) return;
    ocrPicking = true;
    renderOcrUI();
    setOcrPageProgress(true, '正在打开相机…');
    try { Android.captureOcrImage(); } catch (e) { ocrPicking = false; setOcrPageProgress(false, ''); renderOcrUI(); toast('无法打开相机：' + e); }
  });
  $('#btnOcrTranslate').addEventListener('click', doOcrTranslate);
  $('#btnOcrStop').addEventListener('click', stopOcrTranslate);
  $('#ocrResultCard').addEventListener('click', ev => {
    const btn = ev.target.closest('[data-ocr-out]');
    if (!btn) return;
    const text = ocrCurrentTranslation();
    if (!text) { toast('还没有译文'); return; }
    const act = btn.dataset.ocrOut;
    if (act === 'copy') {
      if (window.Android) Android.copyText(text);
    } else if (act === 'speak') {
      if (window.Android) Android.speak(text, ocrTargetLangInfo().tts);
    }
  });
  $('#btnOcrSaveTxt').addEventListener('click', () => ocrSaveText('txt'));
  $('#btnOcrSaveMd').addEventListener('click', () => ocrSaveText('md'));
  $('#btnOcrSaveDocx').addEventListener('click', () => ocrSaveText('docx'));
  $('#btnOcrDownload').addEventListener('click', () => {
    if (!window.Android) { toast('请在 App 中使用'); return; }
    const wrap = $('#ocrModelProgressWrap');
    if (wrap) wrap.hidden = false;
    const bar = $('#ocrModelProgressBar');
    if (bar) bar.style.width = '0%';
    const txt = $('#ocrModelProgressText');
    if (txt) txt.textContent = '准备下载 PP-OCRv6 small OCR 模型（约 30 MB）…';
    ocrTaskBusy = true;
    transferState.ocr = null;
    renderOcrUI();
    try { Android.downloadOcrModel(); } catch (e) { ocrTaskBusy = false; renderOcrUI(); toast('无法开始下载：' + e); }
  });
  $('#btnOcrImport').addEventListener('click', () => {
    if (!window.Android) { toast('请在 App 中使用'); return; }
    const wrap = $('#ocrModelProgressWrap');
    if (wrap) wrap.hidden = false;
    const txt = $('#ocrModelProgressText');
    if (txt) txt.textContent = '请选择 PP-OCRv6 det/rec 模型、字典和 cls 模型（可多选）…';
    try { Android.importOcrModel(); } catch (e) { toast('无法打开文件选择器：' + e); }
  });

  // 对讲模式
  $('#icMicA').addEventListener('click', () => icMicTap('A'));
  $('#icMicB').addEventListener('click', () => icMicTap('B'));
  $('#icLangA').addEventListener('change', e => icSetLang('A', e.target.value));
  $('#icLangB').addEventListener('change', e => icSetLang('B', e.target.value));
  $('#icSwap').addEventListener('click', icSwapLangs);
  $('#icClear').addEventListener('click', () => {
    icInterrupt();
    icResetPanels();
    toast('已清空对讲内容');
  });
  $('#icAutoSpeak').addEventListener('change', e => {
    settings.icAutoSpeak = !!e.target.checked;
    saveSettings();
  });
  $('#icReplayA').addEventListener('click', () => icReplay('A'));
  $('#icReplayB').addEventListener('click', () => icReplay('B'));
}

/* ================= 设置回填 ================= */
function syncSettingsInputs() {
  const cs = $('#customStyle');
  if (cs) cs.value = settings.customStyle || '';
  const atv = $('#setAutoTranslateVoice');
  if (atv) atv.checked = settings.autoTranslateVoice !== false;
  if (!['translated', 'bilingual'].includes(settings.outView)) settings.outView = 'translated';
  renderOutputView();
}
function applyStyleUI() {
  $$('#styleChips .chip').forEach(b => b.classList.toggle('active', b.dataset.style === settings.style));
  const cs = $('#customStyle');
  if (cs) cs.hidden = settings.style !== 'custom';
}

/* ================= 初始化 ================= */
// 启动顺序：识别变体 → 加载本地存储 → 建语言下拉 → 绑定事件 → 刷新各模块状态
// → 读取设备/模型信息，自动加载上次使用的模型并开始轮询引擎状态（1.2s）。
async function init() {
  try {
    if (window.Android && typeof Android.getVariant === 'function') appVariant = Android.getVariant() || 'hymt';
  } catch (e) { appVariant = 'hymt'; }
  applyAsrRoutingConfig();
  loadSettings();
  applyVariantUI();
  loadStores();
  buildLanguageSelects();
  buildOcrLangSelects();
  bindEvents();
  bindLanEvents();
  bindFloatEvents();
  initIntercom();
  syncSettingsInputs();
  applyStyleUI();
  applyTheme();
  renderGlossary();
  updateCharCount();
  setEngineUI();
  refreshAsrStatus();
  renderAsrUI();
  refreshParakeetStatus();
  syncAsrEngineNative();
  renderParakeetUI();
  renderEnginePerf();
  renderAsrPerf();
  refreshOcrStatus();
  renderOcrUI();
  refreshRuntimeInfo();
  refreshLanStatus();
  refreshFloatStatus();
  loadEngineCapabilities();
  setInterval(() => { if (activeTab === 'settings') refreshLanStatus(); }, 4000);

  if (window.Android && typeof Android.getDeviceInfo === 'function') {
    try {
      const raw = Android.getDeviceInfo();
      deviceInfo = JSON.parse(raw);
      models = deviceInfo.models || [];
      if (deviceInfo.status) engineStatus = { ...engineStatus, ...deviceInfo.status };
      const av = $('#aboutVersion');
      if (av && deviceInfo.versionName) av.textContent = 'v' + deviceInfo.versionName;
      if (!deviceInfo.engineBinary) toast('内置推理引擎缺失，无法启动本地模型', 4000);
    } catch (e) {
      console.warn('getDeviceInfo failed', e);
    }
    if (settings.model && models.some(m => m.path === settings.model)) currentModel = settings.model;
    else currentModel = models.length ? models[0].path : '';
    settings.model = currentModel;
    saveSettings();
    renderModels();
    try {
      const shared = Android.getSharedText();
      if (shared) {
        const ta = $('#inputText');
        if (ta) ta.value = shared;
        updateCharCount();
      }
    } catch (e) { /* ignore */ }
    if (currentModel) {
      startEngine(currentModel);
    } else {
      engineStatus.status = 'stopped';
      setEngineUI();
    }
    await refreshStatus();
    clearInterval(pollTimer);
    pollTimer = setInterval(refreshStatus, 1200);
    setInterval(() => { if (activeTab === 'settings' && !document.hidden) refreshRuntimeInfo(); }, 3000);
  } else {
    engineStatus.status = 'error';
    engineStatus.error = '当前为浏览器预览环境，请在 Android App 中运行';
    setEngineUI();
  }
}

document.addEventListener('DOMContentLoaded', init);
