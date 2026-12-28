# AK-6 구현명세 — desk를 전용 Supabase와 kit으로 전환

- 작성 2026-12-26. 기준 코드: desk(`choise-hun/dontcleanmydesk`) `main` `0122306`, kit `0.1.0`.
- 상태: **작성 완료, 사용자 확정 대기.** 구현은 시작하지 않았다.
- 상위 문서: [AK_구현명세.md](AK_구현명세.md) §1·§3·§4·§8~§11, [진행_AK.md](진행_AK.md)
- 경로는 desk 저장소 기준이다. 서버 경로의 `v1/`은 `server/src/main/kotlin/desk/room/v1/`이다.

## 1. 목표와 범위

desk 서버가 직접 하던 가입, 비밀번호 저장, 토큰 발급을 desk 전용 Supabase로 넘긴다. 서버는 kit으로 토큰을 검증만 한다.

**성공 기준**

1. 웹과 앱에서 Google 또는 이메일·비밀번호로 로그인하고, 다시 열어도 로그인이 유지된다.
2. 다른 Supabase 프로젝트의 토큰으로 desk API를 부르면 401이다(V14).
3. 로그인하지 않아도 지금처럼 모든 로컬 기능을 쓴다. 이때 Supabase로 나가는 요청은 0건이다.
4. 계정별 데이터 격리와 동기화 규칙(최종 수정 우선, 커서, 첨부)이 그대로다.
5. desk 서버에 비밀번호와 refresh 토큰을 저장하는 코드와 표가 없다.

**하지 않는 것:** desk 운영 배포(desk의 `WP-9`), Apple 로그인, 계정 삭제 화면, 구 `/api/*`와 `accounts`·`tokens`·`docs` 표 정리(`WP-9-1`), 동기화 규칙 변경, Kotlin·Ktor·Expo 버전 올리기.

### 사용자 결정(2026-12-26)

| ID | 항목 | 선택지 | 추천 | 결정 |
| --- | --- | --- | --- | --- |
| Q5 | 로그인 수단 | Google만 / 이메일·비밀번호만 / 둘 다 | Google만 | **둘 다** |
| Q6 | 기존 시험 계정과 데이터 | 서버만 버림 / 서버와 기기 모두 초기화 / 새 계정으로 이전 | 서버만 버림 | **서버와 기기 모두 초기화** |
| Q7 | 전용 Supabase 프로젝트 | 무료로 생성 / 유료 / 배포 때 생성 | 무료로 생성 | **무료로 생성.** 생성 직전에 다시 확인받는다 |

## 2. 확인한 사실

### 현재 코드

시작문의 설명(서버가 가입, HS256 발급, refresh 회전을 직접 함)은 실제 코드와 맞다. 시작문에 없던 것은 아래와 같다.

| ID | 사실 | 근거 | 영향 |
| --- | --- | --- | --- |
| F1 | 동기화 push가 `v1_users` 행을 `FOR UPDATE`로 잠가 같은 계정의 push를 한 줄로 세운다 | `v1/V1SyncStore.kt`의 `lockAccount` | 사용자 표를 그냥 지우면 커서 순서가 깨진다. 잠글 행이 필요하다 |
| F2 | `JWT_SECRET`은 첨부 파일의 서명 주소에도 쓴다. 32바이트 검사는 `JwtCodec` 안에만 있다 | `V1Services.create`, `LocalSignedObjectStorage` | 비밀값은 남기고, 길이 검사를 옮긴다 |
| F3 | 활성 계정 확인은 `v1_users`에 행이 있고 `deleted_at`이 비어 있는지 본다 | `V1AuthService.isActiveUser`(DEF-015) | 새 표에서 같은 확인을 한다 |
| F4 | 링크 미리보기는 로그인이 선택이다. 토큰이 틀리면 비로그인으로 처리한다 | `v1/V1LinkPreview.kt`의 `optionalV1User` | 이 동작을 유지한다 |
| F5 | 로컬 데이터는 `syncUserId` 하나에 묶이고, 다른 계정이 연결하려 하면 거절한다 | `app/src/data/notes.ts`의 `connectSync` | AK-6e에서 바꾼다(§6). 섞지 않는 규칙은 지키고, 확인을 받아 계정을 바꾼다 |
| F6 | 웹은 refresh 토큰을 HttpOnly 쿠키에, 앱은 SecureStore에 둔다 | `V1Auth.kt`, `app/src/platform/authSession.ts` | 둘 다 바뀐다(§5) |
| F7 | 네트워크나 서버 장애로는 로그아웃시키지 않는다 | `syncEngine.ts`의 `authorized` | SDK로 바꿔도 지킨다(A4) |
| F8 | React Native에는 `globalThis.crypto`가 없다 | `app/src/platform/random.ts` | PKCE가 약해진다(A7) |
| F9 | ZIP은 내보내기만 있고 가져오기가 없다 | `app/src/data/exportZip.ts` | 초기화 전에 내보낸 노트를 앱으로 되돌릴 수 없다 |

