// 저작권 위험 문구 검사(POSTMORTEM G-006). 커밋 전 훅이 자동으로 돌린다.
// 방법(수준·경향·±15%·PND 등)은 자유. 막는 것: 책·검사지를 직접 가리키는 문장, 검사 문항 원문, 출처 줄 빠짐.
// 새로 막을 낱말은 scripts/copyright-blocklist.json의 phrases에 더한다(원문 문장 대신 특징적인 짧은 조각만).
import fs from 'fs';
const root = new URL('..', import.meta.url);
const html = fs.readFileSync(new URL('index.html', root), 'utf8');
const block = JSON.parse(fs.readFileSync(new URL('scripts/copyright-blocklist.json', root), 'utf8'));

// 주석은 화면에 안 보이므로 뺀다(코드 메모의 '교재 13~14장' 같은 말은 허용)
const body = html.replace(/\/\*[\s\S]*?\*\//g, ' ').replace(/<!--[\s\S]*?-->/g, ' ');
const lines = body.split('\n');
const errs = [];
const where = re => { const out = []; lines.forEach((l, i) => { const m = l.match(re); if (m) out.push(`${i + 1}줄 "${l.slice(Math.max(0, m.index - 15), m.index + 35).trim()}"`); }); return out; };

// 1) 책·자료를 직접 가리키는 표현: 화면에 그림·표 번호나 '교재 예/그림/:'를 쓰지 않는다
for (const [re, why] of [
  [/교재\s*(예|그림|표|:|의\s)/, '교재 예시·그림을 직접 가리킴 → 일반 설명으로 새로 쓰기'],
  [/(그림|표)\s*1[0-9]\s*[-–]\s*\d+/, '책의 그림·표 번호 → 빼고 새 예시로'],
  ...block.phrases.map(p => [new RegExp(p.re), p.why])
]) where(re).forEach(w => errs.push(`${why}: ${w}`));

// 2) QABF 기본 문항이 예전 원문(해시 목록)과 같으면 실패
const m = html.match(/const QABF_DEFAULT_ITEMS=(\[.*?\]);/), mh = html.match(/const QABF_OLD_H=(\[.*?\]);/);
if (!m || !mh) errs.push('QABF_DEFAULT_ITEMS·QABF_OLD_H를 찾지 못함(이름이 바뀌었으면 이 검사도 고치기)');
else {
  const h = t => { let x = 0x811c9dc5; for (const c of String(t)) { x ^= c.codePointAt(0); x = Math.imul(x, 16777619) >>> 0; } return x.toString(36); };
  const old = new Set(JSON.parse(mh[1]));
  JSON.parse(m[1]).forEach((t, i) => { if (old.has(h(t))) errs.push(`QABF 문항 ${i + 1}이 원 검사 문장과 같음 → 앱 말투 요약으로`); });
}

// 3) 출처 줄이 남아 있어야 한다
for (const [re, what] of [[/class="va-book va-src"/, '평가 > 자세히 방법 출처 줄(.va-src)'], [/QABF: Matson &amp; Vollmer/, 'QABF 출처(Matson & Vollmer)']])
  if (!re.test(html)) errs.push(`출처 줄이 없어짐: ${what}`);

if (errs.length) { console.log('✗ 저작권 검사: ' + errs.length + '곳'); errs.forEach(e => console.log('  - ' + e)); process.exit(1); }
console.log('✓ 저작권 검사: 책·검사지 직접 인용 없음, 출처 줄 있음');
