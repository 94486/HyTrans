// 局域网翻译服务真机冒烟（由 run.js server 模式调度）
// 依赖：CDP WebView + run.js 注入的 LAN_API_BASE / LAN_VARIANT / LAN_DEVICE_PORT / ADB_BIN
const wsUrl = process.argv[2];
const API = process.env.LAN_API_BASE || '';
const VARIANT = process.env.LAN_VARIANT || 'hymt';
const EXPECT_PORT = parseInt(process.env.LAN_DEVICE_PORT || (VARIANT === 'voxnexus' ? '8081' : '8080'), 10);
const ADB = process.env.ADB_BIN || '';
const ws = new WebSocket(wsUrl);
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
const results = [];
function check(name, cond, detail) {
  results.push({ name, ok: !!cond, detail: detail || '' });
  console.log((cond ? 'PASS ' : 'FAIL ') + name + (detail ? ' :: ' + detail : ''));
}
function adb(args) {
  if (!ADB) return null;
  const { spawnSync } = require('child_process');
  const r = spawnSync(ADB, args, { encoding: 'utf8' });
  return { status: r.status, out: (r.stdout || '').trim(), err: (r.stderr || '').trim() };
}
async function http(path, opts = {}) {
  const resp = await fetch(API + path, opts);
  const text = await resp.text();
  let json = null;
  try { json = JSON.parse(text); } catch (e) {}
  return { status: resp.status, text, json };
}
async function getStatus() {
  const raw = await ev('Android.getLanServerStatus()');
  return JSON.parse(raw);
}
async function main() {
  for (let i = 0; i < 60; i++) {
    const ready = await ev('typeof Android !== "undefined" && typeof Android.getLanServerStatus === "function"');
    if (ready) break;
    await sleep(300);
    if (i === 59) throw new Error('App 尚未加载局域网服务接口');
  }
  await sleep(300);

  // DOM 卡片
  const ui = JSON.parse(await ev(`JSON.stringify({
    card: !!document.querySelector('#lanServerCard'),
    sw: !!document.querySelector('#lanServerSwitch'),
    web: !!document.querySelector('#lanWebui'),
    api: !!document.querySelector('#lanApi'),
    token: !!document.querySelector('#lanToken'),
    curl: !!document.querySelector('#lanCurl'),
    copyWeb: !!document.querySelector('#btnCopyLanWebui'),
    copyApi: !!document.querySelector('#btnCopyLanApi'),
    port: !!document.querySelector('#lanPort')
  })`));
  check('ui.card', ui.card && ui.sw && ui.web && ui.api && ui.token && ui.curl && ui.copyWeb && ui.copyApi && ui.port, JSON.stringify(ui));

  // 确保引擎就绪并开启服务
  const prep = JSON.parse(await ev(`(async () => {
    try {
      if (!currentModel) return JSON.stringify({ ok: false, error: 'no model' });
      await ensureEngineReady();
      return JSON.stringify({ ok: true, model: currentModel });
    } catch (e) { return JSON.stringify({ ok: false, error: String(e && e.message || e) }); }
  })()`));
  check('engine.ready', prep.ok, JSON.stringify(prep));
  if (!prep.ok) throw new Error('翻译引擎未就绪：' + prep.error);

  await ev('Android.setLanServerEnabled(true)');
  let st = null;
  for (let i = 0; i < 80; i++) {
    await sleep(300);
    st = await getStatus();
    if (st.running) break;
    if (st.error && !st.starting) break;
  }
  check('service.running', !!(st && st.running), JSON.stringify({ running: st && st.running, starting: st && st.starting, error: st && st.error, port: st && st.port }));
  if (!st || !st.running) throw new Error('服务启动失败：' + (st && st.error));
  check('service.port', st.port === EXPECT_PORT, 'port=' + st.port + ' expected=' + EXPECT_PORT);
  check('service.token', /^(hy_|vx_)[0-9a-f]{32}$/.test(st.token || ''), st.token ? (st.token.slice(0, 6) + '...') : '');
  check('service.addresses', Array.isArray(st.addresses) && st.addresses.length > 0,
    (st.addresses || []).map(a => (a.label || a.iface) + '=' + a.ip).join(', '));
  if (Array.isArray(st.addresses) && st.addresses.length) {
    const web = st.addresses[0].webui;
    const api = st.addresses[0].apiBase;
    check('service.webuiUrl', /^http:\/\/\d+\.\d+\.\d+\.\d+:\d+\/$/.test(web), web);
    check('service.apiBaseUrl', /^http:\/\/\d+\.\d+\.\d+\.\d+:\d+\/v1$/.test(api), api);
  }
  // DOM 渲染：等待一次刷新
  await sleep(600);
  const dom = JSON.parse(await ev(`JSON.stringify({
    status: (document.querySelector('#lanStatus') || {}).textContent || '',
    web: (document.querySelector('#lanWebui') || {}).textContent || '',
    api: (document.querySelector('#lanApi') || {}).textContent || '',
    curl: (document.querySelector('#lanCurl') || {}).textContent || '',
    checked: !!document.querySelector('#lanServerSwitch') && document.querySelector('#lanServerSwitch').checked
  })`));
  check('ui.rendered', dom.checked && /运行中/.test(dom.status) && /^http:\/\//.test(dom.web) && /\/v1$/.test(dom.api) && /Authorization: Bearer/.test(dom.curl), JSON.stringify(dom));

  if (!API) throw new Error('LAN_API_BASE 未设置');
  const token = st.token;
  const authHeaders = { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' };

  const health = await http('/health');
  check('api.health', health.status === 200 && health.json && health.json.ok === true && health.json.variant === VARIANT, JSON.stringify(health.json));

  const noAuth = await http('/v1/models');
  check('api.models.unauthorized', noAuth.status === 401 && noAuth.json && noAuth.json.error, String(noAuth.status));

  const models = await http('/v1/models', { headers: { Authorization: 'Bearer ' + token } });
  const expectLangs = VARIANT === 'voxnexus' ? 33 : 78;
  check('api.models', models.status === 200 && models.json && models.json.languages && models.json.languages.length === expectLangs,
    'status=' + models.status + ' langs=' + (models.json && models.json.languages && models.json.languages.length));
  const modelId = models.json && models.json.data && models.json.data[0] && models.json.data[0].id;

  const modelOne = await http('/v1/models/' + modelId, { headers: { Authorization: 'Bearer ' + token } });
  check('api.model.retrieve', modelOne.status === 200 && modelOne.json && modelOne.json.id === modelId, String(modelOne.status));

  const trBody = { text: '你好', target: 'en' };
  if (VARIANT === 'voxnexus') trBody.source = 'zh-CN';
  const tr = await http('/v1/translate', { method: 'POST', headers: authHeaders, body: JSON.stringify(trBody) });
  check('api.translate', tr.status === 200 && tr.json && typeof tr.json.translation === 'string' && tr.json.translation.trim().length > 0,
    'status=' + tr.status + ' translation=' + JSON.stringify(tr.json && tr.json.translation));

  // 流式
  const trStreamBody = Object.assign({}, trBody, { stream: true });
  const sresp = await fetch(API + '/v1/translate', { method: 'POST', headers: authHeaders, body: JSON.stringify(trStreamBody) });
  const sseText = await sresp.text();
  check('api.translate.stream', sresp.status === 200 && /text\/event-stream/.test(sresp.headers.get('content-type') || '')
    && sseText.includes('event: delta') && sseText.includes('event: done'), 'status=' + sresp.status + ' bytes=' + sseText.length);

  // 校验错误
  const badLang = await http('/v1/translate', { method: 'POST', headers: authHeaders, body: JSON.stringify({ text: 'hi', target: 'xx-invalid' }) });
  check('api.invalidLanguage', badLang.status === 400 && badLang.json && badLang.json.error && badLang.json.error.code === 'unsupported_language', String(badLang.status));
  const tooLong = await http('/v1/translate', { method: 'POST', headers: authHeaders, body: JSON.stringify({ text: 'a'.repeat(VARIANT === 'voxnexus' ? 2500 : 5000), target: 'en', source: VARIANT === 'voxnexus' ? 'zh-CN' : 'auto' }) });
  check('api.tooLong', tooLong.status === 413, String(tooLong.status));
  if (VARIANT === 'voxnexus') {
    const styleErr = await http('/v1/translate', { method: 'POST', headers: authHeaders, body: JSON.stringify({ text: 'hi', source: 'en', target: 'zh-CN', style: 'legal' }) });
    check('api.vox.styleUnsupported', styleErr.status === 400 && styleErr.json && styleErr.json.error.code === 'unsupported_parameter', String(styleErr.status));
  }

  // /v1/chat/completions 兼容
  const chatBody = { model: modelId, messages: [{ role: 'user', content: 'Translate "hello" to French. Output only the translation.' }], max_tokens: 32, stream: false };
  const chat = await http('/v1/chat/completions', { method: 'POST', headers: authHeaders, body: JSON.stringify(chatBody) });
  if (VARIANT === 'voxnexus') {
    check('api.chat.unsupported', chat.status === 501 && chat.json && chat.json.error && chat.json.error.code === 'unsupported_endpoint', String(chat.status));
  } else {
    const content = chat.json && chat.json.choices && chat.json.choices[0] && chat.json.choices[0].message && chat.json.choices[0].message.content;
    check('api.chat', chat.status === 200 && typeof content === 'string' && content.trim().length > 0, 'status=' + chat.status + ' content=' + JSON.stringify(content));
  }

  // WebUI 静态
  const web = await http('/');
  check('webui.index', web.status === 200 && web.text.includes('局域网翻译') && web.text.includes('/app.js'), String(web.status));
  const js = await http('/app.js');
  check('webui.appjs', js.status === 200 && js.text.includes('/v1/translate'), String(js.status));

  // 切后台仍可访问（HOME）
  if (ADB) {
    adb(['shell', 'input', 'keyevent', '3']);
    await sleep(1200);
    const bgHealth = await http('/health');
    const svc = adb(['shell', 'dumpsys', 'activity', 'services', 'com.hytrans.app']).out + adb(['shell', 'dumpsys', 'activity', 'services', 'com.hytrans.vox']).out;
    check('background.health', bgHealth.status === 200 && bgHealth.json && bgHealth.json.ok === true, 'status=' + bgHealth.status);
    check('background.service', /LanServerService/.test(svc) && /foreground/i.test(svc), /LanServerService/.test(svc) ? 'LanServerService present' : 'LanServerService missing');
  }

  // 切回前台（后台 WebView 可能被冻结，CDP evaluate 会等待）
  if (ADB) {
    const comp = VARIANT === 'voxnexus' ? 'com.hytrans.vox/com.hytrans.app.MainActivity' : 'com.hytrans.app/.MainActivity';
    adb(['shell', 'am', 'start', '-n', comp]);
    await sleep(900);
  }
  // 关闭服务
  await ev('Android.setLanServerEnabled(false)');
  let stopped = false;
  for (let i = 0; i < 40; i++) {
    await sleep(250);
    st = await getStatus();
    if (!st.running && !st.enabled && !st.starting) { stopped = true; break; }
  }
  check('service.stop', stopped, JSON.stringify({ running: st.running, enabled: st.enabled, error: st.error }));
  await sleep(400);
  let afterOk = false;
  try {
    const r = await fetch(API + '/health');
    afterOk = r.ok;
  } catch (e) { afterOk = false; }
  check('service.stopRefuses', !afterOk, afterOk ? 'still reachable' : 'connection refused');

  const failed = results.filter(r => !r.ok);
  console.log(`SUMMARY total=${results.length} failed=${failed.length}`);
  ws.close();
  process.exit(failed.length ? 1 : 0);
}

ws.onopen = async () => {
  try {
    await main();
  } catch (e) {
    console.log('SMOKE_SERVER_ERROR', e && e.message ? e.message : e);
    try { await ev('Android.setLanServerEnabled(false)'); } catch (e2) {}
    ws.close();
    process.exit(1);
  }
};
setTimeout(() => { console.log('TIMEOUT'); process.exit(1); }, 180000);
