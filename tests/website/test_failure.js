const fs = require('fs');
const src = fs.readFileSync('../../assets/site.js', 'utf8');
const store = {};
function el(id){ return store[id] || (store[id] = { id, textContent:'', innerHTML:'', href:'', className:'', style:{}, children:[],
  classList:{add(){},remove(){},contains(){return false;}}, appendChild(c){this.children.push(c);}, setAttribute(){}, addEventListener(){} }); }
global.document = { getElementById: el, createElement: () => ({ style:{}, classList:{add(){},remove(){}}, appendChild(){}, setAttribute(){}, textContent:'', href:'', className:'' }), querySelectorAll: () => [], addEventListener(){}, hidden:false };
global.window = { matchMedia: () => ({ matches:false }), addEventListener(){}, devicePixelRatio:1 };
global.sessionStorage = { getItem: () => null, setItem: () => {} };
global.performance = { now: () => 0 };
// GitHub отвечает 403 — как при исчерпанном лимите
global.fetch = async () => ({ ok:false, status:403, headers:{ get: () => String(Math.floor(Date.now()/1000)+3600) }, json: async () => ({}) });

// берём весь site.js целиком: так тестируется настоящий код, а не его копия
const api = new Function(src + "\nreturn { fetchLiveRepoHealth: typeof fetchLiveRepoHealth !== 'undefined' ? fetchLiveRepoHealth : null, get live(){return liveReleases;} };")();



(async () => {
  await api.fetchLiveRepoHealth(false);
  let fail = 0;
  const check = (l, a, e) => { const ok = JSON.stringify(a) === JSON.stringify(e);
    if(!ok){fail++;console.log(`FAIL ${l}: got ${JSON.stringify(a)} want ${JSON.stringify(e)}`);} else console.log(`ok   ${l}`); };

  check('health shows a dash, not a number', store.healthScoreBig.textContent, '—');
  check('status says data unavailable', store.healthStatusLabel.textContent, 'DATA UNAVAILABLE');
  check('stars not invented', store.metricStars.textContent, '—');
  check('no releases invented', api.live.length, 0);
  check('release title states unavailable', store.relTitle.textContent, 'Release data unavailable');
  check('download points at the releases page', store.relDownloadLink.href, 'https://github.com/sufiyan-sabeel/genZ-keyboard/releases');
  check('rate limit message is shown to the user', /rate limit/i.test(store.healthChecksRow.children.map(c=>c.textContent||'').join(' ') || ''), true);
  check('no 98 anywhere', JSON.stringify(Object.values(store).map(s=>s.textContent)).includes('98'), false);
  console.log(fail === 0 ? '\nALL FAILURE-STATE TESTS PASSED' : `\n${fail} FAILED`);
  process.exit(fail?1:0);
})();
