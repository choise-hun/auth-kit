# AK-7 구현명세 — 앱별 토큰 구분 실제 시험

- 작성 2026-12-28. 상태: **완료. V15 통과(2026-12-28).** 결과는 진행 파일의 AK-7 기록에 있다.
- 상위 문서: [AK_구현명세.md](AK_구현명세.md) §8·§9(V15), 진행: [진행_AK.md](진행_AK.md)

## 1. 목적

Supabase 프로젝트 하나에 앱 두 개(A, B)를 등록하고, 토큰의 `client_id`로 두 앱을 구분할 수 있는지 실제로 확인한다. 결과로 drawyourhtml과 libproject가 프로젝트를 함께 쓸지(AK-8) 정한다.

**하지 않는 것:** drawyourhtml·libproject 코드 변경, 동의 화면 제작, kit 새 버전 배포, 기존 Supabase 프로젝트와 DB의 설정 변경, AK-8.

## 2. 시험 프로젝트를 만들 자리와 비용

2026-12-28에 확인했다. 무료 요금제는 소유자나 관리자 한 명당 활성 프로젝트 2개까지이고, 일시 정지한 프로젝트는 세지 않는다([문서](https://supabase.com/docs/guides/platform/billing-on-supabase)). 연결된 계정의 조직은 무료 요금제이고 doloop과 desk가 두 자리를 모두 쓴다. OAuth 서버는 베타이며 모든 요금제에서 추가 요금이 없다([문서](https://supabase.com/docs/guides/auth/oauth-server/getting-started)).

| 안 | 비용 | 기존 프로젝트 영향 | 판단 |
| --- | --- | --- | --- |
| **가. drawyourhtml 운영 프로젝트가 있는 계정의 빈자리** | 0달러 | 없음 | **추천.** 같은 날 연결을 추가해 확인했다. 무료 조직에 활성 프로젝트가 운영용 하나뿐이라 한 자리가 남는다. **운영 프로젝트는 시험에 쓰지 않고 새로 만든다** |
| 나. desk를 잠시 정지하고 그 자리를 쓴다 | 0달러 | 시험하는 동안 desk의 로그인과 동기화가 멈춘다. 1년 안에 되살릴 수 있다([문서](https://supabase.com/docs/guides/platform/free-project-pausing)) | 가가 안 될 때. 정지와 복구를 각각 승인받는다 |
| 다. 연결된 조직을 Pro로 올린다 | 프로젝트 3개면 월 약 45달러([문서](https://supabase.com/docs/guides/platform/billing-faq)) | 요금제가 조직 전체에 적용된다 | 시험 한 번에는 과하다 |
| 라. 로컬 Supabase만 쓴다 | 0달러 | 없음 | V15를 대신하지 못한다. 실제 프로젝트가 조건이다 |

doloop 프로젝트는 운영 중이므로 정지 대상에서 뺀다.

## 3. 확인한 전제

공식 문서와 Auth 서버 소스 [`v2.200.0`](https://github.com/supabase/auth/tree/v2.200.0)을 읽은 결과다. **실제로 실행해 본 것은 아니다.** 운영 서버의 버전이 다를 수 있어 시험할 때 `/auth/v1/health`의 버전을 기록한다.

| ID | 전제 | 근거 |
| --- | --- | --- |
| P1 | `client_id`는 OAuth 서버로 받은 토큰에만 있다. 앱이 `supabase-js`로 바로 로그인하면 없다 | [OAuth 흐름](https://supabase.com/docs/guides/auth/oauth-server/oauth-flows) |
| P2 | 갱신할 때 세션에 저장된 앱과 요청한 앱이 다르면 `invalid_client`이고, 같으면 그 값을 새 토큰에 넣는다 | `internal/tokens/service.go` |
| P3 | OAuth 앱의 토큰으로는 다른 앱의 승인 요청을 조회하거나 승인할 수 없다 | `internal/api/api.go`, `auth.go` |
| P4 | 공개 클라이언트는 비밀값 없이 PKCE와 `client_id`로 토큰을 받는다 | OAuth 흐름 문서 |
| P5 | kit은 ES256·RS256만 받는다 | AK 명세 J4 |

P1 때문에 V15가 통과해도 두 앱의 로그인은 지금의 직접 로그인에서 OAuth 흐름으로 바뀌어야 하고, 로그인·동의 화면을 둘 곳도 필요하다. 이 비용은 AK-8 명세에서 전용 프로젝트 안과 비교한다.

## 4. 단계

| 단계 | 할 일 | 담당 | 끝나는 조건 |
| --- | --- | --- | --- |
| 7a | 이 명세 확정과 §2의 자리 결정 | 사용자 | 안 하나를 고른다 |
| 7b | 자동 시험 작성 | AI | 설정이 없으면 건너뛰고 기존 시험 20개가 통과한다 |
| 7c | **직전 승인 뒤** 시험 프로젝트 `authkit-ak7` 생성(서울) | AI(연결이 없으면 사용자) | 비용을 다시 확인한다. JWKS의 `alg`가 ES256 또는 RS256이다. 아니면 멈추고 묻는다 |
| 7d | §5의 콘솔 설정과 로컬 설정 파일 | 사용자 | 설정 이름이 모두 있다 |
| 7e | 시험 실행과 판정 | AI | §6의 결과를 모두 기록한다 |
| 7f | 기록, PR. 시험 프로젝트 삭제는 직전에 승인받는다. 나안이면 desk를 되살려 확인한다 | AI | 진행 파일 갱신 |

## 5. 콘솔 설정과 비밀값

시험 프로젝트에만 설정한다.

| 곳 | 값 |
| --- | --- |
| Authentication > URL Configuration | Site URL `http://localhost:8787` |
| Authentication > OAuth Server | 켜기. Authorization Path `/oauth/consent`. 동적 클라이언트 등록은 끄기 |
| Authentication > OAuth Apps | **Public** 클라이언트 두 개. `ak7-app-a`는 `http://localhost:8787/a/callback`, `ak7-app-b`는 `http://localhost:8787/b/callback` |
| Authentication > Users | 시험 사용자 한 명을 자동 확인 상태로 추가. 비밀번호는 이 시험에만 쓴다 |

`localhost:8787`에 서버를 띄우지는 않는다. 시험은 이동 주소의 값만 읽는다.

- 저장소 루트의 `.env.ak7`에 사용자가 직접 넣는다. `.gitignore`의 `.env*`가 막는다. 이름은 `AK7_SUPABASE_URL`, `AK7_PUBLISHABLE_KEY`, `AK7_CLIENT_A`, `AK7_CLIENT_B`, `AK7_EMAIL`, `AK7_PASSWORD`다.
- secret 키, `service_role` 키, DB 비밀번호는 쓰지 않는다. 공개 클라이언트라 client secret도 없다.
- 토큰, 이메일, 프로젝트 주소, `client_id` 원문은 로그, 시험 실패 문구, 문서에 남기지 않는다. 결과는 같음·다름과 상태 코드로만 적는다.

## 6. 자동 시험

`jvm/src/test/kotlin/authkit/LiveClientIdTest.kt` 하나를 더한다. JDK의 HTTP 클라이언트로 로그인, 승인, 코드 교환, 갱신을 차례로 부른다. 새 의존성은 없다. `AK7_*` 이름 여섯 개가 하나도 없으면 건너뛰고(CI), 일부만 있으면 실패한다. 배포 jar에는 들어가지 않는다.

| ID | 확인 | 통과 조건 |
| --- | --- | --- |
| L1 | 최초 발급 | A와 B 토큰의 `client_id`가 각각 등록한 값과 같고 서로 다르다. `iss`, `aud`, `sub`는 같다 |
| L2 | 갱신 두 번 | A와 B 모두 새 토큰을 받고 `client_id`가 최초 값과 같다. 두 번째는 첫 갱신에서 받은 refresh 토큰을 쓴다 |
| L3 | kit 판정 | 실제 JWKS와 `allowedClientIds = {A}`로 A의 최초·갱신 토큰은 통과, B의 토큰과 직접 로그인 토큰은 거절. B 기준으로도 같다 |
| L4 | refresh 토큰 바꿔 쓰기 | A의 refresh 토큰을 B의 `client_id`로, 또는 일반 갱신 주소로 보내면 거절된다. B의 `client_id`를 가진 토큰이 나오지 않는다 |
| L5 | 다른 앱 승인 | A의 access 토큰으로 B의 승인 요청을 조회하거나 승인하면 거절된다 |

L3의 거절은 같은 토큰이 `allowedClientIds` 없이는 통과하는 것까지 확인해, 다른 이유로 거절된 경우와 구분한다.

`.env.ak7`을 환경변수로 읽은 뒤 `jvm/`에서 `./gradlew test --tests '*LiveClientIdTest*' --rerun`으로 실행한다. 실행은 두 번 한다. 두 번째에는 이미 동의한 상태라 승인 요청을 조회할 때 이동 주소가 바로 온다. 두 경로를 모두 처리한다.

## 7. 판정

| 결과 | 결정 |
| --- | --- |
| L1~L5 통과 | V15 통과. AK-8에서 공유와 전용의 비용을 비교해 명세를 쓴다 |
| L1 또는 L2 실패 | **V15 실패.** drawyourhtml과 libproject도 전용 프로젝트를 쓴다 |
| L1·L2 통과, L3 실패 | kit 결함인지 먼저 가른다. kit을 고치면 새 버전이 필요하므로 멈추고 묻는다 |
| L4 또는 L5 실패 | V15의 문구는 충족하지만 앱 사이의 경계가 뚫린다. 공유를 추천하지 않는다 |
| 설정 오류, 네트워크, 호출 제한 | 판정하지 않는다. 원인을 고치고 다시 실행한다 |

실패하면 단계, 상태 코드, 오류 코드, 서버 버전을 적는다. 토큰 훅으로 `client_id`를 직접 넣는 우회는 하지 않는다.

**전용 프로젝트 대안:** 발급자와 서명 키가 달라 `client_id` 없이도 구분되고, 로그인 방식을 바꾸지 않아도 된다. 대신 무료 자리가 하나 더 필요하고 앱마다 Google 설정을 관리하며 사용자 계정이 나뉜다. libproject용 자리는 AK-8에서 정한다.

## 8. 되돌리기와 남는 위험

- 시험 프로젝트를 지우면 끝난다. 앱과 운영 데이터에는 영향이 없다.
- OAuth 서버가 베타라 통과한 뒤에도 동작이 바뀔 수 있다. 공유하기로 하면 배포 전에 같은 시험을 다시 실행한다.
- 이 시험은 비밀번호 로그인으로 한다. Google 로그인 뒤의 승인, 장기간 갱신, 동시 갱신, 실제 앱의 로그인 화면은 미검증으로 남는다.
