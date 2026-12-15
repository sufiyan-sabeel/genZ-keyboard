// Проверка чистых функций из site.js на реальных формах данных GitHub.
const fs = require('fs');
const src = fs.readFileSync('../../assets/site.js', 'utf8');

function grab(name) {
  const i = src.indexOf(`function ${name}(`);
  if (i < 0) throw new Error('not found: ' + name);
  let depth = 0, started = false, out = '';
  for (let j = i; j < src.length; j++) {
    const c = src[j];
    out += c;
    if (c === '{') { depth++; started = true; }
    else if (c === '}') { depth--; if (started && depth === 0) break; }
  }
  return out;
}

const formatBytes = eval('(' + grab('formatBytes') + ')');
const detectArch = eval('(' + grab('detectArch') + ')');
const healthScore = eval('(' + grab('healthScore') + ')');

let fail = 0;
const check = (label, actual, expected) => {
  const ok = JSON.stringify(actual) === JSON.stringify(expected);
  if (!ok) { fail++; console.log(`FAIL ${label}: got ${JSON.stringify(actual)} want ${JSON.stringify(expected)}`); }
  else console.log(`ok   ${label}`);
};

// Архитектуры определяются по настоящим именам ассетов
check('arch arm64', detectArch('GenZ-Keyboard-1.1.0-beta.3-arm64-v8a.apk'), 'ARM64-v8a');
check('arch v7a', detectArch('GenZ-Keyboard-1.1.0-beta.3-armeabi-v7a.apk'), 'ARMv7');
check('arch universal', detectArch('GenZ-Keyboard-1.1.0-beta.3-universal.apk'), 'Universal');
check('arch unknown', detectArch('checksums.txt'), 'Unknown');
check('arch legacy name', detectArch('GenZKeyboard-v1.0.0.apk'), 'Unknown');

// Размеры
check('bytes', formatBytes(1024), '1.0 KB');
check('mb', formatBytes(84324021), '80.42 MB');
check('missing size', formatBytes(0), 'Size on GitHub');

// Здоровье: нет данных — нет балла, а не «98%»
check('no data', healthScore({}, [], []), 0);
check('fresh + license + desc + not archived', healthScore(
  { pushed_at: new Date().toISOString(), license: { spdx_id: 'MIT' }, description: 'x', archived: false, disabled: false }, [{}], []), 100);
// те же поля, но API не прислал archived — балл за «не архив» не начисляется
check('unknown archived state is not credited', healthScore(
  { pushed_at: new Date().toISOString(), license: { spdx_id: 'MIT' }, description: 'x' }, [{}], []), 80);
// архивный: свежий пуш 30 + лицензия 20 + описание 15 = 65 из 100, балл за «не архив» не начисляется
check('archived repo is penalised', healthScore(
  { pushed_at: new Date().toISOString(), archived: true, license: { spdx_id: 'MIT' }, description: 'x' }, [], []), 65);

// Ни один процент не выдуман: результат всегда 0..100
const scores = [
  healthScore({}, [], []),
  healthScore({ pushed_at: '2020-01-01T00:00:00Z' }, [], []),
  healthScore({ pushed_at: new Date().toISOString() }, [{}], [{}])
];
check('scores in range', scores.every(s => s >= 0 && s <= 100), true);

console.log(fail === 0 ? '\nALL LOGIC TESTS PASSED' : `\n${fail} FAILED`);
process.exit(fail === 0 ? 0 : 1);
