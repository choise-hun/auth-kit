# AUTH-kit 구현명세 (AK)

- 작성 2026-12-26. 기준 코드: drawyourhtml `main` `9ff1f0f`, doloop `main` `1b60d10`.
- 상태: **명세 확정(사용자, 2026-12-26).** 같은 날 앱별 구조를 §1의 표로 바꿔 다시 확정했다. 진행 상태는 진행 파일에 적는다.
- 진행 순서와 새 세션 시작문: [진행_AK.md](진행_AK.md)

## 1. 목적

여러 앱에 복사돼 있는 Supabase 로그인 코드를 한 곳에서 관리한다. 고칠 때 한 번 고치고, 새 앱은 가져다 쓴다.

**확정한 구조(사용자, 2026-12-26):**

| 앱 | Supabase 프로젝트 | 다른 앱의 토큰을 막는 방법 |
| --- | --- | --- |
| doloop | 전용(지금 그대로) | 발급자(`iss`)와 서명 키가 다르다 |
| desk(dontcleanmydesk) | 전용(새로 만든다) | 발급자와 서명 키가 다르다 |
| drawyourhtml, libproject | 로그인만 하나를 함께 쓴다 | 토큰의 `client_id`를 검사한다. 방법은 [AK-8 명세](AK-8_구현명세.md) §3 가안(직접 로그인은 drawyourhtml만, libproject는 OAuth) |

