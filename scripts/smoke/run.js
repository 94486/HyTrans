// 真机 CDP 冒烟入口：自动启动/查找 App、adb forward、解析 WebView DevTools URL 并运行检查脚本。
// Usage: node scripts/smoke/run.js <hymt|vox|com.hytrans.app|com.hytrans.vox> [ui|translate|intercom|runtime]
const { spawnSync, spawn } = require('child_process');
const fs = require('fs');
const net = require('net');
const path = require('path');

const ROOT = path.resolve(__dirname, '../..');
const TARGETS = {
  hymt: { pkg: 'com.hytrans.app', activity: '.MainActivity' },
  vox: { pkg: 'com.hytrans.vox', activity: 'com.hytrans.app.MainActivity' },
  'com.hytrans.app': { pkg: 'com.hytrans.app', activity: '.MainActivity' },
  'com.hytrans.vox': { pkg: 'com.hytrans.vox', activity: 'com.hytrans.app.MainActivity' },
};
const targetArg = process.argv[2] || 'hymt';
const checkArg = process.argv[3] || 'ui';
const target = TARGETS[targetArg];
if (!target) {
  console.error('Unknown target:', targetArg, 'expected hymt|vox|com.hytrans.app|com.hytrans.vox');
  process.exit(2);
}
const CHECK_SCRIPTS = {
  ui: 'check_ui.js',
  translate: 'check_translate.js',
  intercom: 'check_intercom.js',
  runtime: 'check_runtime.js',
  server: 'check_server.js',
};
const checkFile = CHECK_SCRIPTS[checkArg];
if (!checkFile) {
  console.error('Unknown check:', checkArg, 'expected ui|translate|intercom|runtime|server');
  process.exit(2);
}

function findAdb() {
  const sdk = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT;
  if (sdk) {
    const exe = process.platform === 'win32' ? 'adb.exe' : 'adb';
    const cand = path.join(sdk, 'platform-tools', exe);
    if (fs.existsSync(cand)) return cand;
  }
  return process.platform === 'win32' ? 'adb.exe' : 'adb';
}
const adb = findAdb();
function sh(args, opts = {}) {
  const r = spawnSync(adb, args, { encoding: 'utf8', ...opts });
  if (r.error) throw r.error;
  return { status: r.status, out: (r.stdout || '').trim(), err: (r.stderr || '').trim() };
}
const sleep = ms => new Promise(r => setTimeout(r, ms));
function freePort() {
  return new Promise((resolve, reject) => {
    const srv = net.createServer();
    srv.on('error', reject);
    srv.listen(0, '127.0.0.1', () => {
      const port = srv.address().port;
      srv.close(() => resolve(port));
    });
  });
}
async function fetchWsUrl(port) {
  for (let i = 0; i < 30; i++) {
    try {
      const res = await fetch(`http://127.0.0.1:${port}/json/list`);
      const list = await res.json();
      const page = list.find(p => (p.url || '').includes('index.html')) || list.find(p => p.type === 'page');
      if (page && page.webSocketDebuggerUrl) return page.webSocketDebuggerUrl;
    } catch (e) { /* retry */ }
    await sleep(300);
  }
  return null;
}

(async () => {
  let forwardPort = null;
  try {
    if (checkArg === 'runtime') {
      // 运行时探针需从冷启动开始，确保能观察到预热加载/跳过原因
      sh(['shell', 'am', 'force-stop', target.pkg]);
      await sleep(600);
    }
    if (checkArg === 'server') {
      // 尽量授予通知权限，避免开启服务时弹权限对话框阻塞自动化
      try { sh(['shell', 'pm', 'grant', target.pkg, 'android.permission.POST_NOTIFICATIONS']); } catch (e) { /* ignore */ }
    }
    sh(['shell', 'am', 'start', '-n', `${target.pkg}/${target.activity}`]);
    await sleep(800);
    let pid = '';
    for (let i = 0; i < 20; i++) {
      const r = sh(['shell', 'pidof', target.pkg]);
      pid = r.out.split(/\s+/)[0];
      if (pid) break;
      await sleep(300);
    }
    if (!pid) throw new Error(`process not found: ${target.pkg}`);
    forwardPort = await freePort();
    const fw = sh(['forward', `tcp:${forwardPort}`, `localabstract:webview_devtools_remote_${pid}`]);
    if (fw.status !== 0) throw new Error(`adb forward failed: ${fw.err}`);
    const wsUrl = await fetchWsUrl(forwardPort);
    if (!wsUrl) throw new Error('WebView DevTools URL not found');
    console.log(`target=${target.pkg} pid=${pid} check=${checkFile}`);
    let lanForwardPort = null;
    const childEnv = { ...process.env, LAN_VARIANT: targetArg.includes('vox') ? 'voxnexus' : 'hymt', ADB_BIN: adb };
    if (checkArg === 'server') {
      lanForwardPort = await freePort();
      const lanPort = targetArg.includes('vox') ? 8081 : 8080;
      const fw2 = sh(['forward', `tcp:${lanForwardPort}`, `tcp:${lanPort}`]);
      if (fw2.status !== 0) throw new Error(`lan adb forward failed: ${fw2.err}`);
      childEnv.LAN_API_BASE = `http://127.0.0.1:${lanForwardPort}`;
      childEnv.LAN_DEVICE_PORT = String(lanPort);
    }
    const script = path.join(__dirname, checkFile);
    const child = spawn(process.execPath, [script, wsUrl], { stdio: 'inherit', cwd: ROOT, env: childEnv });
    child.on('exit', code => {
      try { sh(['forward', '--remove', `tcp:${forwardPort}`]); } catch (e) { /* ignore */ }
      if (lanForwardPort) { try { sh(['forward', '--remove', `tcp:${lanForwardPort}`]); } catch (e) { /* ignore */ } }
      process.exit(code == null ? 1 : code);
    });
  } catch (e) {
    console.error('SMOKE_RUN_ERROR', e.message || e);
    if (forwardPort) {
      try { sh(['forward', '--remove', `tcp:${forwardPort}`]); } catch (err) { /* ignore */ }
    }
    process.exit(1);
  }
})();
