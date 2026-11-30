// 모든 화면 기본 시험(스모크 테스트): 예시 프로젝트로 모든 절차 화면을 PC·폰·고대비로 열어 오류가 없는지만 본다.
// 쓰는 법: node scripts/smoke.mjs   (Playwright가 없으면 건너뛰고 통과로 친다)
// 자료는 앱이 처음 만드는 예시 프로젝트에 고리를 끼워 넣는다(POSTMORTEM G-002).
import fs from 'node:fs';
import path from 'node:path';
import {createRequire} from 'node:module';
import {fileURLToPath} from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const require = createRequire(import.meta.url);
let chromium;
try { ({chromium} = require('playwright')); } catch (e) { console.log('- 스모크 테스트 건너뜀(Playwright 없음)'); process.exit(0); }

const HOOK = 'if(firstRun&&!store.projects.length){store.projects.push(exampleProject());}';
const html = fs.readFileSync(path.join(here, '..', 'index.html'), 'utf8');
if (!html.includes(HOOK)) { console.log('✗ 스모크: 예시 생성 줄을 못 찾음(시험 고리 위치를 고쳐야 함)'); process.exit(1); }
const body = html.replace(HOOK, HOOK + 'if(window.__CASE)window.__CASE(store.projects[0]);');

// 회기가 있는 예시(ABAB 단계 포함)로 평가·기초선 그래프까지 그려지게 한다
const CASE = P => {
  const mk = (vals, off, pre) => vals.map((v, i) => ({id: pre + i, date: `2026-11-${String(off + i + 1).padStart(2, '0')}`, time: '09:00', mins: '40', setting: '국어', value: String(v), observer: '담임', note: i === 2 ? '메모' : ''}));
  Object.assign(P.procs.define.data, {name: '자리 이탈', measure: '빈도', unit: '회/40분'});
  P.procs.baseline.data.sessions = mk([6, 7, 5, 6, 7, 6], 0, 'bs');
  Object.assign(P.procs.baseline.data, {goal: '1', dir: '줄이기'});
  const B = mk([4, 3, 2, 2, 4, 5, 6, 3, 2, 1, 1], 6, 'is');
  'B1 B1 B1 B1 A2 A2 A2 B2 B2 B2 B2'.split(' ').forEach((k, i) => { B[i].phase = k; });
  P.procs.intervene.data.sessions = B;
};
const VIEWS = [['PC', 1280, 900, false], ['폰', 390, 844, false], ['고대비', 800, 1280, true]];
const IGNORE = /Failed to load resource|net::ERR|firebase|gstatic|favicon/i;

const b = await chromium.launch();
const bad = [];
let screens = 0;
for (const [vn, w, h, hc] of VIEWS) {
  const ctx = await b.newContext({viewport: {width: w, height: h}});
  if (hc) await ctx.addInitScript(() => { try { localStorage.setItem('pbs-contrast', '1'); } catch (e) {} });
  await ctx.route('http://pbs.test/**', r => r.fulfill({body, contentType: 'text/html'}));
  await ctx.addInitScript(`window.__CASE=${CASE.toString()};`);
  const p = await ctx.newPage();
  let where = '시작';
  p.on('pageerror', e => bad.push(`${vn} · ${where}: ${e.message}`));
  p.on('console', m => { if (m.type() === 'error' && !IGNORE.test(m.text())) bad.push(`${vn} · ${where}: ${m.text()}`); });
  await p.goto('http://pbs.test/index.html');
  await p.waitForTimeout(1200);
  await p.click('[data-act=open-proj]');
  await p.waitForTimeout(400);
  const cats = await p.$$eval('[data-act=open-cat]', l => [...new Set(l.map(e => e.dataset.key))]);
  const tap = async q => { if (!(await p.evaluate(q => { const e = document.querySelector(q); if (e) e.click(); return !!e; }, q))) throw new Error('못 찾음 ' + q); await p.waitForTimeout(200); };
  const toCat = async c => { await tap('[data-act=go-project]').catch(() => {}); await tap(`[data-act=open-cat][data-key="${c}"]`); };
  for (const c of cats) {
    where = '영역 ' + c;
    await toCat(c);
    await p.waitForTimeout(250);
    const procs = await p.$$eval('.proc-card[data-act=open-proc]', l => l.map(e => e.dataset.key));
    for (const k of procs) {
      where = '절차 ' + k;
      await toCat(c);
      await tap(`.proc-card[data-act=open-proc][data-key="${k}"]`);
      await p.waitForTimeout(300);
      screens++;
      const t = await p.evaluate(() => document.body.innerText);
      if (/문제가 생겼습니다/.test(t)) bad.push(`${vn} · ${where}: 화면에 '문제가 생겼습니다'`);
    }
  }
  await ctx.close();
}
await b.close();
if (bad.length) { console.log(`✗ 스모크: ${bad.length}곳 오류\n  ` + [...new Set(bad)].join('\n  ')); process.exit(1); }
console.log(`✓ 스모크: 화면 ${screens}곳(PC·폰·고대비) 오류 없음`);
