// 평가 시각적 분석 계산 회귀 시험 (브라우저 없이 node만으로)
// 쓰는 법: node scripts/va-check.mjs          → 정답(scripts/va-golden.json)과 비교, 다르면 종료 코드 1
//          node scripts/va-check.mjs --update → 계산 규칙을 일부러 바꿨을 때만 정답을 새로 저장
// index.html에서 계산 함수만 꺼내 예시 자료로 돌린다. 화면(그래프·HTML)은 시험하지 않는다.
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const html = fs.readFileSync(path.join(here, '..', 'index.html'), 'utf8');
const GOLDEN = path.join(here, 'va-golden.json');

// 꺼낼 이름: 상수 줄과 함수
const LINES = ['const esc=', 'const BL_MIN=', 'const BL_DIRS=', 'const VA_STAB=', 'const VA_OV=', 'const vaUI=', 'const AB_PH=', 'const VA_CHARTS=', 'const VA_LPRI='];
const FUNCS = ['blNum', 'blSorted', 'blVals', 'blDir', 'blStats', 'rnd', 'unitShort', 'vaR2', 'vaMean', 'vaMed', 'vaSplit',
  'vaSeries', 'vaCalc', 'vaHasPh', 'vaDesign', 'vaChartMode', 'vaChartAlt', 'vaCalcAbab', 'vaTW', 'vaPlace', 'vaOff', 'vaLab', 'vaChart', 'vaChartAbab', 'blJudge', 'blWasStable', 'blJudge0', 'evSentence', 'evSentenceAbab'];

function grabLine(prefix) {
  const i = html.indexOf('\n' + prefix);
  if (i < 0) throw new Error('못 찾음: ' + prefix);
  return html.slice(i + 1, html.indexOf('\n', i + 1));
}
function grabFunc(name) {
  let i = html.indexOf('\nfunction ' + name + '(');
  if (i < 0) { const c = html.indexOf('\nconst ' + name + '='); if (c >= 0) return grabLine('const ' + name + '='); throw new Error('못 찾음: ' + name); }
  i += 1;
  let d = 0, j = html.indexOf('{', i);
  for (; j < html.length; j++) { const ch = html[j]; if (ch === '{') d++; else if (ch === '}') { d--; if (d === 0) break; } }
  return html.slice(i, j + 1);
}
const code = [...LINES.map(grabLine), ...FUNCS.map(grabFunc)].join('\n');
const ctx = {};
vm.createContext(ctx);
vm.runInContext(code + '\nthis.api={vaCalc,vaCalcAbab,blJudge,evSentence,vaChart,vaChartAbab,vaChartAlt,vaDesign,vaUI};', ctx);
const {vaCalc, vaCalcAbab, blJudge, evSentence, vaChart, vaChartAbab, vaChartAlt, vaDesign, vaUI} = ctx.api;
// 그래프는 모든 겹을 켜고 PC·폰·크게 보기로 그려서 오류만 확인한다(PM-001)
['level', 'trend', 'range', 'overlap', 'jump', 'arrow'].forEach(k => vaUI.on.add(k));

