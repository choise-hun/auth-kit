# 진행 — AUTH-kit (AK)

> 새 세션은 이 파일과 [AK_구현명세.md](AK_구현명세.md)를 읽고 시작한다. 한 세션에 한 단계만 한다.

- **승인 범위(2026-12-26):** 명세 확정, 공개 저장소 `choise-hun/auth-kit` 생성. Release 게시, 앱 저장소 push, 운영 배포는 직전에 확인받는다. PR 머지는 사용자가 한다. 앱별 구조는 명세 §1의 표로 확정.
- **원본:** 이 저장소의 두 문서가 원본이다(2026-12-26 이전).

## 단계 표

| 단계 | 내용 | 선행 | 저장소 | 상태 |
| --- | --- | --- | --- | --- |
| AK-1 | 저장소와 서버 모듈, 0.1.0 배포 | 명세 승인, 저장소 생성 승인 | auth-kit | **완료(2026-12-26)** |
| AK-3 | doloop 서버 적용 | AK-1 완료 | doloop | **완료(2026-12-26)** |
| AK-6 | desk를 전용 Supabase와 kit으로 전환 | AK-3 배포 뒤 이상 없음, 단계 명세 확정 | desk | **[명세](AK-6_구현명세.md) 확정(2026-12-26).** 6a·6b·6c 완료 → **6e 머지 완료** → [6d PR #55](https://github.com/choise-hun/dontcleanmydesk/pull/55) 머지 완료(2026-12-28). 서버 초기화·T22 완료, 실제 검증 잔여분은 WP-9로 이월 |
| AK-2 | drawyourhtml 서버 적용 | AK-3 배포 뒤 이상 없음, 진행 중인 배포 작업 종료 | drawyourhtml | **완료(2026-12-28)** · [PR #75](https://github.com/choise-hun/drawyourhtml/pull/75) 머지, 운영 배포, V5·V7 통과 |
| AK-7 | 관문: 앱별 토큰 구분 실제 시험 | 명세 확정, 시험 프로젝트 자리 결정과 생성 승인 | auth-kit | **[명세](AK-7_구현명세.md) 확정(2026-12-28).** 자동 시험 작성 완료, 시험 프로젝트 생성 승인 대기 |
| AK-8 | drawyourhtml·libproject 묶기 | AK-2·AK-7 완료, 단계 명세 확정 | drawyourhtml, `choise-hun/libproject` | 대기(명세 없음) |
| AK-4 | 웹 모듈과 drawyourhtml 웹 적용 | - | auth-kit, drawyourhtml | **보류** |
| AK-5 | doloop 웹 적용 여부 결정 | AK-4 | doloop | **보류** |

표의 순서대로 진행한다. ID는 처음 정한 것을 그대로 쓴다.

## 사용자 결정

| ID | 결정 | 추천 | 상태 |
| --- | --- | --- | --- |
| Q1 | 공개 저장소 `choise-hun/auth-kit` 생성 | 생성 | **승인(2026-12-26)** |
| Q2 | 이메일·앱 로그인을 1차에서 제외 | 제외 | **제외로 확정(2026-12-26)** |
| Q3 | 웹 모듈(AK-4)과 doloop 웹 적용(AK-5) | 만들지 않고 공식 SDK 사용 | **보류로 확정(2026-12-26)** |
| Q4 | libproject의 대상 저장소 | 개인 저장소 | **`choise-hun/libproject`로 확정(2026-12-26).** 팀 저장소는 바꾸지 않는다 |
| Q5 | desk 로그인 수단 | Google만 | **Google과 이메일·비밀번호 둘 다(2026-12-26)** |
| Q6 | desk의 기존 시험 계정과 데이터 | 서버만 버리고 기기 노트는 유지 | **서버와 기기 모두 초기화(2026-12-26).** 실행은 AK-6d에서 직전에 확인받는다 |
| Q7 | desk 전용 Supabase 프로젝트 | 무료로 생성 | **무료로 생성(2026-12-26).** AK-6b를 시작할 때 직전에 확인받는다 |
| Q8 | desk에서 다른 계정으로 로그인하면 | 묻고 나서 기기의 노트를 비우고 바꾸기 | **추천대로(2026-12-28).** AK-6e로 AK-6d보다 먼저 한다 |

## 새 세션 시작문

### AK-6a (desk 서버)

```text
AUTH-kit AK-6a(desk 서버를 kit으로 전환)를 구현해줘. 이번 범위는 AK-6a만이야.
먼저 읽어: auth-kit 저장소의 진행_AK.md 와 AK-6_구현명세.md §2~§4·§8~§10, README.md(kit 받는 방법), desk 저장소(dontcleanmydesk)의 CLAUDE.md, 개발산출물/인수인계_메모.md, .team_docs/rules/backend-kotlin.md.
선행 조건: AK-6 명세 PR이 머지됨. auth-kit main을 받아줘. 머지되지 않았으면 멈추고 알려줘.
작업 위치: ~/code/desk 는 다른 작업의 미커밋 변경이 있으니 파일, 브랜치, stash를 건드리지 마. desk 저장소를 ~/code/desk-ak6 에 새로 받아 main에서 step/AK-6a 브랜치로 시작해줘.
시작하기 전에 확인: desk의 열린 PR과 바꿀 파일이 겹치는지, 기준 커밋 0122306 뒤에 서버 코드가 바뀌었는지. 명세와 실제 코드가 다르면 먼저 보고해줘.
목표: kit 0.1.0으로 토큰 검증, v1_users를 v1_accounts로 대체(push 잠금 포함), /v1/auth와 비밀번호·refresh 코드 제거, JWT_SECRET을 FILE_SIGNING_SECRET으로 변경. 바꿀 파일은 명세 §8의 6a 행이야.
검증: 명세 §9의 T1~T8. T3과 T5는 H2와 PostgreSQL 둘 다. 못 본 것은 미검증으로 적기.
지킬 것: 앱(app/) 코드는 바꾸지 않기. Kotlin·Ktor 버전 올리지 않기. 다른 앱의 Supabase, DB, 환경변수는 바꾸지 않기. 로컬 도커를 새로 빌드하거나 볼륨을 지우지 않기. Supabase 프로젝트는 만들지 않기(AK-6b에서).
Git: 구현부터 PR과 CI·리뷰 확인까지 이 세션에서 해줘. push는 직전에 확인받기. PR 머지는 내가 할게.
끝나면 진행_AK.md를 갱신하고 AK-6b 시작문을 알려줘. AK-6b와 AK-2는 시작하지 않기.
```

### AK-6b (desk 웹·앱)

```text
AUTH-kit AK-6b(desk 웹·앱의 이메일 로그인과 세션)를 진행해줘. 이번 범위는 AK-6b만이야.
먼저 읽어: auth-kit 저장소(~/code/auth-kit-repo)의 진행_AK.md 와 AK-6_구현명세.md §2·§5~§11, desk 저장소의 CLAUDE.md, app/AGENTS.md, 개발산출물/결과/AK-6a_서버_토큰검증.md, 개발산출물/인수인계_메모.md, .team_docs/rules/frontend-state.md, frontend-ux.md.
선행 조건: desk PR #51(AK-6a)이 머지됨. 머지되지 않았으면 멈추고 알려줘.
먼저 할 일: auth-kit의 진행_AK.md에 AK-6a 결과(desk PR #51)와 이 시작문을 적어줘.
작업 위치: ~/code/desk 는 건드리지 마. ~/code/desk-ak6 에서 main을 받아 step/AK-6b 브랜치로 시작해줘.
시작하기 전에 확인: desk의 열린 PR과 login*, settings*, syncEngine.ts가 겹치는지. @supabase/auth-js의 현재 버전과 명세 A1·A4·A7의 동작이 그대로인지 공식 문서와 코드로 확인. 명세와 다르면 먼저 보고해줘.
Supabase: desk 전용 무료 프로젝트를 서울 리전에 만들기. 생성 직전에 비용(월 0달러)을 보여 주고 확인받기. 만든 직후 JWKS의 alg가 ES256 또는 RS256인지 보고, 아니면 멈추고 묻기. 콘솔에서 내가 할 설정은 목록으로 알려줘.
목표: AuthPort, 세션 저장, 이메일 로그인·가입·비밀번호 재설정, 복귀 처리. 바꿀 파일은 명세 §8의 6b 행이야. 화면은 시안을 먼저 확정받고 구현하기.
검증: 명세 §9의 T9~T16. 화면은 직접 열어 조작하고 스크린샷으로 확인하기. 못 본 것은 미검증으로 적기.
지킬 것: Google 로그인은 넣지 않기(AK-6c). 서버 코드와 Expo·Kotlin·Ktor 버전은 바꾸지 않기. 다른 앱의 Supabase, DB, 환경변수는 바꾸지 않기. 도커 볼륨과 기존 노트는 지우지 않기(AK-6d). secret 키와 service_role 키는 쓰지 않기.
Git: 구현부터 PR과 CI·리뷰 확인까지 이 세션에서 해줘. push는 저장소마다 직전에 확인받기. PR 머지는 내가 할게.
끝나면 진행_AK.md를 갱신하고 AK-6c 시작문을 알려줘. AK-6c와 AK-2는 시작하지 않기.
```

### AK-6c (desk Google 로그인)

```text
AUTH-kit AK-6c(desk 웹·앱의 Google 로그인)를 진행해줘. 이번 범위는 AK-6c만이야.
먼저 읽어: auth-kit 저장소(~/code/auth-kit-repo)의 진행_AK.md 와 AK-6_구현명세.md §2·§5~§11, desk 저장소의 CLAUDE.md, app/AGENTS.md, 개발산출물/결과/AK-6b_이메일_로그인.md, 개발산출물/명세/화면계약_로그인.md, 개발산출물/인수인계_메모.md, .team_docs/rules/frontend-ux.md.
선행 조건: desk의 AK-6b PR과 auth-kit의 docs/AK-6b PR이 머지됨. 머지되지 않았으면 멈추고 알려줘.
작업 위치: ~/code/desk 는 건드리지 마. ~/code/desk-ak6 에서 main을 받아 step/AK-6c 브랜치로 시작해줘.
시작하기 전에 확인: desk의 열린 PR과 authPort*, login*, app.json이 겹치는지. expo-web-browser의 Expo 권장 버전, 명세의 Google 로그인 방식과 A10이 공식 문서와 맞는지. 명세와 다르면 먼저 보고해줘.
목표: Google 로그인 버튼, 웹 이동과 복귀, 앱의 인증 창과 복귀, 취소와 오류 안내. provider_token은 저장하지 않기. 바꿀 파일은 명세 §8의 6c 행과 AK-6b에서 만든 authCore.ts, useLoginFlow.ts, 가짜 인증 서버(authorize 추가)야. 버튼 위치는 시안을 먼저 확정받고 구현하기.
검증: 명세 §9의 T17~T19와 AK-6b의 E2E 전체. iOS 시뮬레이터에서 직접 조작하고 스크린샷으로 확인하기. 못 본 것은 미검증으로 적기.
지킬 것: 실제 프로젝트 로그인과 데이터 초기화는 하지 않기(AK-6d). 서버 코드와 Expo·Kotlin·Ktor 버전은 바꾸지 않기. 다른 앱의 Supabase, DB, 환경변수는 바꾸지 않기. 도커 볼륨과 기존 노트는 지우지 않기. secret 키, service_role 키, Google client secret은 코드와 채팅에 쓰지 않기. 콘솔에서 내가 할 설정은 목록으로 알려줘.
Git: 구현부터 PR과 CI·리뷰 확인까지 이 세션에서 해줘. push는 저장소마다 직전에 확인받기. PR 머지는 내가 할게.
끝나면 진행_AK.md를 갱신하고 AK-6d 시작문을 알려줘. AK-6d와 AK-2는 시작하지 않기.
```

### AK-6d 후속 확인

desk 완성 검증(WP-9)에서 아래 실행 기록의 미검증 항목을 이어 간다. 옛 서버 볼륨 삭제를 반복하지 않는다.

### AK-2

```text
AUTH-kit AK-2(drawyourhtml 서버 적용)를 진행해줘. 이번 범위는 AK-2만이야.
auth-kit 저장소의 진행_AK.md 와 AK_구현명세.md 를 먼저 읽어.
대상 저장소: drawyourhtml. 저장소의 작업 규칙과 진행 파일도 먼저 확인해줘.
선행 조건: AK-3 배포 뒤 이상 없음(V7 통과, 2026-12-26), drawyourhtml의 진행 중인 배포 작업 종료. 충족되지 않았으면 멈추고 알려줘.
목표: 서버의 검증기 사본을 지우고 kit 0.1.0을 사용. V5 통과 후 PR 작성, 머지와 배포 뒤 V7 확인.
지킬 것: 앱별 Supabase, DB, 환경변수, 기존 로그인 저장 키는 바꾸지 않기. SDK·Kotlin·React 버전을 함께 올리지 않기. 명세와 실제 코드가 다르면 먼저 보고하기.
승인: 저장소 생성, Release 배포, 운영 배포는 직전에 확인받기. PR 머지는 내가 할게.
검증: 명세 §9의 해당 항목을 자동 시험으로 확인하고, 못 본 것은 미검증으로 적기. 실기 테스트는 요구하지 않기.
끝나면 진행_AK.md를 갱신하고 다음 단계 시작문을 알려줘.
```

AK-8은 `choise-hun/libproject`를 새 폴더에 받아 진행한다. AK-8은 단계 명세를 쓸 때, AK-7은 시험 프로젝트 생성을 승인받을 때 시작문을 만든다.

## 실행 기록

### 2026-12-26 명세 작성

- 두 앱의 `main`을 읽어 비교했다. 앱 코드는 바꾸지 않았고 시험이나 빌드도 실행하지 않았다.
- 미실행: AK-1~5 전부. Release로 받는 배포 방식은 미검증이다.

### 2026-12-26 AK-1

- 저장소를 만들고 두 문서를 옮겼다. 변경 불가 릴리스를 켰다.
- **배포 방식 확인:** 시험용 `v0.0.1-probe`를 게시하고 두 앱의 원본 Dockerfile을 임시 사본에서 빌드했다. 앱 저장소는 바꾸지 않았다.

| Dockerfile | 인증 없이 받기 | 해시가 다르면 실패 |
| --- | --- | --- |
| drawyourhtml `backend/Dockerfile` | 통과 | 통과 |
| doloop `Dockerfile`(jar, tgz) | 통과 | jar 통과 |
| drawyourhtml `frontend/Dockerfile`(tgz) | 통과. 공개 설정 3개는 가짜 값 | 통과(`npm ci` 단계만) |

- **서버 모듈:** drawyourhtml `9ff1f0f`의 검증기를 `jvm/`으로 옮겼다. 바뀐 것은 패키지, 예외 형, `parseBearer` 분리, 주석이다.
- **V1~V3:** 자동 시험 13개 통과(JDK 21).
- **남은 일:** PR 머지 → `0.1.0` 게시 승인 → 두 Dockerfile에서 `0.1.0`으로 V4 확인.
- **결정 대기:** 키 조회 중에 들어온 요청의 처리 1건 → AK-1b에서 고쳤다.

### 2026-12-26 AK-1b

- **구조 확정:** doloop과 desk는 전용 Supabase, drawyourhtml과 libproject는 하나를 함께 쓴다. 웹 모듈은 보류한다. 명세 §1·§3·§4·§5·§8·§9·§11을 고쳤다.
- **`client_id` 검사(J8):** 선택 설정 `allowedClientIds`를 더했다. 정하지 않으면 전과 같다.
- **키 조회 대기(J9):** 첫 조회 중에 들어온 정상 토큰이 401이 되던 것을 고쳤다. 조회 전체를 5초로 제한하고, 첫 조회가 취소되면 다음 요청이 이어받는다. 이 세 시험은 고치기 전 코드에서 실패하는 것을 확인했다.
- **V1~V3, V13:** 자동 시험 20개 통과(JDK 21).
- **미검증:** V4(`0.1.0` 게시 뒤), V14·V15, desk(Kotlin 2.4.21, Ktor 3.5.2)에서 kit을 읽는지.
- PR #2 머지(2026-12-26). **남은 일:** `0.1.0` 게시 승인 → V4 확인.

### 2026-12-26 AK-1 완료

- `v0.1.0`을 게시했다(`main` `931dcdb`, 변경 불가). 인증 없이 받아 `SHA256SUMS`와 대조했다.
- jar SHA-256: `e412c4c24c4757174c41b65ca5e5edb857f47c77448089cf6de2c1b761f149c4`. 로컬(macOS)과 CI(Linux) 빌드의 해시가 같다.
- **V4:** 두 앱의 `main`을 임시 사본으로 꺼내 kit 설정과 호출 코드만 더하고 원본 Dockerfile로 빌드했다. 앱 저장소는 바꾸지 않았다.

| Dockerfile | `0.1.0` 받아 빌드 | 해시가 다르면 실패 |
| --- | --- | --- |
| drawyourhtml `backend/Dockerfile`(`9ff1f0f`) | 통과 | 통과 |
| doloop `Dockerfile`(`98108e4`) | 통과 | 통과 |

- V4는 빌드까지만 본다. 앱을 실행한 요청 처리는 AK-2·AK-3의 V5~V7에서 확인한다.
- 배포에 쓰는 자동 빌드 환경에서 Release를 받는지는 미검증이다. 각 앱의 적용 PR에서 확인한다.

### 2026-12-26 AK-3 완료

- doloop [PR #191](https://github.com/choise-hun/doloop/pull/191) 머지(`32b98dd9`). 서버의 검증기 사본을 지우고 kit `0.1.0`을 쓴다. 전용 Supabase라 `allowedClientIds`는 정하지 않았다.
- **V6:** doloop 서버 전체 시험 559개 통과. 자세한 내용은 doloop의 `개발산출물/결과/AK-3.md`에 있다.
- **배포:** 머지 커밋의 [main CI](https://github.com/choise-hun/doloop/actions/runs/51925431457)와 [Deploy to Cloud Run](https://github.com/choise-hun/doloop/actions/runs/51926152289)이 성공했다. 배포용 자동 빌드 환경에서도 Release를 받는다(AK-1의 미검증 항목 해소).
- **V7:** 통과. 배포 직후 약 8분(09:11~09:19 UTC)을 봤다.

| 확인 | 결과 |
| --- | --- |
| 새 리비전 | 트래픽 100%. 서비스와 작업(Job)의 이미지가 머지 커밋의 이미지와 같다 |
| `/api/health` | 200 |
| 토큰 없음 | 401 |
| 위조 토큰 | 모두 401: 형식 오류, 모르는 `kid`, `alg: none`, HS256, 실제 `kid`에 가짜 서명 |
| `alg`가 배열, `kid`가 객체 | 401. 같은 요청이 배포 전 리비전에서는 500이었다 |
| CORS | 앱 출처 2개는 허용, 모르는 출처는 403(사전 요청 포함) |
| 로그 | 시작 1회, 재시작 0, ERROR 0. 점검 요청 말고는 인증 거절이 없다 |
| cron | 매분 도는 2종이 각 8회 모두 200. 토큰 없음과 위조는 401 |

- **첫 키 조회 대기(J9):** 이전 배포들에서는 직후의 첫 `notion-push`가 401이 되는 일이 반복됐다. 이번 배포에서는 처음부터 200이었다. 한 번의 배포에서 본 결과다.
- **미검증:**
  - 실제 사용자의 로그인 요청. 관찰한 동안 로그에 없었다.
  - 매시 cron 1종과 매일 cron 2종의 새 리비전 실행. 예정 시각이 되지 않았다.
  - 8분보다 긴 시간의 안정성.

### 2026-12-26 AK-6 명세 작성

- [AK-6_구현명세.md](AK-6_구현명세.md)를 썼다. desk `main` `0122306`을 읽기만 했고 구현은 시작하지 않았다.
- **kit `0.1.0`을 desk에서 읽는지:** 통과. Kotlin 2.4.21, Ktor 3.5.2의 임시 사본에서 기존 서버 시험 32개와 확인용 시험 1개가 통과했다. 다른 프로젝트의 토큰은 401이고, 해시가 다르면 빌드가 실패한다(AK-1b의 미검증 항목 해소).
- **시작문과 달랐던 점:** 사용자 표가 동기화 잠금에도, `JWT_SECRET`이 첨부 파일 주소 서명에도 쓰인다. 둘 다 그냥 지울 수 없어 대신할 방법을 명세에 적었다.
- **메일 제약:** 2026-06-03 이후 만든 무료 프로젝트는 기본 메일의 문구를 바꿀 수 없어 코드 입력 대신 링크를 쓴다. 기본 메일은 조직 팀원에게만 가므로 공개 전에 SMTP가 필요하다.
- **미검증:** 실제 Supabase 프로젝트에서의 동작 전부, Expo 앱에서의 SDK 실행, 회사 Windows PC에서 Release 받기.

### 2026-12-26 AK-6a 완료

- desk [PR #51](https://github.com/choise-hun/dontcleanmydesk/pull/51) 머지(`e42fb4b`). 서버는 kit `0.1.0`으로 토큰을 검증만 한다. 자세한 내용은 desk의 `개발산출물/결과/AK-6a_서버_토큰검증.md`에 있다.
- **T1~T8:** 통과. 서버 시험 38개(H2), 인증·동기화 18개(PostgreSQL 17). T3·T4·T5는 두 DB 모두에서 봤다.
- **AK-6b를 머지할 때까지 desk `main`의 로그인과 동기화는 동작하지 않는다.** 미배포라 사용자 영향은 없다.
- **미검증:** 실제 Supabase 토큰(T20), 앱과 연결한 로그인(AK-6b), 도커 이미지 빌드, 회사 Windows PC에서 Release 받기.

### 2026-12-26 AK-6b 완료

- desk [PR #52](https://github.com/choise-hun/dontcleanmydesk/pull/52) 머지(`9f0e44a`). 이메일 로그인, 가입, 재설정, 메일 링크 복귀를 `@supabase/auth-js` 2.121.0으로 한다. 자세한 내용은 desk의 `개발산출물/결과/AK-6b_이메일_로그인.md`에 있다.
- **T9~T16:** 통과. 가짜 인증 서버를 썼다. 단위 시험 346개, E2E 259개. 기존 실패 1건(`W1-04`)은 desk `main`에서도 같다.
- **Supabase:** 전용 프로젝트 `desk`를 서울 리전에 무료로 만들었다(Q7). JWKS의 `alg`는 ES256이다.
- **시뮬레이터에서만 드러난 결함:** 로그인한 계정을 읽을 때마다 새 객체를 만들어 iOS 앱이 꺼졌다. 같은 값이면 같은 객체를 주도록 고쳤다.
- **명세와 달랐던 점:** 웹에서도 세션 저장 파일을 따로 둬야 했고, 로그인 SDK를 서비스 워커의 미리 받기에서 빼야 했다. §8 표에 없는 파일은 desk 결과 문서에 적었다.
- **미검증:** 실제 프로젝트 로그인과 메일(T20), 실기기의 메일 링크 복귀, Android 실행.
- **콘솔에서 할 일:** 아래 AK-6c의 표에 모았다.

### 2026-12-27 AK-6c 완료

- desk [PR #53](https://github.com/choise-hun/dontcleanmydesk/pull/53) 머지(`5e05197`). 웹은 같은 탭 이동, 앱은 인증 창(`expo-web-browser` 58.0.6)으로 Google 로그인을 한다. 자세한 내용은 desk의 `개발산출물/결과/AK-6c_Google_로그인.md`에 있다.
- **T17~T19:** 통과. 가짜 인증 서버를 썼다. 단위 시험 359개. E2E 263개 가운데 한 번에 돌렸을 때 실패한 3개는 따로 다시 돌려 통과했다. 그중 `W1-04`는 정적 서버가 304를 주지 않으면 실패한다.
- **사용자 결정(2026-12-27):** 버튼은 `로그인` 아래, Google 회색형, 취소와 오류 문구를 모두 보인다.
- **명세와 달랐던 점:** `app.json`은 바꿀 필요가 없었다. 설치된 Expo의 권장판이 58.0.6이라 웹 문서의 58.1.0을 쓰지 않았다. §8 표에 없는 파일은 desk 결과 문서에 적었다.
- **찾아 고친 결함:** Android에서 복귀 주소가 두 번 오면 두 번째 처리가 첫 번째를 취소시켜 로그아웃될 수 있었다. 같은 `code`는 한 번만 처리한다.
- **미검증:** 실제 Google·Supabase 로그인, 실기기 복귀, Android 실행, VoiceOver·TalkBack.

**콘솔에서 할 일(AK-6d 전까지, 사용자).** AK-6b에서 남은 것까지 모두 적었다. 비밀값은 콘솔에만 넣는다.

| 곳 | 할 일 |
| --- | --- |
| Google Cloud | desk 전용 프로젝트를 새로 만든다 |
| Google Cloud, 동의 화면 | 앱 이름과 메일을 넣고 범위는 `openid`, `email`, `profile`만 둔다. 게시 상태가 시험이면 본인 계정을 시험 사용자로 넣는다 |
| Google Cloud, OAuth 클라이언트 | 종류는 웹. 승인된 자바스크립트 출처는 `http://localhost:8081`, 리디렉션 주소는 Supabase의 Google 설정 화면에 나오는 콜백 주소 |
| Supabase `desk`, 로그인 수단 | Google을 켜고 클라이언트 ID와 비밀값을 넣는다. 이메일 확인은 켜 두고, 비밀번호는 최소 8자, 익명 로그인은 꺼 둔다 |
| Supabase `desk`, 복귀 주소 | `http://localhost:8081/login`, `dontcleanmydesk://login` |
| Supabase `desk`, Data API | 끈다 |

### 2026-12-28 AK-6d 중간 기록(6e 머지 전 시점)

실제 로그인을 확인하다 계정을 바꿀 수 없는 결함이 드러나, AK-6e를 먼저 하고 6d는 멈췄다.

| 항목 | 상태 |
| --- | --- |
| `docker-compose.yml` 환경변수 전달 | 구현함. `step/AK-6d`는 아직 push하지 않았다(맥의 `~/code/desk-ak6`에만 있다) |
| 콘솔 설정 | 밖에서 보이는 것은 목록과 맞다: ES256, 이메일·Google 켜짐, 메일 확인 켜짐, Data API 꺼짐. 비밀번호 최소 길이는 볼 수 없다 |
| T20 | 이메일과 Google(웹)로 로그인한 토큰이 desk 서버에서 200이다. `iss`·`kid`가 doloop과 다른지는 아직 비교하지 않았다 |
| T21 | 웹 브라우저 두 개에서 동기화되고, 한쪽을 로그아웃해도 다른 쪽이 유지된다. 남은 쪽의 토큰 갱신은 아직 보지 못했다 |
| T22 | `main`에 도커 설정만 더한 상태에서 서버 38개, 단위 359개, E2E 263개 통과. AK-6e를 합친 뒤 다시 돌린다 |
| 초기화 | 하지 않았다. 옛 볼륨 `desk_room-data`에는 노트가 없고 옛 시험 계정 5개와 16바이트 파일 1개만 있다. 멈춘 컨테이너 `desk-server-1`이 이 볼륨을 쓴다 |

- 확인용 도커는 프로젝트 `desk-ak6`(새 볼륨 `desk-ak6_room-data`)로 따로 띄워 두었다.
- **미검증:** 가입 메일 링크로 돌아와 로그인된 화면(토큰 교환까지는 성공), 재설정 메일, 앱에서 실제 프로젝트 로그인, 실기기.

### 2026-12-28 AK-6e 구현·머지 완료

- desk [PR #54](https://github.com/choise-hun/dontcleanmydesk/pull/54)를 main에 머지했다(`5f1051f`). 다른 계정으로 로그인하면 묻고, 확인하면 새 계정의 노트를 받은 뒤 기기의 노트를 비우고 바꾼다. 자세한 내용은 desk의 `개발산출물/결과/AK-6e_계정_바꾸기.md`에 있다.
- **원인:** 처음 명세(F5, §6)가 다른 계정을 거절하기만 했다. 로그아웃해도 연결이 남아 사이트 데이터를 지우기 전에는 계정을 바꿀 수 없었다.
- **T23·T24:** 통과. 단위 시험 367개, E2E 264개. 가짜 인증 서버를 썼다. 실제 프로젝트에서는 웹의 Google 로그인으로 계정 바꾸기를 확인했고, 그 뒤 "먼저 받고 비우기"로 바꾼 코드는 아직 실제 프로젝트에서 보지 않았다.
- **알아 둘 점:** 새 기기에서 처음 로그인하면 빈 `첫 노트`가 한 권 생긴다. 전부터 있던 동작이고 고치지 않았다.
- **미검증:** iPhone 실기기, Android 실행, VoiceOver·TalkBack.

### 2026-12-28 AK-6d 재개와 검증 결과

- desk #54와 auth-kit [#9](https://github.com/choise-hun/auth-kit/pull/9) 머지 확인. desk의 `step/AK-6d`에 main을 병합했다(`e4e83f9`). auth-kit은 main `08c7eb1`에서 `docs/AK-6d-2`를 만들었다.
- 웹과 서버를 빌드하고 `desk-ak6`의 두 컨테이너를 다시 만들었다. 웹 104개와 서버 58개 파일의 SHA-256이 각각 빌드 결과와 일치했다.
- T20에서 서버와 웹의 프로젝트 주소가 일치하고 doloop 공개 설정과 발급자가 다름을 확인했다. desk 공개 JWKS에는 ES256 키가 하나 있다.
- 사용자는 양쪽 브라우저에서 이미 로그아웃했고 실제 로그인 검증을 중단하기로 했다. **WP-9로 이월**한 항목은 이메일 토큰의 발급자·키 ID와 doloop 공개 정보 대조(T20), 다른 기기 로그아웃 후 남은 세션의 실제 갱신(T21), 새 노트를 먼저 받는 최종 빌드의 전환·취소, 가입 메일 복귀·재설정과 앱 실기 확인이다. 로그인 유지와 토큰 갱신을 구분한다. 메일은 조직 팀원 주소만 사용하고 시간당 2통 제한을 지킨다.
- Q6 서버 초기화는 사용자 직전 승인 후 완료했다. 멈춘 `desk-server-1`과 옛 `desk_room-data`만 삭제했다. `desk-ak6_room-data`와 서버 정상 응답을 확인했다. 웹·앱 데이터는 사용자 담당으로 완료 여부를 확인하지 않았다.
- AK-6 전체 리뷰에서 S1·S2는 발견하지 못했다. S3 두 건은 승인 후 Compose 주석과 desk 인수인계의 main 정보를 고쳤다. 임시 사본의 변형 세 건은 모두 시험이 검출했고 원복 후 U-90~97이 통과했다.
- T22 통과. 앱 타입 검사·린트와 시험 367개, 서버 H2 38개, 가짜 인증을 쓴 E2E 264개가 통과했다. 로그인·설정·계정 전환을 네 폭에서 직접 검토했다. iOS·Android 검사용 번들은 생성했고 기기에서 실행하지 않았다.
- desk [PR #55](https://github.com/choise-hun/dontcleanmydesk/pull/55)의 첫 게시 커밋은 `3420039`다. 세부 증거와 기기 초기화 순서는 desk의 `개발산출물/결과/AK-6d_실제_Supabase_확인.md`에 있다. 사용자가 #55를 머지했다(`5c5928a`). CI·리뷰 판정 기록 4줄은 [후속 PR #56](https://github.com/choise-hun/dontcleanmydesk/pull/56)으로 올렸다. AK-2는 시작하지 않았다.

### 2026-12-28 AK-2 완료

- auth-kit [PR #10](https://github.com/choise-hun/auth-kit/pull/10) 머지 후 main 동기화(`7efffa9`), AK-3 V7 통과 기록, drawyourhtml 배포 종료 확인.
- drawyourhtml main `9ff1f0f` 기준 구현 `aac7dcc`, 검증 기록 `fe5561c`. 서버 검증기 사본을 지우고 kit 0.1.0의 parseBearer와 verifyToken을 사용한다. 앱별 설정과 PAT는 유지했다.
- V5 통과. Gradle build 92건 통과, 건너뜀 0. T1~T17은 import 외 변경 없음. 배포 ZIP의 kit 해시 일치. 프런트 빌드와 Node 141건 통과, Playwright는 320건 통과 후 입력 파일 누락 1건을 전체 사본으로 재실행해 통과했다.
- 사용자 승인 후 drawyourhtml [PR #75](https://github.com/choise-hun/drawyourhtml/pull/75) 게시. `fe5561c`의 [CI](https://github.com/choise-hun/drawyourhtml/actions/runs/52244702385) 20개 모두 성공. pr-wait.sh 종료 0, [자동 코드 리뷰](https://github.com/choise-hun/drawyourhtml/pull/75#issuecomment-8142341381) 지적 및 미해결 스레드 없음.
- 사용자 머지 확인 후 main을 `5587871`로 동기화했다. PR 최종 커밋과 파일 내용이 같고 [main CI](https://github.com/choise-hun/drawyourhtml/actions/runs/52247775710) 21개 모두 성공했다.
- 사용자 승인 후 운영 API(07:35:53 UTC)와 초대 메일 워커(07:38:02 UTC)를 순서대로 배포했다. 두 실행 이미지의 태그가 머지 커밋 전체 SHA와 일치하고, 각각의 auth-kit-jvm-0.1.0.jar 해시가 Release SHA256SUMS와 같다. 웹은 기존 `9ff1f0f` 유지. DB·환경변수·Supabase·로그인 저장 키 변경 없음.
- **V7 통과.** API 교체 직후와 메일 워커 배포 후 공개 주소로 두 번 자동 확인했다. 배포 전 /health 200은 판정에서 제외했다.

| 확인 | 두 차례 모두 같은 결과 |
| --- | --- |
| `/health` | 200, status 값 ok |
| `/api/v1/me` | 무토큰, 형식 오류, 임의의 미등록 kid와 가짜 서명을 넣은 JWT 모두 401 UNAUTHORIZED. 응답에 토큰 원문 없음 |
| CORS 허용 출처 | 무토큰 GET 401, OPTIONS 200. 허용 출처 일치, 사전 요청에서 Authorization 허용 |
| CORS 미허용 출처 | GET·OPTIONS 모두 403, 허용 출처 헤더 없음 |

- 각 컨테이너 시작부터 07:38:59 UTC까지 API 약 3분, 워커 약 1분을 관찰했다. API 시작 1회, API·워커 재시작 0회. API 로그의 401 8건과 403 4건은 두 차례 점검 건수와 일치했다. 양쪽 로그에 ERROR·예외가 없었다. 메일 워커는 단일 프로세스 실행을 확인했다.
- **미검증** 실제 사용자의 정상 로그인, 실제 초대 메일 발송, 장기 안정성. 미등록 kid로 거절된 운영 시험은 등록된 키의 서명 검증까지 확인하지 않는다. 해당 위조 서명 시험은 V5의 T4에서 통과했다. AK-7은 시작하지 않았다.

### 2026-12-28 AK-7 명세 작성

- [AK-7_구현명세.md](AK-7_구현명세.md)를 썼다. 시험 프로젝트는 만들지 않았고 기존 Supabase 프로젝트는 목록과 요금제만 조회했다.
- **자리:** 처음 연결한 조직은 doloop과 desk가 무료 자리 2개를 모두 쓴다. drawyourhtml 운영 프로젝트가 있는 다른 무료 조직에 한 자리가 남아 있다. 운영 프로젝트에는 시험 설정을 넣지 않는다.
- **소스 확인:** Auth 서버 `v2.200.0`은 갱신할 때 세션의 앱과 요청한 앱을 대조하고 `client_id`를 유지한다. 실제 프로젝트에서 실행한 결과는 아니다.
- **자동 시험(7b):** `LiveClientIdTest.kt`를 더했다. 설정이 없으면 건너뛰고 기존 시험 20개는 통과한다. 설정이 일부만 있으면 실패하는 것도 확인했다. 실제 프로젝트로는 아직 실행하지 않았다.
- **미실행:** V15 전부.
