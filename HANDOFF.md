# 인수인계

작업이 끝나거나 대화(스레드)가 끝날 때마다 맨 위에 새 항목을 추가합니다.

---

## 2026-11-30 · 평가 화면 시각적 분석(판정 카드·근거 다섯 칸·계산 안 함/주의)
### 한 일
- 평가 1번 묶음 '기초선 대비 변화'를 시안(screens/시각적분석-시안) 그대로: 판정 카드+다음 할 일 버튼(누르면 결정 칸 고름, '기초선 더 재기'는 기초선으로) → 그래프 하나(평균·중앙 이분 경향선·범위 띠·겹침·즉각 변화·목표·회기 메모 핀) → 근거 다섯 칸(누르면 선 켜짐) → '자세히'(계산식·PND·NAP) → '크게 보기'(전자칠판, 600px 미만 숨김)
- 기초선 안정 기준을 교재대로 평균 ±15%·80%(BL_BAND 0.15, 경향 판정은 BL_TREND 0.25 그대로)
- 계산 안 함(⊘+이유): 빈도 평균<3이면 ±15% 판정, 바닥값(감소 0·증가 최댓값 100%) PND, 점 4개 미만 경향선. 주의(!): 기초선 3~4회기, 기초선이 이미 좋아지는 방향, 관찰 분 다름(가장 흔한 분 기준 환산)
- evSentence(평가 문장·AI·보고서)도 vaCalc 값으로: 환산·PND 대신 NAP·기초선 경향 단서·평균 낮음 문장. 공지 2026-11-30-1(web). 앱 재시작만
### 확인한 것
- Playwright 예시 4가지(효과 있음·행동 적음·기초선 이미 감소·늘리기)×PC·다크·폰·크게 보기·기초선 화면: 숫자 손계산과 같음, 페이지 오류 없음
- 시험 못 함: 실제 탭·전자칠판 터치, 지속·지연·강도 측정 실제 자료, 30회기 넘는 그래프 글자 겹침
### 알려진 한계
- 설계 틀은 AB만(ABAB·중다기초선은 회기별 상황 칸이 있어야 함 = 3번 과제). 판정 기준 바뀌어 예전 프로젝트 판정 문구가 달라질 수 있음(2번 과제에서 다룸)
### 코드 위치 (index.html)
- CSS .va-*, VA_*·vaUI·vaSeries·vaCalc·vaChart·vaCells·vaCav·vaNext·vaVerdict·vaMore·vaBig·vaView·vaRefresh(memoFields 앞), 액션 va-tog·va-more·va-big·va-next, blStats·blJudge·blChart·blCompare(pndX)·evSentence
### 다음에 할 일
- 2번: 헷갈림 줄이기(판정 바뀜 알림·확정 기초선 유지, 판정 과신 막기, 목표 방향 미선택 기본값). 3번: 다른 설계 틀·고대비 색·폰/탭. 그 뒤 개념 모음(docs/시각적분석-개념모음.md)을 스킬로

## 2026-11-29 · 편의성 작업 정리 문서(코드 변경 없음)
### 한 일
- 11-03~11-28 편의성 작업을 앱(apk) 전용·브라우저/앱 공통·폰·태블릿·PC·전자칠판·없앤 기능으로 나눈 정리 문서(Claude 문서 'PBS 기록 앱 편의성 작업 정리'). 앱 화면 변화 없음, 공지 없음.
### 확인한 것
- 근거: HANDOFF.md·HANDOFF-ARCHIVE.md 154개 항목, FEATURES.md, guides/실기기-점검표.md.
- 전자칠판: 특정 제품 연동 기록 없음(브라우저·안드로이드 앱으로 같은 공유 프로젝트를 여는 방식). 실제 칠판 시험 기록 없음.
### 다음에 할 일
- 사용자 문서 검토 후 고칠 곳 반영. 학교 칠판 종류(윈도우/안드로이드) 확인되면 문서 5장에 적기.

## 2026-11-28 · AI 도우미에 클로드(Opus·Sonnet) 추가
### 한 일
- AI 설정 모델 칩에 Claude Opus(claude-opus-5-5)·Claude Sonnet(claude-sonnet-5-5) 추가(사용자 요청으로 하이쿠는 뺌). 클로드를 고르면 'Claude API 키' 칸(가림)이 나오고, 키를 넣으면 중재 제안·실행 기록·평가 문장·흐름 읽기·보고서가 모두 클로드로 감
- 클로드는 Firebase를 거치지 않고 브라우저에서 Anthropic API로 바로 부름(공식 SDK 1.8.0을 jsDelivr에서 불러옴, 로그인 없어도 키만 있으면 됨). 사고 늘 켜짐·effort high, 안전 거절 시 서버 대체 모델(fallbacks 'default'). 공지 2026-11-28-1(web). 앱 재시작만
### 데이터
- 키는 이 기기 localStorage 'pbs-ai-ckey'에만(서버·계정 동기화 없음, 기기마다 따로 넣기). 모델은 기존 'pbs-ai'.model
### 확인한 것
- Anthropic API의 CORS 사전 요청(브라우저 직접 호출 헤더·authorization 허용, allow-origin *) curl로 확인
- Playwright(가짜 API 응답): 틀린 키 → '키가 맞지 않습니다', 맞는 키 → 연결됨(Opus·Sonnet), 칩 바꿔도 키 유지, 제미나이 고르면 키 칸 없음, 페이지 오류 없음. 화면 screens/AI-클로드/
- 시험 못 함: 실제 키로 실제 호출(키 없음), jsDelivr SDK 실제 로딩(작업 환경에서 막힘, 같은 버전 로컬 번들로 대신 시험), 탭·폰 앱
### 알려진 한계
- 키가 기기 브라우저 저장소에 그대로 있음(공용 기기 주의). 요금은 사용자의 Anthropic 콘솔 크레딧(구글 크레딧과 별개)
- SDK 1.x는 키를 Authorization: Bearer로 보냄(정상)
### 코드 위치 (index.html)
- AI_MODELS·AI_CKEY_KEY·ANTHROPIC_SDK·aiIsClaude·aiCKey·aiCKeySet·aiClaudeSdk·aiClaudeErr·aiClaude, aiCall 첫 줄 분기, aiAvail·aiReady, aiDlgOpen·aiDlgSave(#ai-ckey), CSS .ai-box input[type=password]
### 다음에 할 일
- 사용자: console.anthropic.com에서 키 만들기 → AI 설정에서 Claude Opus 고르고 키 넣고 '연결 시험'

---

