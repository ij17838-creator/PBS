# 작업 규칙

- 작업을 마치거나 대화(스레드)를 끝낼 때마다 `HANDOFF.md` 맨 위에 인수인계 항목을 추가한다.
  - 한 일, 확인한 것(시험하지 못한 것 포함), 알려진 한계, 코드 위치, 다음에 할 일을 적는다.
- 작업을 마치면 코드를 `main`에 반영한다.
- 사용자가 요청하지 않은 기존 코드·기능은 건드리지 않는다.
- 사용자에게 보이는 변화를 `main`에 올릴 때는 `index.html`의 `NOTICES` 맨 앞에 공지 항목을 넣는다(앱 안 '공지'에 보임).
  - android 폴더를 바꿨으면 `k:'apk'`, `PbsCounterPlugin`의 `ver`를 올리고 그 값을 `need`에 적는다. index.html만이면 `k:'web'`.
- 작업 전 `POSTMORTEM.md` 게이트 중 이번 변경에 해당하는 것만 확인한다. 평가·기초선 계산·판정·그래프를 바꿨으면 반영 전 `node scripts/va-check.mjs`가 통과해야 한다(G-001).
- 앱 코드를 고치거나 더하기 전에 `pbs-precheck` 스킬로 사전 점검부터 한다(작은 수정은 짧게).
  - 책·검사지·연수 자료나 새 개념을 앱에 넣을 때는 먼저 웹에서 저작권을 검색하고, 문장은 옮기지 말고 새로 쓰며 출처를 남긴다(G-006).
  - 커밋 전 자동 검사가 켜져 있는지 확인: `git config core.hooksPath`가 `.githooks`가 아니면 `git config core.hooksPath .githooks` (G-003).