// 예시 자료(사용자와 함께 손계산으로 맞춘 것). 바꾸지 말고 새 예시는 끝에 더한다.
const CASES = {
  '1 효과 있음': {A: [6, 7, 5, 6, 7, 6], B: [4, 5, 6, 3, 3, 2, 2, 1, 2, 1], goal: '1'},
  '2 행동 적음·시간 다름': {A: [0, 1, 1], Am: [40, 30, 40], B: [1, 0, 0], goal: '0'},
  '3 기초선 이미 감소': {A: [9, 8, 8, 6, 5], B: [5, 4, 3, 3, 3, 2], Bm: [40, 40, 30, 40, 40, 40], goal: '2'},
  '4 늘리기·효과 없음': {A: [2, 3, 2, 3, 2], B: [2, 3, 3, 2, 3, 2], goal: '6', dir: '늘리기'},
  '5 예전 기준만 안정·확정': {A: [8, 10, 7, 8, 9, 8], B: [5, 4, 4, 3, 3, 2], goal: '2', fixed: true},
  '6 방향 안 고름': {A: [6, 7, 5, 6, 7, 6], B: [4, 5, 3, 2, 2, 1], goal: '1', dir: ''},
  '7 긴 기록 42회기': {A: [6, 7, 5, 6, 7, 6, 5, 7, 6, 6, 7, 5], B: [5, 6, 4, 5, 3, 4, 3, 3, 2, 3, 2, 2, 1, 2, 1, 2, 1, 1, 0, 1, 1, 0, 1, 0, 1, 0, 0, 1, 0, 0], goal: '1'},
  '8 ABAB 3/3': {A: [6, 7, 6, 7, 6], B: [4, 3, 2, 2, 2, 4, 5, 6, 6, 3, 2, 1, 1, 1], ph: 'B1 B1 B1 B1 B1 A2 A2 A2 A2 B2 B2 B2 B2 B2', goal: '1'},
  '9 ABAB 멈춤만': {A: [6, 7, 6, 7, 6], B: [4, 3, 2, 2, 2, 4, 5], ph: 'B1 B1 B1 B1 B1 A2 A2', goal: '1'},
  '11 ABAB 자동 선택(직접 안 고름)': {A: [6, 7, 6, 7, 6], B: [4, 3, 2, 2, 2, 4, 5, 6, 6, 3, 2, 1, 1, 1], ph: 'B1 B1 B1 B1 B1 A2 A2 A2 A2 B2 B2 B2 B2 B2', goal: '1', design: ''},
  '12 단계 있는데 AB로 직접 고름': {A: [6, 7, 6, 7, 6], B: [4, 3, 2, 2, 2, 4, 5, 6, 6, 3, 2, 1, 1, 1], ph: 'B1 B1 B1 B1 B1 A2 A2 A2 A2 B2 B2 B2 B2 B2', goal: '1', design: 'AB'},
  '10 ABAB 2/3': {A: [6, 7, 6, 7, 6], B: [4, 3, 2, 2, 2, 2, 3, 2, 2, 2, 1], ph: 'B1 B1 B1 B1 B1 A2 A2 A2 B2 B2 B2', goal: '1'},
};
function project(c) {
  let day = 0;
  const mk = (vals, mins) => vals.map((v, i) => ({id: 's' + day, date: `2026-11-${String(++day).padStart(2, '0')}`, time: '09:00',
    mins: String(mins ? mins[i] : 40), setting: '국어', value: String(v), observer: '담임', note: ''}));
  const A = mk(c.A, c.Am), B = mk(c.B, c.Bm);
  if (c.ph) c.ph.split(' ').forEach((k, i) => { B[i].phase = k; });
  return {procs: {
    define: {data: {name: '예시 행동', measure: '빈도', unit: '회/40분'}},
    baseline: {data: {sessions: A, dir: c.dir != null ? c.dir : '줄이기', goal: c.goal, goalNote: '',
      fixed: !!c.fixed, fixedAt: c.fixed ? '2026-11-10T09:00:00' : ''}},
    intervene: {data: {sessions: B, design: c.design != null ? c.design : c.ph ? 'ABAB' : ''}},
  }};
}
const r2 = v => v == null ? null : Math.round(v * 100) / 100;
function summary(c) {
  const p = project(c);
  const out = {설계: vaDesign(p) || 'AB', 기초선판정: blJudge(p).cls, 기초선문구: blJudge(p).msg, 문장: evSentence(p)};
  if (vaDesign(p) === 'ABAB') {
    const r = vaCalcAbab(p);
    vaChartAbab(p, r, false); vaChartAbab(p, r, true);
    for (const m of ['cum', 'bar']) for (const sm of [false, true]) vaChartAlt(p, r.P, m, sm, r.goal, r.dec);
    Object.assign(out, {판정: r.v.cls, 맞은곳: r.k, 단계평균: r.P.map(q => q.v.length ? r2(q.m) : null), 주의: Object.keys(r.WN)});
  } else {
    const r = vaCalc(p);
    vaChart(p, r, false); vaChart(p, r, false, true); vaChart(p, r, true);
    const P = [{k: 'A', nm: '기초선', kind: 'a', v: r.A, S: r.sr.SA}, {k: 'B', nm: '중재', kind: 'b', v: r.B, S: r.sr.SB}];
    for (const m of ['cum', 'bar']) for (const sm of [false, true]) vaChartAlt(p, P, m, sm, r.goal, r.dec);
    Object.assign(out, {판정: r.v.cls, 수준: r.lvl, 중첩: r.ov, PND: r.pnd, NAP: r.nap, 안정: r.a.pct,
      경향A: r.tA ? r2(r.tA.slope) : null, 경향B: r.tB ? r2(r.tB.slope) : null, 계산안함: Object.keys(r.X), 주의: Object.keys(r.WN)});
  }
  return out;
}
const now = Object.fromEntries(Object.entries(CASES).map(([k, c]) => {
  try { return [k, summary(c)]; } catch (e) { console.log(`✗ ${k}: 계산·그래프 중 오류 — ${e.message}`); process.exit(1); }
}));

if (process.argv.includes('--update')) {
  fs.writeFileSync(GOLDEN, JSON.stringify(now, null, 1) + '\n');
  console.log('정답을 새로 저장했습니다:', Object.keys(now).length, '가지');
  process.exit(0);
}
const gold = JSON.parse(fs.readFileSync(GOLDEN, 'utf8'));
let bad = 0;
for (const [k, v] of Object.entries(now)) {
  const g = gold[k];
  if (!g) { console.log('정답 없음(새 예시):', k, '→ --update로 저장'); bad++; continue; }
  for (const f of new Set([...Object.keys(g), ...Object.keys(v)])) {
    if (JSON.stringify(g[f]) !== JSON.stringify(v[f])) { bad++; console.log(`✗ ${k} · ${f}\n   정답: ${JSON.stringify(g[f])}\n   지금: ${JSON.stringify(v[f])}`); }
  }
}
console.log(bad ? `✗ ${bad}곳이 정답과 다릅니다` : `✓ 예시 ${Object.keys(now).length}가지 모두 정답과 같습니다`);
process.exit(bad ? 1 : 0);