- desk에 로그인했다고 doloop에 로그인되거나, 한쪽 토큰이 다른 쪽에서 통하면 안 된다.
- DB는 앱마다 따로 둔다. 이 표에 없는 앱은 전용 프로젝트를 기본으로 한다.
- kit은 앱에 넣어 빌드하는 코드다. 따로 띄우는 서버가 아니므로 앱을 어디에 배포하든 같다.
- libproject는 [`choise-hun/libproject`](https://github.com/choise-hun/libproject)를 말한다. 원래의 팀 저장소는 바꾸지 않는다. 옛 배포와 옛 Supabase 프로젝트는 내려도 된다(사용자, 2026-12-28). 실행은 AK-8의 마지막 단계에서 직전에 확인받는다.
- libproject 서버는 Python이라 이 kit을 쓰지 않는다. 자기 검증 코드에 J8과 같은 규칙을 넣는다(AK-8 명세 §4).
- libproject 서버는 로그아웃한 세션을 거르려고 앱 DB에서 Supabase의 `auth.sessions`를 직접 읽는다. DB를 나누면 쓸 수 없으므로 자기 DB의 로그아웃 기록으로 대신한다(AK-8 명세 §5).

**성공 기준**

1. Kotlin 서버(doloop, desk, drawyourhtml)가 같은 토큰 검증 코드를 쓰고, 앱 안의 사본은 없다.
2. 한 앱의 토큰으로 다른 앱의 API를 부르면 401이다.
3. doloop과 drawyourhtml에 kit을 적용할 때 기존 로그인이 유지된다. Supabase 프로젝트를 바꾸는 단계(AK-6, AK-8)는 다시 로그인해야 할 수 있으며, 그 단계의 명세에서 정한다.
4. kit을 적용할 때 doloop과 drawyourhtml의 API 응답(상태 코드, 오류 코드, 문구)이 §4의 의도한 변경 외에는 같다.

## 2. 확인한 현재 상태

### 서버: 거의 같은 파일이 두 벌이다

| 항목 | drawyourhtml | doloop |
| --- | --- | --- |
| 파일 | `backend/.../dyh/auth/SupabaseJwtVerifier.kt` 438줄(doloop `ce8fc6b`에서 복사 후 수정) | `src/.../ulevelp/auth/SupabaseJwtVerifier.kt` 412줄 |
| 키 조회·캐시, JWKS 해석, 서명 검증 | 같음 | 같음 |
| 클레임 형식이 문자열·숫자가 아닐 때 | 401 | AK-3에서 맞춤 |
| 익명 로그인 토큰 | 거절 | AK-3에서 맞춤 |
| `nbf` 형식 오류 | 401 | AK-3에서 맞춤 |
| 만료 시각 반환 | 있음(WebSocket이 사용) | 없음 |
| 추가 사용처 | 초대 메일이 `issuer`를 사용 | `CronOidcVerifier`가 `HttpJwksProvider`를 Google 키 조회에 사용 |
| Kotlin / Ktor | 2.3.21 / 3.6.2, 경고를 오류로 처리 | 2.2.21 / 3.6.2 |

인증 플러그인(`AuthPlugin.kt`)은 서로 다르다. drawyourhtml은 PAT 분기와 사용자 저장을, doloop은 첫 로그인 프로필과 언어 설정을 함께 처리한다.

### 웹: 이름만 같고 구조가 다르다

| 항목 | drawyourhtml `cloud/auth.ts` 234줄 | doloop `lib/auth.ts` 800줄 + `nativeAuth.ts` 254줄 |
| --- | --- | --- |
| 로그인 방법 | Google(코드에는 GitHub도 있음) | Google, 이메일·비밀번호, iOS·Android 앱 |
| Supabase SDK | npm 2.120.0, 필요할 때만 읽음 | CDN 2.118.0, 항상 읽음(CSP와 해시 고정) |
| 저장 키 | `dyh-auth` | `ulp:auth` |
| 사용자 정보 | `/me`를 앱이 넘긴 함수로 조회 | `/me` 조회·수정·캐시·언어까지 모듈 안에서 처리 |
| 계정 전환 방어 | `seq`와 SDK 사용자 ID 비교 | `getSessionGeneration()`을 화면 여러 곳에서 사용 |
| 사용 파일(시험용 대역 제외) | 6개 | 57개 |
| React / TypeScript | 19 / 7.0 | 18 / 5.7 |

**판단:** 서버는 실제 중복이라 바로 묶을 가치가 있다. 웹 모듈은 보류한다(2026-12-26). 웹에서 같은 것은 세션 보관·토큰 꺼내기·계정 전환 방어·로그아웃뿐이다. 나머지까지 억지로 합치면 옵션만 많은 모듈이 된다.

## 3. 범위

| 1차에 포함 | 1차에서 제외 |
| --- | --- |
| Kotlin: JWKS 조회·캐시, 토큰 검증, Bearer 헤더 해석 | 로그인 화면, 문구, 번역 |
| 앱을 구분하는 `client_id` 검사(선택 설정) | `/me` 조회와 프로필, 언어, 캐시, 401 재시도 |
| 시험용 도구: 고정 키 제공자 | PAT, 권한, 사용자 표 저장 |
| | 웹 세션 모듈(§5): 보류. 앱은 Supabase 공식 SDK를 직접 쓴다 |
| | 이메일·비밀번호와 앱(Capacitor) 로그인: 쓰는 앱이 하나뿐이다. **두 번째 앱이 필요로 할 때** 옮긴다 |
| | GitHub 로그인 추가 |
| | desk의 로그인 전환(AK-6)과 drawyourhtml·libproject 묶기(AK-7, AK-8): 시작하기 전에 단계별 명세를 따로 쓴다 |

## 4. 서버 모듈 계약 (`auth-kit-jvm`)

- 패키지 `authkit`. Kotlin 2.2.21, JVM 21로 빌드해 두 앱이 모두 읽게 한다.
- 의존성은 `kotlinx-serialization-json`, `kotlinx-coroutines-core`뿐이다. **Ktor에 의존하지 않는다.** 두 앱은 이미 둘 다 갖고 있다.
- 옮기는 형: `AuthenticatedUser`(만료 시각 포함), `JwkKey`, `JwksProvider`, `HttpJwksProvider`, `StaticJwksProvider`, `JwksParser`, `SupabaseAuthConfig`, `SupabaseJwtVerifier`. 이름과 인자는 그대로 둔다. `SupabaseAuthConfig`에는 끝에 `allowedClientIds: Set<String>? = null`, `directLoginOnly: Boolean = false` 순으로 인자를 더한다.
- 새 형:

```kotlin
/** message에는 토큰이나 클레임 값을 넣지 않는다. */
class InvalidTokenException(message: String) : RuntimeException(message)

/** 헤더 형식만 검사하고 토큰 원문을 돌려준다. PAT 분기가 있는 앱이 쓴다. */
fun parseBearer(authHeader: String?): String
```

**규칙**

| ID | 규칙 |
| --- | --- |
| J1 | 검증 규칙은 drawyourhtml 쪽을 기준으로 한다. 두 앱의 차이는 §2 표의 네 줄이다 |
| J2 | 거절은 모두 `InvalidTokenException`이다. 문구는 현재와 같게 둔다. `CancellationException`은 그대로 올린다 |
| J3 | HTTP 응답은 앱이 만든다. 각 앱의 `AuthPlugin`이 `InvalidTokenException`을 자기 `UnauthorizedException(message)`으로 바꾼다. 검증기나 `parseBearer`를 플러그인 밖에서 직접 부르는 곳도 같은 변환을 거친다 |
| J4 | 허용 알고리즘 ES256·RS256, `iss`는 앱 설정과 완전 일치, `aud`는 `authenticated` |
| J5 | 익명 토큰은 기본으로 거절한다. 허용 옵션은 만들지 않는다 |
| J6 | 키 캐시 10분, 실패 뒤 재조회 간격 10초, 요청 제한 5초를 유지한다. 조회에 실패하면 기존 키를 계속 쓰는 현재 동작도 유지한다. 요청 제한 5초는 응답 본문까지 포함한 조회 전체에 적용한다 |
| J7 | 서명 키, 토큰, 이메일을 로그에 쓰지 않는다 |
| J8 | `allowedClientIds`를 정하면 `client_id`가 목록에 있는 토큰만 받는다. `client_id`가 없는 일반 로그인 토큰도 거절한다. 두 옵션이 기본값이면 검사하지 않는다. 빈 목록이나 빈 값은 설정할 때 `IllegalArgumentException`이다. 환경변수는 만들지 않고 앱이 코드로 넘긴다 |
| J9 | 가진 키로 답할 수 없는 요청은 진행 중인 키 조회가 끝날 때까지 기다린다. 기다린 요청이 조회를 반복하지는 않는다. 첫 조회를 하던 요청이 취소되면 다음 요청이 이어서 조회한다 |
| J10 | `directLoginOnly`가 참이면 `client_id` 클레임이 있는 토큰을 값과 형식에 관계없이 거절한다. `allowedClientIds`와 함께 켜면 설정 시 `IllegalArgumentException`이다. 기본값 false에서는 기존 결과를 유지한다 |

**의도한 동작 변경**

- **doloop:** 형식이 잘못된 클레임과 익명 토큰의 처리를 drawyourhtml과 같게 맞춘다.
- **두 앱 모두(J9):** 서버를 켠 직후 첫 키 조회가 끝나기 전에 들어온 정상 토큰이 401 대신 통과한다. 그 요청은 조회가 끝날 때까지 최대 5초 기다린다.
- 그 밖의 정상 토큰 결과는 바뀌지 않는다.

## 5. 웹 모듈 계약 (`@choise-hun/auth-kit`) — 보류

> **보류(2026-12-26).** 앱마다 웹 구조가 달라 지금은 만들지 않는다. 아래는 다시 시작할 때 쓸 설계다. 그때 §1의 구조에 맞는지 먼저 확인한다.

- ESM JavaScript와 `.d.ts`. **React, Supabase SDK, 환경변수에 의존하지 않는다.** SDK는 앱이 넣어 준다. 그래서 drawyourhtml은 필요할 때 읽고 doloop은 CDN을 그대로 쓴다.

```ts
export type SessionState = {
  status: 'signed-out' | 'loading' | 'signed-in';
  subject: string | null;   // SDK 사용자 ID. 앱 DB의 사용자 ID와 같다고 가정하지 않는다
  generation: number;       // 계정이 바뀌거나 로그아웃하면 증가
};

export type AuthSessionOptions = {
  loadClient: () => Promise<AuthClient>;  // 처음 필요할 때 한 번만 부른다. 실패하면 다음에 다시 부른다
  storageKey: string;                     // 필수. 기본값 없음
  onDropped?: () => void;                 // 로그아웃·계정 전환 때 앱 캐시 정리
};

export interface AuthSession {
  readonly state: SessionState;
  restore(): Promise<void>;
  signInWithOAuth(provider: string, redirectTo: string): Promise<void>;
  signOut(): Promise<void>;
  token(expectedSubject?: string): Promise<string | null>;
  refresh(expectedSubject?: string): Promise<string | null>;
  isCurrent(generation: number): boolean;
  subscribe(fn: (state: SessionState) => void): () => void;
  dispose(): void;
}

export function createAuthSession(options: AuthSessionOptions): AuthSession;
/** PKCE, 세션 저장, 자동 갱신을 켠 공통 SDK 옵션 */
export function clientAuthOptions(storageKey: string): object;
/** 콜백의 code·error 계열 값만 지운다. 다른 쿼리와 해시는 남긴다 */
export function cleanCallbackUrl(): void;
```

`AuthClient`는 kit이 실제로 부르는 SDK 함수만 적은 형이다: `getSession`, `refreshSession`, `signInWithOAuth`, `signOut`, `onAuthStateChange`.

**규칙**

| ID | 규칙 | 지키는 현재 동작 |
| --- | --- | --- |
| W1 | 저장된 세션도 콜백 `code`도 없으면 `restore()`는 `loadClient`를 부르지 않는다 | drawyourhtml 비로그인 외부 요청 0 |
| W2 | `storageKey`는 `dyh-auth`, `ulp:auth`를 그대로 쓴다. 저장 형식을 바꾸지 않는다 | 기존 로그인 유지 |
| W3 | 계정 전환이나 로그아웃 전에 시작한 결과는 버린다. `expectedSubject`가 다르면 토큰을 주지 않는다 | 두 앱 공통 |
| W4 | 같은 사용자의 토큰 갱신은 `generation`을 바꾸지 않는다. 로그아웃 뒤 같은 계정으로 돌아오면 바뀐다 | doloop `auth-races` |
| W5 | 로그아웃은 이 기기만(`scope: 'local'`) 한다. 화면 상태는 즉시 바꾸고 SDK 정리는 그 뒤에 끝낸다 | 두 앱 공통 |
| W6 | SDK 상태 콜백 안에서 SDK를 다시 기다리지 않는다 | drawyourhtml |
| W7 | 다른 탭의 로그인·로그아웃을 반영한다 | drawyourhtml |
| W8 | 구독자 하나의 오류가 다른 구독자를 막지 않는다 | doloop |
| W9 | 토큰을 상태, 로그, 오류 문구에 넣지 않는다 | - |

`expired`, 마지막 로그인 방법, 실패 문구, `/me` 실패 때 세션을 지울지의 판단은 앱에 남긴다.

## 6. 배포 방식

- 새 **공개** 저장소 `choise-hun/auth-kit` 하나에 `jvm/`, `web/`을 두고 버전을 함께 올린다. 두 앱의 Docker 빌드가 인증 없이 받을 수 있어야 하기 때문이다. 코드에 비밀값은 없다.
- GitHub Release에 `auth-kit-jvm-<버전>.jar`와 `SHA256SUMS`를 올린다. 웹 모듈을 만들면 `auth-kit-web-<버전>.tgz`도 올린다.
- 웹: `package.json`에 Release의 `.tgz` 주소를 버전까지 고정한다. 내용은 `package-lock.json`의 `integrity`로 확인한다.
- 서버: Gradle `ivy` 저장소로 Release의 `.jar`를 받는다. 이 저장소에서는 `authkit` 그룹만 찾게 제한하고, 빌드가 SHA-256을 대조하게 한다.
- GitHub Packages는 공개 패키지도 내려받을 때 토큰이 필요해 쓰지 않는다([문서](https://docs.github.com/en/packages/learn-github-packages/introduction-to-github-packages), 2026-12-26 확인). Docker 빌드에 비밀값이 늘어난다.
- GitHub의 변경 불가 릴리스(immutable releases)를 켜서 올린 파일과 태그를 잠근다. 초안에 파일을 모두 붙인 뒤 게시하고, 고치면 새 버전을 낸다. `0.x` 동안에도 호환이 깨지면 가운데 숫자를 올린다.
- **앱은 kit을 자동으로 따라가지 않는다.** 앱마다 PR로 버전을 올린다. 보안 수정이면 두 앱의 PR을 같은 날 연다.

이 방식은 `0.1.0`으로 두 앱의 Dockerfile에서 확인했다(진행 파일 AK-1). 웹의 `.tgz`는 시험용 `v0.0.1-probe`로만 확인했다.

## 7. 앱별 변경

kit을 적용하는 단계(AK-2, AK-3)의 변경이다. 웹 두 줄은 보류한 AK-4·AK-5의 내용이다.

| 앱 | 바뀌는 곳 | 바뀌지 않는 곳 |
| --- | --- | --- |
| drawyourhtml 서버 | `SupabaseJwtVerifier.kt` 삭제, import 교체, `AuthPlugin`의 예외 변환과 `parseBearer` | PAT, `UserService`, 경로, DB |
| doloop 서버 | `SupabaseJwtVerifier.kt` 삭제, import 교체, `AuthPlugin`의 예외 변환, `CronOidcVerifier`의 import | 프로필·언어 처리, cron 검증 규칙, DB |
| drawyourhtml 웹 | `cloud/auth.ts` 내부를 kit 위에 다시 구성, `fakeAuth.ts`는 kit의 시험용 대역 사용 | 내보내는 `Auth` 형과 `createAuth`, `App.tsx`, `api.ts`, `sync.ts` |
| doloop 웹(관문 통과 시) | `lib/auth.ts` 안의 세션 부분만 | `auth`·`useAuth`의 이름과 동작, 57개 사용 파일, `nativeAuth.ts`, CDN과 CSP |

- AK-2와 AK-3에는 새 DB 마이그레이션과 환경변수가 없다. Supabase와 Google 설정도 바꾸지 않는다.
- kit 적용 PR에서 Supabase SDK, Kotlin, React 버전을 함께 올리지 않는다. 원인을 가리기 어려워진다.

## 8. 단계와 통과 조건

| 단계 | 내용 | 통과 조건 |
| --- | --- | --- |
| AK-1 | 저장소, 서버 모듈, `0.1.0` 배포 | V1~V4 |
| AK-3 | doloop 서버 적용 | V6, V7 |
| AK-6 | desk를 전용 Supabase와 kit으로 전환 | [AK-6 명세](AK-6_구현명세.md) §8·§9. V14 포함 |
| AK-2 | drawyourhtml 서버 적용 | V5, V7 |
| AK-7 | **관문:** 프로젝트 하나로 앱별 토큰을 구분할 수 있는지 실제로 시험 | V15 |
| AK-8 | drawyourhtml·libproject 로그인 통합, libproject 개인 서버 배포 | [AK-8 명세](AK-8_구현명세.md) §9·§10. V14를 양쪽 방향으로 확인 |
| AK-4 | 보류: 웹 모듈과 drawyourhtml 웹 적용 | V8~V11 |
| AK-5 | 보류: doloop 웹을 옮길지 결정, 옮기면 적용 | V12 |

표의 순서대로 진행한다. ID는 처음 정한 것을 그대로 쓴다.

**AK-7이 관문인 이유:** Supabase의 OAuth 서버는 베타다([문서](https://supabase.com/docs/guides/auth/oauth-server/getting-started), 2026-12-26 확인). OAuth 클라이언트로 받은 토큰에는 `client_id`가 있고 `aud`는 모두 `authenticated`다([문서](https://supabase.com/docs/guides/auth/oauth-server/oauth-flows)). 그래서 `aud`로는 앱을 구분하지 못한다. V15가 실패하면 drawyourhtml과 libproject도 전용 프로젝트를 쓴다.

AK-5는 AK-4 운영 뒤에 판단한다. doloop `lib/auth.ts`에서 실제로 지울 수 있는 줄 수와 바뀌는 시험을 먼저 세어, 줄어드는 코드가 100줄보다 적거나 `nativeAuth.ts`까지 고쳐야 하면 **옮기지 않는 것**을 추천한다.

## 9. 검증표

자동 시험으로 확인한다. 사용자 실기는 요구하지 않고, 자동으로 못 본 것은 미검증으로 적는다.

| ID | 검증 | 방법 |
| --- | --- | --- |
| V1 | 정상 ES256·RS256 토큰 통과 | 시험 키로 서명 |
| V2 | 위조 서명, 알고리즘 바꿔치기, 모르는 `kid`, 잘못된 `iss`·`aud`, 만료, 이른 `nbf`, UUID 아닌 `sub`, 익명, 배열·객체 클레임이 모두 `InvalidTokenException` | drawyourhtml T4·T4b·T5와 doloop 위조 시험의 사례를 합쳐 옮김 |
| V3 | 키 캐시 10분, 실패 뒤 10초 억제, 불량 키 하나의 격리, 동시 요청 때 조회 1회, 첫 조회 중에 들어온 요청의 대기, 멈춘 응답의 5초 제한(J9) | 가짜 시계와 로컬 HTTP 서버 |
| V4 | 두 앱의 Dockerfile 빌드가 인증 없이 `0.1.0`을 받고, 파일 해시가 다르면 실패 | 임시 브랜치에서 빌드. 앱에는 머지하지 않음 |
| V5 | drawyourhtml 백엔드 전체 시험 통과. T1~T17은 import 외에 고치지 않음 | Gradle |
| V6 | doloop 백엔드 전체 시험 통과, 잘못된 클레임이 401인 시험 추가, cron 검증 정상 | Gradle |
| V7 | 배포 뒤 `/health`, 무토큰 401, 위조 토큰 401, CORS, 재시작·인증 오류 로그 | 공개 주소 점검과 로그. `/health`만으로 완료 처리하지 않음 |
| V8 | W1~W9 각각의 단위 시험. 늦은 응답은 응답 순서를 뒤집어 확인 | Node 시험 |
| V9 | drawyourhtml 전체 E2E 통과. 특히 C1(비로그인 요청 0), C8, C10, D2, PR23 계정 교체 | Playwright 공식 이미지 |
| V10 | **적용 전 빌드가 저장한 `dyh-auth`로 새 빌드를 열어 로그인 유지, 다시 옛 빌드로 열어도 유지** | 같은 브라우저 저장소로 두 빌드를 번갈아 실행 |
| V11 | 운영 번들에 시험용 대역이 없고 비로그인 첫 화면에 SDK가 섞이지 않음 | 빌드 결과 검사 |
| V12 | doloop `auth-races`, `auth_email`, `native_auth` 시험과 전체 E2E 통과, V10과 같은 시험을 `ulp:auth`로 통과 | Node, Playwright |
| V13 | `allowedClientIds`를 정하면 다른 앱, `client_id` 없음, 문자열이 아닌 값이 모두 거절된다. 정하지 않으면 결과가 바뀌지 않는다 | 시험 키로 서명 |
| V14 | 한 앱의 정상 토큰으로 다른 앱의 API를 부르면 401 | 적용하는 앱의 서버 시험 |
| V15 | 실제 프로젝트에서 앱 두 개를 등록해 받은 토큰의 `client_id`가 서로 다르다. 갱신한 토큰에도 `client_id`가 남는다 | 시험용 Supabase 프로젝트 |

실제 Google 로그인은 자동으로 확인할 수 없다. 배포 뒤 실제 사용자의 정상 요청이 로그에 있으면 그것으로 대신하고, 없으면 미검증으로 적는다.

## 10. 되돌리기

- 앱의 적용 PR을 되돌리고 이전 커밋을 다시 배포한다. DB와 저장된 세션 형식이 그대로라 데이터 복구는 필요 없다.
- 서버와 웹은 다른 PR로 나누고, 한 번에 앱 하나만 배포한다.
- kit의 Release와 태그는 지우지 않는다. 옛 앱 버전을 다시 빌드할 때 필요하다.

## 11. 위험

| 위험 | 대응 |
| --- | --- |
| 프로젝트를 함께 쓰는 앱이 `allowedClientIds`를 빠뜨리면 다른 앱의 토큰이 통한다 | 출시 앱은 전용 프로젝트를 쓴다. 함께 쓰는 앱은 V14 없이 배포하지 않는다. 한 프로젝트에서 직접 로그인을 쓰는 앱은 하나만 둔다(AK-8 명세 §3) |
| kit 결함이 두 앱에 함께 퍼짐 | 자동 갱신 없음, 앱을 하나씩 적용 |
| 배포할 때 GitHub Release에 접근하지 못하면 빌드 실패 | 이미 실행 중인 앱에는 영향 없음. 소스 저장소도 같은 GitHub이라 새로운 종류의 의존은 아니다 |
| doloop에서 다른 작업(DCR)이 진행 중이라 충돌 | AK-3은 `auth/`와 import만 바꾼다. 시작할 때 열린 PR을 먼저 확인 |
| 저장소가 공개라 약점이 드러남 | 앱 코드도 이미 공개다. 운영 주소, 내부 구성, 고치지 않은 약점은 kit 저장소에 적지 않는다 |
| Supabase가 새 프로젝트의 기본 서명 키를 Ed25519로 바꾸려 한다([supabase#52704](https://github.com/supabase/supabase/pull/52704), 2026-12-26 현재 미머지). kit은 ES256·RS256만 받아 정상 토큰도 401이 된다 | 프로젝트를 만들거나 키를 교체할 때 JWKS의 `alg`를 먼저 확인한다. 맞지 않으면 ES256 키를 쓰거나 kit에 EdDSA를 더한다 |
