// Прогон настоящей processLiveReleases() на реальном ответе GitHub с заглушкой DOM.
const fs = require('fs');
const src = fs.readFileSync('../../assets/site.js', 'utf8');

// --- минимальная заглушка DOM ---
const store = {};
function el(id) {
  return store[id] || (store[id] = {
    id, textContent: '', innerHTML: '', href: '', className: '',
    style: {}, children: [],
    classList: { add(){}, remove(){}, contains(){ return false; } },
    appendChild(c) { this.children.push(c); },
    setAttribute(){}, addEventListener(){}
  });
}
global.document = {
  getElementById: el,
  createElement: () => ({ style:{}, classList:{add(){},remove(){}}, appendChild(){}, setAttribute(){}, textContent:'', href:'', className:'' }),
  querySelectorAll: () => [],
  addEventListener: () => {},
  hidden: false
};
global.window = { matchMedia: () => ({ matches: false }), addEventListener(){}, devicePixelRatio: 1 };
global.sessionStorage = { getItem: () => null, setItem: () => {} };
global.performance = { now: () => 0 };

// --- вытащить нужные функции из site.js ---
function grab(name) {
  const i = src.indexOf(`function ${name}(`);
  let depth = 0, started = false, out = '';
  for (let j = i; j < src.length; j++) {
    const c = src[j]; out += c;
    if (c === '{') { depth++; started = true; }
    else if (c === '}') { depth--; if (started && depth === 0) break; }
  }
  return out;
}
const REPO_WEB = 'https://github.com/sufiyan-sabeel/genZ-keyboard';
const code = [
  "const REPO_WEB = 'https://github.com/sufiyan-sabeel/genZ-keyboard';",
  grab('escapeHtml'), grab('formatBytes'), grab('formatRelativeTime'), grab('detectArch'),
  grab('describeAssets'), grab('renderChannelSummary'),
  'let liveReleases = []; let currentReleaseIndex = 0; let heroRelease = null;',
  grab('showUnavailable'), grab('processLiveReleases'),
  grab('updateReleaseUI'),
  grab('updateInstallerModalData'),
  'return { processLiveReleases, updateReleaseUI, updateInstallerModalData, get live(){return liveReleases}, get hero(){return heroRelease} };'
].join('\n');
const api = new Function(code)();

// --- реальные данные GitHub ---
const releases = JSON.parse(fs.readFileSync('releases.json', 'utf8'));
api.processLiveReleases(releases, []);

let fail = 0;
const check = (label, actual, expected) => {
  const ok = JSON.stringify(actual) === JSON.stringify(expected);
  if (!ok) { fail++; console.log(`FAIL ${label}: got ${JSON.stringify(actual)} want ${JSON.stringify(expected)}`); }
  else console.log(`ok   ${label}`);
};

const all = api.live;
check('release count', all.length, releases.filter(r => !r.draft).length);
check('hero is the stable release, never a beta', api.hero.tag, 'v1.0.6');
check('hero is not a prerelease', api.hero.prerelease, false);
check('hero apk is the real asset', api.hero.apkName, 'GenZKeyboard-v1.0.6.apk');
check('hero apk size is real', api.hero.apkSize, '25.58 MB');
check('beta.3 classified as BETA', all.find(r => r.tag === 'v1.1.0-beta.3').channel, 'BETA');
check('beta.3 arm64 asset found', all.find(r => r.tag === 'v1.1.0-beta.3').allApks.some(a => a.arch === 'ARM64-v8a'), true);
check('beta.3 v7a asset found', all.find(r => r.tag === 'v1.1.0-beta.3').allApks.some(a => a.arch === 'ARMv7'), true);
// каждое имя файла должно существовать среди реальных ассетов этого релиза
const realNames = new Set();
releases.forEach(r => (r.assets || []).forEach(a => realNames.add(a.name)));
check('every shown apk name is a real asset', all.every(r => realNames.has(r.apkName)), true);
check('download counts are real', all.find(r => r.tag === 'v1.1.0-beta.3').downloads, 11);

// релиз без APK не должен выдавать фальшивую ссылку на файл
api.processLiveReleases([{ tag_name: 'vX', prerelease: false, draft: false, assets: [], html_url: REPO_WEB + '/releases/tag/vX', body: '' }], []);
check('release without apk says so', api.live[0].apkName, 'No APK attached to this release');
check('release without apk links to the release page', api.live[0].apkUrl, REPO_WEB + '/releases/tag/vX');

// черновики не показываем
api.processLiveReleases([{ tag_name: 'vD', draft: true, prerelease: false, assets: [] }], []);
check('draft releases are hidden', api.live.length, 0);

console.log(fail === 0 ? '\nALL RELEASE TESTS PASSED' : `\n${fail} FAILED`);
process.exit(fail ? 1 : 0);