### kit을 desk에서 읽는지: 통과

desk `0122306`의 `server/`를 임시 사본으로 꺼내 확인했다. desk 저장소는 바꾸지 않았다.

| 확인 | 결과 |
| --- | --- |
| Kotlin 2.4.21, Ktor 3.5.2, JDK 21에서 인증 없이 `0.1.0`을 받아 `build installDist` | 통과. 기존 시험 32개와 확인용 시험 1개 모두 통과 |
| 배포 폴더에 kit jar 포함 | 포함 |
| Ktor 경로에서 실제 검증 | 정상 토큰 200. 토큰 없음, 다른 프로젝트 토큰, 같은 `kid`에 다른 키, 다른 발급자는 모두 401 |
| 해시가 다르면 실패 | 실패함 |

회사 Windows PC의 프록시 뒤에서 GitHub Release를 받는지는 확인하지 않았다.

### 공식 문서(2026-12-26 확인)

| ID | 사실 | 근거 | 영향 |
| --- | --- | --- | --- |
| S1 | 새 프로젝트는 비대칭 키가 기본이고 현재 ES256이다. **Ed25519로 바꾸려는 작업이 열려 있다** | [안내](https://supabase.com/blog/jwt-signing-keys), [supabase#52704](https://github.com/supabase/supabase/pull/52704)(미머지) | kit은 ES256·RS256만 받는다. 프로젝트를 만든 직후 확인한다(§7) |
| S2 | 기본 메일은 조직 팀원 주소로만, 시간당 2통 보낸다 | [SMTP](https://supabase.com/docs/guides/auth/auth-smtp) | 본인만 쓸 때는 충분하다. 공개하려면 SMTP가 필요하다 |
| S3 | 2026-06-03 이후 만든 무료 프로젝트는 기본 메일을 쓰는 동안 메일 문구를 못 바꾼다 | [메일 템플릿](https://supabase.com/docs/guides/auth/auth-email-templates) | 6자리 코드를 메일에 넣을 수 없다. **링크 방식으로 만든다** |
| S4 | 로그아웃의 JavaScript 기본값은 모든 기기다. 로그아웃해도 이미 나간 접근 토큰은 만료까지 유효하다 | [로그아웃](https://supabase.com/docs/guides/auth/signout) | `scope: 'local'`을 반드시 넘긴다 |
| S5 | 접근 토큰은 기본 1시간, refresh 토큰은 1회용이고 10초의 재사용 허용 시간이 있다 | [세션](https://supabase.com/docs/guides/auth/sessions) | 지금(15분)보다 접근 토큰이 길다 |
| S6 | 앱의 Google 로그인은 `signInWithOAuth`(`skipBrowserRedirect`)로 주소를 받아 `openAuthSessionAsync`로 연다 | [Expo 소셜 로그인](https://supabase.com/docs/guides/auth/quickstarts/with-expo-react-native-social-sign-in) | `expo-web-browser`가 새로 필요하다 |
| S7 | 앱 세션은 AsyncStorage에 두거나, AES로 암호화하고 키만 SecureStore에 둔다. SecureStore는 큰 값을 거절할 수 있다(과거 iOS 약 2048바이트) | 위 문서, [SecureStore](https://docs.expo.dev/versions/latest/sdk/securestore/) | 암호화 방식을 쓴다(A6) |
| S8 | 같은 이메일의 로그인 수단은 자동으로 한 계정에 묶인다 | [계정 연결](https://supabase.com/docs/guides/auth/auth-identity-linking) | Google과 이메일로 들어와도 같은 노트를 본다. 이메일 확인을 끄지 않는다 |
| S9 | 무료 활성 프로젝트는 2개까지이고, 7일간 활동이 적으면 멈출 수 있다. 멈춘 뒤 1년 안에 되살릴 수 있다 | [요금](https://supabase.com/docs/guides/platform/billing-on-supabase), [일시정지](https://supabase.com/docs/guides/platform/free-project-pausing) | desk를 만들면 자리가 찬다. AK-7 전에 자리를 정해야 한다 |

## 3. 없앨 것과 남길 것

| 대상 | 처리 | 이유 |
| --- | --- | --- |
| `v1_users` | **없앤다.** 새 표 `v1_accounts`로 대신한다 | 비밀번호와 이메일이 필요 없다. `CREATE TABLE IF NOT EXISTS`로는 기존 표의 열을 바꿀 수 없어 이름을 새로 쓴다 |
| `v1_refresh_tokens` | **없앤다** | Supabase가 관리한다 |
| `/v1/auth/register·login·refresh·logout` | **없앤다.** 부르면 404 `not_found` | 앱이 Supabase를 직접 부른다. 옛 앱을 위한 호환 경로는 두지 않는다(미배포) |
| `JwtCodec`, `PasswordHasher`, `V1AuthService`, 관련 DTO | 없앤다 | kit이 대신한다 |
| `dcmd_refresh` 쿠키, `COOKIE_SECURE`, CORS `allowCredentials` | 없앤다 | 쿠키를 쓰지 않는다 |
| `JWT_SECRET` | **`FILE_SIGNING_SECRET`으로 이름을 바꾼다** | 파일 주소 서명에만 쓴다. 32바이트 이상 검사와, 없으면 개발용 임시 키를 쓰는 동작은 유지한다 |
| 활성 계정 확인 | **남긴다.** `v1_accounts` 기준 | 서버에서 계정을 막는 수단이다 |
| 계정별 격리 | **남긴다.** `user_id` 조건과 `users/{userId}/…` 파일 키 | 값만 Supabase 사용자 ID(UUID)로 바뀐다. 표의 열 길이와 파일 키 형식에 맞는다 |
| 계정 단위 push 잠금 | **남긴다.** 잠글 행만 바꾼다 | F1 |
| 분당 요청 제한, 오류 응답 형식, 404 우선순위 | 남긴다 | 동작을 바꾸지 않는다 |

## 4. 서버 계약

```sql
CREATE TABLE IF NOT EXISTS v1_accounts (
    id VARCHAR(64) PRIMARY KEY,   -- Supabase 사용자 ID
    created_at BIGINT NOT NULL,
    deleted_at BIGINT             -- 값이 있으면 이 계정의 요청은 401
);
```

이메일은 저장하지 않는다. 화면에 보일 이메일은 앱이 자기 세션에서 읽는다.

| ID | 규칙 |
| --- | --- |
| B1 | 토큰은 kit의 `SupabaseJwtVerifier`로만 검증한다. 전용 프로젝트이므로 `allowedClientIds`는 정하지 않는다 |
| B2 | `InvalidTokenException`은 기존 401 `unauthorized` "로그인이 필요해요."로 바꾼다. kit의 문구는 응답에 넣지 않는다. `CancellationException`은 그대로 올린다 |
| B3 | 검증 뒤 `v1_accounts`를 읽는다. 행이 없으면 `ON CONFLICT DO NOTHING`으로 만들고 **다시 읽는다.** `deleted_at`이 있으면 401이다. 요청마다 쓰지 않는다 |
| B4 | 계정을 막을 때는 행을 지우지 않고 `deleted_at`을 채운다. 행을 지우면 남은 토큰이 계정을 다시 만든다 |
| B5 | 키 조회(HTTP)는 DB 연결을 잡기 전에 끝낸다(desk 불변식 1) |
| B6 | `userId`는 검증된 토큰의 `sub`에서만 얻는다. 본문과 쿼리의 값은 읽지 않는다 |
| B7 | `SUPABASE_URL`이 없으면 경고를 남기고 켜진다. 이때 인증이 필요한 경로는 모두 401이고, 비로그인 링크 미리보기는 동작한다 |
| B8 | 로그인이 선택인 경로는 검증에 실패하면 비로그인으로 처리한다(F4) |
| B9 | 토큰, 이메일, 비밀값을 로그에 쓰지 않는다 |

## 5. 웹과 앱의 로그인·세션

### 구조

- SDK는 `@supabase/auth-js`를 버전 고정으로 쓴다. DB·저장소 기능이 필요 없다. 웹 번들로 재면 gzip 약 25KB이고, `supabase-js` 전체는 약 60KB다(2.121.0). 홈의 초기 JS는 gzip 약 372KB이고 한도는 500KB다.
- 웹과 앱이 `AuthPort` 하나를 구현하고, `syncEngine`은 이것만 부른다. `v1Client`에서 인증 함수 4개와 쿠키 처리를 뺀다.

```ts
export type AuthResult = { user: V1User; accessToken: string };
export interface AuthPort {
  signIn(email: string, password: string): Promise<AuthResult>;
  /** 메일 확인이 필요하면 null */
  signUp(email: string, password: string): Promise<AuthResult | null>;
  /** 웹은 페이지가 이동하므로 끝나지 않는다. 앱에서 사용자가 닫으면 null */
  signInWithGoogle(): Promise<AuthResult | null>;
  requestPasswordReset(email: string): Promise<void>;
  updatePassword(password: string): Promise<void>;
  /** 로그인 복귀 주소를 처리한다. 같은 code는 한 번만 교환한다 */
  complete(url: string): Promise<AuthResult & { recovery: boolean }>;
  /** 저장된 세션. 없으면 null. 만료가 가까우면 갱신한다 */
  current(): Promise<AuthResult | null>;
  refresh(): Promise<AuthResult>;
  /** 이 기기만 로그아웃한다 */
  signOut(): Promise<void>;
}
```

### 복귀 경로는 하나로 쓴다

Google 로그인, 가입 확인 메일, 비밀번호 재설정 메일이 모두 `code`를 갖고 돌아온다.

| | 주소 | 받는 방법 |
| --- | --- | --- |
| 웹 | `<웹 주소>/login?code=…` | 로그인 화면이 교환하고 주소창에서 `code`·`error` 값을 바로 지운다 |
| 앱 | `dontcleanmydesk://login?code=…` | Google은 `openAuthSessionAsync`의 결과로, 메일 링크는 딥링크로 받는다. Android는 같은 주소가 두 길로 올 수 있어 `complete`에서 한 번만 처리한다 |

`+native-intent.ts`는 이 주소를 `/login`으로만 보낸다. 공유와 위젯 진입의 처리는 바꾸지 않는다.

메일을 다른 기기에서 열면 교환할 수 없다. 가입 확인은 서버에서 이미 끝났으므로 로그인을 안내하고, 재설정은 요청한 기기에서 열라고 안내한다.

### 규칙

| ID | 규칙 |
| --- | --- |
| A1 | PKCE를 쓰고 `detectSessionInUrl`과 `autoRefreshToken`을 끈다. 갱신은 `syncEngine`이 요청 직전에 `current()`를 불러서 한다. 만료가 가까우면 이 호출이 갱신한다 |
| A2 | SDK는 저장된 세션이 있거나 로그인할 때만 동적으로 읽는다 |
| A3 | 토큰을 받을 때마다 사용자 ID가 현재 세션과 같은지 본다. 다르면 요청을 보내지 않고 이 탭의 세션을 끝낸다. 웹은 탭끼리 저장소를 함께 쓰므로 다른 탭에서 계정이 바뀔 수 있다 |
| A4 | 로그아웃 처리는 Supabase가 세션이 없다고 분명히 답했을 때만 한다. 갱신 요청의 연결 실패, 429, 5xx, JSON이 아닌 응답(멈춘 프로젝트 포함)은 SDK에 넘기는 `fetch`에서 연결 오류로 바꾼다. 그대로 두면 접근 토큰이 만료됐을 때 SDK가 429나 540을 받고 세션을 지운다(`GoTrueClient._callRefreshToken`에서 확인) |
| A5 | desk 서버가 401이면 한 번 갱신하고 다시 보낸다. 그래도 401이면 동기화 오류로 표시하고 로그인은 유지한다. 서버가 키를 못 읽는 장애로 로그아웃되지 않게 하는 의도한 변경이다 |
| A6 | 앱 세션은 `expo-crypto`의 AES-GCM으로 암호화해 `expo-sqlite/kv-store`에 두고, 키는 SecureStore에 `WHEN_UNLOCKED_THIS_DEVICE_ONLY`로 둔다. 세 패키지는 이미 있다. 쓰기는 차례로 한다. 복호화할 수 없으면 로그아웃 상태로 보고 지운다. **읽기 자체가 실패하면 지우지 않고** 다음에 다시 읽는다 |
| A7 | 앱은 SDK를 읽기 전에 `expo-crypto`로 `crypto.getRandomValues`와 SHA-256을 채운다. 없으면 SDK가 PKCE를 `plain`으로 낮춘다 |
| A8 | 로그아웃은 `scope: 'local'`이다. 기기의 세션을 먼저 지우고 서버에 알린다. 서버에 알리지 못하면 기존 안내 문구를 보인다 |
| A9 | 가입, 로그인, 복귀 처리, 로그아웃은 지금의 잠금(웹 `navigator.locks`, 앱 순서 대기)으로 겹치지 않게 한다 |
| A10 | Google의 `provider_token`은 저장하지 않는다 |
| A11 | 토큰, `code`, 비밀번호를 로그와 오류 문구에 넣지 않는다 |
| A12 | 비밀번호는 지금처럼 8자 이상이다. Supabase 설정도 8자로 맞춘다 |

**보안상 달라지는 점:** 웹의 refresh 토큰이 HttpOnly 쿠키에서 `localStorage`로 옮겨 간다. 화면에 악성 스크립트가 들어오면 읽힐 수 있다. 공식 SDK의 기본 방식이고 doloop, drawyourhtml도 같다. 메모의 HTML을 허용하지 않는 기존 규칙(desk 불변식 2)을 지키고, CSP는 `WP-9`에서 검토한다. 쿠키를 유지하려면 desk 서버가 로그인을 중계해야 해서 이번 목표와 맞지 않는다.

### 화면

AK-6b와 AK-6c는 시안을 확정받고 화면을 구현한다. 아래는 시안의 출발점이다.

- **로그인:** `Google로 계속하기` → 이메일·비밀번호 → `로그인`(대표 동작) → `계정 만들기`, `비밀번호 찾기`(글자 버튼). Google 버튼은 AK-6c에서 넣는다.
- **추가되는 상태:** 메일을 보냄, 복귀 처리 중, 새 비밀번호 입력, 메일 링크 만료, 다른 기기에서 연 링크, Google 로그인 취소.
- **오류:** 로그인 실패 문구는 계정이 있는지 알려 주지 않는다. 가입할 때 이미 있는 이메일이면 Supabase가 이를 숨기므로 409 문구 "이미 사용 중인 이메일이에요."는 쓸 수 없다. 메일을 보낸 화면에 "메일이 오지 않으면 이미 가입한 주소일 수 있어요."를 함께 보인다.
- 설정 화면의 배치와 기능은 바꾸지 않는다.

## 6. 로컬 데이터와 기존 계정

처음 로그인하면 기기의 노트 전부가 그 계정으로 올라간다. 로그아웃해도 노트는 기기에 남는다. 한 기기의 노트는 한 계정에만 묶이고, 두 계정의 노트를 섞지 않는다.

**다른 계정으로 로그인하면 묻는다(AK-6e, 2026-12-28 결정).** 처음 명세는 연결을 거절하기만 해서, 로그아웃한 뒤에도 사이트 데이터를 지우기 전에는 다른 계정을 쓸 수 없었다.

- 확인하면 새 계정의 노트를 먼저 모두 받은 뒤, 기기의 노트와 파일을 비우고 새 계정에 연결한다. 비우기와 연결은 한 트랜잭션이다. 받다가 실패하면 기기의 노트는 그대로다. 앞 계정의 서버 노트는 그대로다.
- 올리지 못한 변경이 있으면 개수를 알리고 ZIP 내보내기를 준다. 묻는 동안 개수가 늘면 비우지 않고 다시 묻는다.
- 취소하거나 답하지 않고 떠나면 새 로그인만 끝내고 노트를 그대로 둔다.

**초기화(Q6)**

| 대상 | 방법 | 담당 |
| --- | --- | --- |
| 로컬 서버의 DB와 파일 | desk의 도커 볼륨 `room-data`만 지운다. **내용과 볼륨 이름을 보여 주고 직전에 확인받는다** | 에이전트 |
| 웹 노트 | desk를 쓰던 브라우저에서 그 주소의 사이트 데이터를 지운다 | 사용자 |
| 앱 노트 | 앱을 지우고 다시 설치한다. LiveContainer는 앱의 데이터도 함께 지운다 | 사용자 |

- **남기고 싶은 노트는 먼저 ZIP으로 내보낸다.** 되돌리는 기능이 없어 보관용이다(F9).
- 기기를 자동으로 지우는 코드는 넣지 않는다. 남의 노트까지 지울 위험이 있고, 한 번만 필요한 일이다.
- 초기화하지 않은 기기는 새 계정으로 로그인할 때 "다른 계정으로 바꿀까요?"를 묻는다. 확인하기 전에는 데이터가 섞이거나 사라지지 않는다.

## 7. 외부 설정

생성과 변경은 직전에 확인받는다. 비밀값은 채팅, 파일, 로그에 남기지 않는다.

| 순서 | 할 일 | 담당 |
| --- | --- | --- |
| 1 | desk 전용 Supabase 프로젝트 생성. 서울 리전, 월 0달러인지 다시 확인 | 에이전트(승인 뒤) |
| 2 | **서명 키 확인.** `<프로젝트 주소>/auth/v1/.well-known/jwks.json`의 `alg`가 ES256 또는 RS256인지 본다. EdDSA나 HS256이면 멈추고 ES256 키로 바꿀지, kit에 EdDSA를 더할지 묻는다 | 에이전트 |
| 3 | Data API를 끈다. desk는 이 프로젝트의 DB를 쓰지 않는다 | 사용자(콘솔) |
| 4 | 이메일 확인 켜기, 비밀번호 8자, 익명 로그인 끄기, 복귀 주소 등록(로컬 웹 `/login`, `dontcleanmydesk://login`) | 사용자(콘솔) |
| 5 | desk용 Google Cloud 프로젝트와 웹 OAuth 클라이언트를 새로 만들고 ID와 비밀값을 Supabase에 입력 | 사용자(콘솔) |

| 환경변수 | 위치 | 비밀 |
| --- | --- | --- |
| `SUPABASE_URL` | 서버 | 아니오 |
| `FILE_SIGNING_SECRET` | 서버 | **예** |
| `EXPO_PUBLIC_SUPABASE_URL`, `EXPO_PUBLIC_SUPABASE_PUBLISHABLE_KEY` | 앱 빌드 | 아니오(공개용 키) |

- 앱 빌드에 Supabase 값이 없으면 로컬 기능은 그대로 쓰고, 로그인 화면은 로그인할 수 없다고 알린다.
- 앱 배포 빌드는 `EXPO_PUBLIC_SUPABASE_URL`도 HTTPS인지 검사한다(`api-url-guard.js`).
- secret 키와 `service_role` 키는 desk의 어디에도 쓰지 않는다.

## 8. 단계

PR은 단계마다 하나다. 앞 PR이 머지된 뒤 다음을 시작한다.

| 단계 | 내용 | 통과 조건 |
| --- | --- | --- |
| **AK-6a** | 서버: kit 적용, `v1_accounts`, 옛 인증 제거 | T1~T8 |
| **AK-6b** | 웹·앱 공통: `AuthPort`, 세션 저장, 이메일 로그인·가입·재설정, 복귀 처리. 시작할 때 Supabase 프로젝트를 만들고 서명 키를 확인한다 | T9~T16 |
| **AK-6c** | 웹·앱: Google 로그인 | T17~T19 |
| **AK-6e** | 웹·앱: 다른 계정으로 바꾸기(§6). AK-6d의 로그인 확인에서 드러나 먼저 한다 | T23, T24 |
| **AK-6d** | 실제 프로젝트로 확인, 초기화, 전체 회귀, 문서 | T20~T22 |

- **AK-6a를 머지한 뒤 AK-6b를 머지할 때까지 `main`의 로그인은 동작하지 않는다.** 미배포라 사용자 영향은 없다. 그동안 로컬 도커를 새로 빌드하지 않으면 지금 화면을 계속 쓸 수 있다.
- AK-6a~6c는 가짜 인증 서버로 시험하므로 콘솔 설정을 기다리지 않는다. 콘솔 설정은 AK-6d 전까지 끝낸다.
- desk의 작업 폴더에는 다른 작업의 미커밋 변경이 있다. **별도 폴더에 새로 받아** 작업한다.

### 바꿀 파일

| 단계 | 파일 | 변경 |
| --- | --- | --- |
| 6a | `server/build.gradle.kts`, `server/gradle/verification-metadata.xml`(신규) | kit `0.1.0`과 해시 |
| 6a | `v1/V1Auth.kt` | 옛 인증을 지우고 토큰 검증, 계정 확인, `V1Services`만 남긴다 |
| 6a | `v1/V1SyncStore.kt` | `lockAccount`가 `v1_accounts`를 잠근다 |
| 6a | `v1/V1ObjectStorage.kt`, `v1/V1LinkPreview.kt` | 인증 함수 호출부. 비밀값 길이 검사 |
| 6a | `Application.kt` | `/v1/auth` 경로와 `allowCredentials` 제거 |
| 6a | `V1AuthTest.kt`(다시 작성), `V1SyncTest.kt`, `V1UploadTest.kt`, `V1LinkPreviewTest.kt`, 시험용 토큰 도구(신규) | 가입 대신 시험 키로 서명한 토큰을 쓴다 |
| 6a | `README.md`, `docs/requirements.md` 7장 | 환경변수와 API 표 |
| 6b | `app/src/platform/authPort.ts`, `authPort.web.ts`(신규), `authSession.ts`와 시험 | SDK 연결과 세션 저장 |
| 6b | `app/src/data/v1Client.ts`, `syncEngine.ts`와 시험, `platform/transport.ts` | 인증 함수 제거, `AuthPort` 사용 |
| 6b | `app/src/pwa.ts`, `pwa.web.ts` | 세션 읽기와 잠금 연결 |
| 6b | `app/src/app/login.tsx`, `login.web.tsx`, `features/settings/authMessage.ts` | 가입 확인, 재설정, 오류 문구 |
| 6b | `app/src/app/settings.tsx`, `+native-intent.ts` | 저장된 계정 읽기, 복귀 주소 |
| 6b | `app/scripts/api-url-guard.js`와 시험, `app/package.json`, lock 파일 | HTTPS 검사, SDK 추가 |
| 6b | `app/test/e2e/support/`의 가짜 인증 서버(신규), `sync-settings.spec.js` | 새 로그인 흐름 |
| 6c | `authPort*`, `login*`, `app/package.json`, `app/app.json` | Google 버튼, `expo-web-browser`(Expo 권장판) |
| 6e | `app/src/data/notes.ts`, `syncEngine.ts`와 시험, `login*`, `useLoginFlow.ts`, `authMessage.ts`, `exportFile*`, `settings*`, `sync-settings.spec.js`, 화면 계약 | 계정 바꾸기 |
| 6d | `docker-compose.yml`, desk 문서, `진행_AK.md` | 환경변수 전달과 결과 기록 |

이 표에 없는 파일이 3개를 넘게 필요하면 먼저 알린다.

## 9. 시험

**가짜 인증 서버:** Node로 만든다. 가입, 로그인, 갱신, 재설정, 로그아웃, `authorize`, JWKS를 흉내 내고 ES256으로 서명한다. desk 서버의 `SUPABASE_URL`을 여기로 돌리면 kit의 실제 키 조회까지 거친다. 실제 응답과 다른 점은 AK-6d에서 드러난다.

| ID | 확인 | 방법 |
| --- | --- | --- |
| T1 | **V14:** 다른 프로젝트의 정상 토큰이 `/v1/sync/push`, `/v1/sync/pull`, `/v1/uploads/presign`, `/v1/files/{key}`에서 모두 401. 링크 미리보기에서는 비로그인 한도를 쓴다 | 서버 시험. 발급자만 다름, 키만 다름, 둘 다 다름의 세 경우 |
| T2 | 토큰 없음, 위조 서명, `alg: none`, 만료, 익명, 옛 HS256 토큰이 401이고 응답 모양이 기존과 같다 | 서버 시험 |
| T3 | 첫 요청에서 계정 행이 하나 생긴다. 동시에 여러 요청이 와도 하나이고 모두 성공한다 | 서버 시험. H2와 PostgreSQL |
| T4 | `deleted_at`이 있으면 401이고 행이 되살아나지 않는다 | 서버 시험 |
| T5 | 같은 계정의 동시 push가 순서대로 처리되고 커서를 건너뛰지 않는다 | 기존 `S-14`와 잠금 확인 시험. H2와 PostgreSQL |
| T6 | 두 계정의 노트와 파일이 섞이지 않는다 | 기존 `S-16`, `S-19` |
| T7 | `/v1/auth/*`는 404. `SUPABASE_URL`이 없을 때 B7대로 동작한다. 32바이트보다 짧은 `FILE_SIGNING_SECRET`은 켜지지 않는다 | 서버 시험 |
| T8 | 토큰, 이메일, 비밀값이 응답과 로그에 없다. 서버 전체 시험과 CI 통과 | 서버 시험, CI |
| T9 | 비로그인으로 홈을 쓰면 인증 서버 요청 0건, SDK 파일 요청 0건. 초기 JS 500KB 이하 | E2E |
| T10 | 이메일 로그인, 새로고침 뒤 유지, 두 기기 동기화, 로그아웃 | E2E(`E-54` 개정) |
| T11 | 가입 → 메일 링크 → 로그인됨. 만료된 링크, 다른 브라우저에서 연 링크의 안내. 주소창에 `code`가 남지 않음 | E2E |
| T12 | 비밀번호 재설정과 새 비밀번호로 로그인 | E2E |
| T13 | 갱신 요청의 연결 실패, 429, 500, 540, HTML 응답에서 **세션이 남는다.** 세션 없음 응답에서만 로그아웃된다 | 단위 시험. 만료된 접근 토큰으로 확인 |
| T14 | 다른 탭에서 계정이 바뀌면 옛 탭이 새 계정의 토큰으로 요청하지 않는다. 두 탭 동시 복원과 로그아웃 | 단위 시험, E2E(`E-64` 개정) |
| T15 | 앱 저장소: 2048바이트가 넘는 세션, 키 없음, 깨진 값, 읽기 실패, 느린 앞선 쓰기. 토큰이 평문으로 저장되지 않음 | 단위 시험 |
| T16 | 다른 계정에 묶인 기기는 확인 없이 바꾸지 않고 노트를 유지한다(AK-6e에서 개정). 비로그인 노트는 첫 로그인 때 한 번만 올라간다 | 기존 `U-56`, E2E |
| T17 | 웹 Google: 이동, 복귀, 취소, 오류. 로그인 전에 쓴 노트가 유지된다 | E2E(가짜 `authorize`) |
| T18 | 앱의 로그인 주소에 `code_challenge_method=s256`이 있다. 같은 `code`가 두 번 와도 교환은 한 번이다. 공유와 위젯 진입이 그대로다 | 단위 시험 |
| T19 | iOS와 Android 번들 생성, iOS 시뮬레이터 실행, 가짜 서버로 로그인과 재실행 뒤 유지 | 번들 검사, 시뮬레이터 |
| T20 | **실제 프로젝트:** 이메일 로그인 토큰이 desk에서 200. 이 토큰의 `iss`와 `kid`가 doloop 프로젝트와 다르다 | 로컬 desk 서버. 다른 앱에는 요청하지 않는다 |
| T21 | 로그아웃하면 그 기기의 갱신만 막히고 다른 기기는 유지된다 | 실제 프로젝트 |
| T23 | 계정을 바꾸면 새 계정에 앞 계정의 노트와 파일이 하나도 올라가지 않는다. 돌아오면 앞 계정의 노트를 다시 받는다 | 단위 시험, E2E |
| T24 | 취소, 새로고침, 연결 실패, 로그인 끝남, 못 올린 변경이 늘어남에서 노트가 남는다 | 단위 시험, E2E |
| T22 | desk 전체 회귀: 앱 검사, 서버 시험, E2E 전체, 로그인·설정 화면 4개 폭 | desk의 기본 검증 명령 |

기존 시험 가운데 `S-01`, `S-02`, `S-05`의 비밀번호 부분과 `v1Client`의 refresh 시험은 대상 코드가 없어져 지운다. 나머지는 준비 코드만 바꾸고 기대값은 유지한다. 예외는 A5로 바뀌는 재시도 뒤 401이다.

### 자동으로 못 보는 항목

못 본 것은 미검증으로 적는다.

| 항목 | 확인 방법 |
| --- | --- |
| 실제 Google 로그인(웹, 앱) | 콘솔 설정 뒤 사용자가 한 번 로그인하면 서버 기록으로 확인 |
| 실제 메일의 도착과 링크 | 사용자가 메일을 연다. 시간당 2통이라 반복하지 않는다 |
| iPhone 실기기의 Google 로그인과 메일 링크 복귀 | 서명 없는 IPA를 LiveContainer에서 확인. 컨테이너 안에서는 `dontcleanmydesk://` 복귀가 안 될 수 있다. 그때도 이메일 로그인은 쓸 수 있다 |
| 기기 잠금 중의 SecureStore 읽기, Android 실기기 | 미검증 |
| 무료 프로젝트가 멈췄을 때의 실제 응답 | 가짜 응답으로만 확인(T13) |
| 운영 배포와 V7 | desk의 `WP-9` |

## 10. 되돌리기

- **코드:** 뒤 단계의 PR부터 되돌린다. AK-6b만 되돌리면 앱이 없어진 `/v1/auth`를 부르므로 6a까지 함께 되돌린다.
- **데이터:** 옛 표를 지우는 코드를 넣지 않는다. 볼륨을 지우기 전이면 옛 서버와 옛 계정으로 돌아갈 수 있다. **초기화한 뒤에는 옛 계정과 노트를 복구할 수 없다.** 그래서 초기화는 AK-6d에서 새 로그인이 확인된 뒤에 한다.
- **새 계정으로 연결한 기기:** 옛 서버로 되돌리면 계정 ID가 달라 다시 초기화해야 한다.
- **Supabase:** 프로젝트는 지우지 않고 둔다. 자리가 필요하면 일시정지한다.

## 11. 위험

| 위험 | 대응 |
| --- | --- |
| 새 프로젝트의 기본 서명 키가 kit이 모르는 형식이다(S1) | 만든 직후 확인하고, 맞지 않으면 멈추고 묻는다 |
| 무료 프로젝트가 멈추면 로그인과 동기화가 안 된다 | 노트는 기기에 있어 계속 쓸 수 있고 로그아웃되지 않는다(A4). 콘솔에서 되살린다. 활동을 꾸며 내는 요청은 넣지 않는다 |
| 본인 외의 사람은 확인 메일을 받지 못한다(S2) | 공개 전에 SMTP를 붙인다. `WP-9`의 조건으로 넘긴다 |
| 로그아웃한 접근 토큰이 최대 1시간 유효하다(S4, S5) | 받아들인다. 지금도 최대 15분은 유효하다. 급하면 `deleted_at`으로 막는다 |
| App Store에 낼 때 다른 로그인 수단을 요구받을 수 있다 | 심사 지침을 `WP-9`에서 확인한다. 이번에는 확인하지 않았다 |
| 무료 자리가 차서 AK-7의 시험 프로젝트를 만들 수 없다 | AK-7을 시작할 때 일시정지, 유료 전환 중에서 정한다 |
| desk의 다른 작업과 충돌 | 시작할 때 열린 PR을 확인하고, `login*`, `settings*`, `syncEngine.ts`가 겹치면 먼저 알린다 |
