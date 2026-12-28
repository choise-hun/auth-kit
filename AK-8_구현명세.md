# AK-8 구현명세 — drawyourhtml·libproject 로그인 통합

- 작성 2026-12-28. 기준 코드: drawyourhtml `main` `5587871`, libproject(`choise-hun/libproject`) `main` `2182dfb`, kit `0.1.0`.
- 상태: **사용자 확정(2026-12-28), Q12 가안.** 구현은 시작하지 않았다.
- 상위 문서: [AK_구현명세.md](AK_구현명세.md) §1·§4·§8·§9·§11, [AK-7_구현명세.md](AK-7_구현명세.md) §3, [진행_AK.md](진행_AK.md)

## 1. 목표와 범위

libproject가 drawyourhtml의 Supabase 프로젝트로 로그인한다. 계정은 하나지만 한 앱의 토큰은 다른 앱에서 통하지 않는다. libproject의 DB와 사진은 개인 서버에 두고, 지금 연결된 옛 배포에서 떼어낸다.

**성공 기준**

1. 같은 Google 계정으로 두 앱에 로그인하면 사용자 ID가 같다.
2. 한 앱의 토큰으로 다른 앱의 API를 부르면 401이다(V14). 양쪽 방향을 모두 확인한다.
3. drawyourhtml 사용자는 다시 로그인하지 않는다.
4. libproject에서 로그아웃한 세션의 토큰은 libproject API에서 401이다.
5. 개인 서버의 libproject에서 로그인, 글쓰기, 사진 올리기가 되고, 다시 배포해도 데이터가 남는다.
6. libproject의 코드, 설정, 배포 스크립트가 옛 Supabase와 옛 Cloud Run을 가리키지 않는다.

**하지 않는 것:** 옛 서비스의 사용자와 데이터 이전, 팀 저장소 변경, Apple 로그인, drawyourhtml의 로그인 방식 변경과 개인 서버 이전(F7), 앱 이름과 번들 ID 변경, 스토어 출시.

### 사용자 결정

| ID | 항목 | 추천 | 결정 |
| --- | --- | --- | --- |
| Q9 | 통합 범위 | 처음에는 전용 프로젝트, 통합한다면 로그인·DB·사진 모두 | **로그인만 통합(2026-12-28).** DB는 앱마다 따로 둔다 |
| Q10 | libproject 진행 범위 | 로컬 확인까지 | **개인 서버 배포까지(2026-12-28)** |
| Q11 | libproject의 옛 DB와 Cloud Run | - | **내려도 된다(2026-12-28).** 실행은 8g에서 직전에 확인받는다 |
| Q12 | 토큰을 나누는 방법(§3) | 가. libproject만 OAuth로 바꾼다 | **가안 확정(2026-12-28)** |

## 2. 확인한 사실

Auth 서버의 동작은 소스 [`v2.200.0`](https://github.com/supabase/auth/tree/v2.200.0)에서 읽었다. AK-7에서 실제 프로젝트가 쓴 버전과 같다. "실측"이라고 적은 것만 실제로 실행한 결과다.

| ID | 사실 | 근거 | 영향 |
| --- | --- | --- | --- |
| F1 | 직접 로그인한 토큰에는 `client_id`가 없고 OAuth로 받은 토큰에는 있다. 갱신해도 유지된다 | AK-7 L1~L3 실측 | `client_id`가 있는지로 두 앱을 나눌 수 있다 |
| F2 | OAuth 토큰으로는 다른 앱의 승인 요청을 처리할 수 없다 | AK-7 L5 실측 | libproject 토큰으로 권한을 넓히지 못한다 |
| F3 | **OAuth 토큰은 `/logout`에서 거절된다** | `internal/api/api.go`, `auth.go` | libproject는 Supabase 세션을 스스로 끝낼 수 없다. 로그아웃 기록을 직접 둔다(§5) |
| F4 | `GET /user`가 OAuth 토큰을 받는 것은 임시이며 막을 예정이라고 소스에 적혀 있다 | `internal/api/api.go` 주석 | 세션 확인에 쓰지 않는다 |
| F5 | 복귀 주소로 `localone://auth-callback` 같은 앱 주소를 등록할 수 있다. `http`는 `localhost`만 된다 | `oauthserver/service.go` | 앱은 지금 주소를 그대로 쓴다. 웹은 HTTPS가 필요하다 |
| F6 | 로그인·동의 화면은 프로젝트의 Site URL 아래에 하나만 둔다. 승인 요청은 기본 10분 뒤 만료된다 | [시작 문서](https://supabase.com/docs/guides/auth/oauth-server/getting-started), `conf/configuration.go` | drawyourhtml 웹에 화면을 둔다 |
| F7 | 이미 동의한 앱이면 승인 요청을 조회하는 순간 바로 승인된다 | `oauthserver/authorize.go` | 조회하기 전에 계정을 보여 준다(§6) |
| F8 | SDK의 자동 갱신은 일반 갱신 주소를 쓴다. OAuth 세션에는 400 `invalid_client`다 | auth-js 2.120.0, AK-7 L4 실측 | libproject 앱은 `supabase-js`로 세션을 관리할 수 없다 |
| F9 | OAuth 서버는 베타이고 추가 요금이 없다 | 시작 문서(2026-12-28 확인) | 배포 전에 AK-7 시험을 다시 실행한다 |
| F10 | drawyourhtml의 표는 데이터 API의 `authenticated` 역할에 권한이 없고 Storage 버킷도 없다 | 운영 집계 조회(2026-12-28) | libproject 토큰으로 Supabase를 직접 불러도 앱 데이터는 나오지 않는다 |
| F11 | libproject 서버는 `auth.sessions`를 앱 DB에서 읽고, 운영에서는 끌 수 없다 | `server/app/auth.py`, `settings.py` | DB를 나누면 쓸 수 없다. 대체한다 |
| F12 | libproject 사진은 Supabase Storage에 `service_role` 키로 저장한다 | `server/app/services/post_storage.py` | 서버 디스크 저장으로 바꾼다. 이 키를 없앤다 |
| F13 | **libproject의 `mobile/.env.production`과 `scripts/deploy-web.sh`는 옛 배포를 가리킨다.** 스크립트를 실행하면 옛 웹과 옛 API 설정이 바뀐다 | 두 파일 | 8d의 첫 커밋에서 끊는다. 그 전에는 실행하지 않는다 |
| F14 | 배포 스크립트가 쓰는 `mobile/deploy-web/`이 저장소에 없다 | `git ls-files` | 웹 이미지를 새로 만든다 |

## 3. 토큰을 나누는 방법(Q12)

| | 가. libproject만 OAuth (확정) | 나. 두 앱 모두 OAuth |
| --- | --- | --- |
| drawyourhtml 서버 | `client_id`가 있는 토큰을 거절 | 자기 `client_id`만 허용(J8) |
| drawyourhtml 로그인 | 그대로 | 세션 관리를 새로 만들고 사용자가 다시 로그인 |
| libproject 서버 | 자기 `client_id`만 허용 | 같음 |
| kit | `0.2.0` 필요. 직접 로그인만 받는 옵션 추가 | `0.1.0` 그대로 |
| 앱을 더 묶을 때 | 새 앱도 OAuth로 들어온다. drawyourhtml은 바꾸지 않는다 | 새 앱의 `client_id`만 등록 |

가안은 양방향으로 막으면서 운영 중인 로그인을 건드리지 않는다. 약점은 drawyourhtml이 이 프로젝트의 유일한 직접 로그인 앱이어야 한다는 것이다. 다른 앱이 직접 로그인을 쓰면 그 토큰은 drawyourhtml에서 통한다. 이 조건을 상위 명세 §11에 적는다.

## 4. 서버 토큰 계약

**kit `0.2.0`**

`SupabaseAuthConfig`의 마지막 인자로 `directLoginOnly: Boolean = false`를 더한다.

| ID | 규칙 |
| --- | --- |
| J10 | `directLoginOnly`가 참이면 `client_id` 클레임이 있는 토큰을 값과 형식에 관계없이 거절한다. `allowedClientIds`와 함께 정하면 `IllegalArgumentException`이다. 기본값에서는 결과가 바뀌지 않는다 |

**drawyourhtml:** `Application.module`이 검증기를 만드는 한 곳에서 `copy(directLoginOnly = true)`를 넘긴다. REST, 협업, MCP 경로가 모두 이 검증기를 쓴다(`Main.kt`). PAT는 바뀌지 않는다.

**libproject**

| ID | 규칙 |
| --- | --- |
| L1 | `client_id`가 문자열이고 `SUPABASE_CLIENT_ID`와 같아야 한다. 없거나 다르면 401 `AUTH_INVALID` |
| L2 | 익명 토큰(`is_anonymous`가 참)을 거절한다 |
| L3 | `session_id`가 UUID가 아니면 거절한다 |
| L4 | `SUPABASE_URL`이 있는데 `SUPABASE_CLIENT_ID`가 비어 있으면 환경에 관계없이 서버가 시작하지 않는다 |
| L5 | 발급자, 서명, `aud`, `role`, 만료 검사와 오류 응답 모양은 그대로 둔다 |

## 5. 로그아웃한 세션 확인

`auth.sessions` 조회를 libproject DB의 로그아웃 기록으로 바꾼다.

```sql
CREATE TABLE revoked_sessions (
    session_id uuid PRIMARY KEY,
    user_id uuid NOT NULL,
    revoked_at timestamptz NOT NULL DEFAULT now()
);
```

| ID | 규칙 |
| --- | --- |
| R1 | `POST /api/v1/auth/logout`은 검증한 토큰의 `session_id`를 기록하고 204를 준다. 여러 번 불러도 204다 |
| R2 | `get_current_user`와 `POST /api/v1/auth/session`은 기록에 있는 세션을 401 `AUTH_INVALID`로 거절한다. 지금은 뒤 경로에 이 확인이 없다 |
| R3 | `session_id`는 갱신해도 그대로이므로, 갱신한 새 토큰도 거절된다 |
| R4 | 행을 자동으로 지우지 않는다. 지우면 남은 refresh 토큰이 다시 통할 수 있다 |
| R5 | `AUTH_SESSION_CHECK`와 `session_is_alive`를 없앤다. 확인은 모든 환경에서 켜진다 |

**달라지는 점:** Supabase 쪽에서 세션이나 계정을 막으면 libproject는 접근 토큰이 만료될 때(기본 1시간)까지 모른다. 급하면 `users.status`로 막는다. 매 요청마다 Supabase에 묻는 방법은 F4와 속도 때문에 쓰지 않는다.

## 6. drawyourhtml의 로그인·동의 화면

- 주소는 `/oauth/consent?authorization_id=…`다. 편집기를 켜지 않는 별도 화면으로 만든다.
- 이 화면은 기존 `dyh-auth` 세션을 쓴다. 다른 주소에서는 이 코드를 읽지 않는다.

| ID | 규칙 |
| --- | --- |
| C1 | 로그인하지 않았으면 Google 로그인으로 보내고 같은 화면으로 돌아온다. `authorization_id`는 `sessionStorage`에 두고 끝나면 지운다 |
| C2 | 로그인했으면 **승인 요청을 조회하기 전에** 현재 계정과 `계속하기`, `다른 계정 사용`을 보여 준다. 이미 동의한 사용자도 같다(F7) |
| C3 | `계속하기`를 누르면 조회한다. 처음이면 앱 이름, 전달되는 정보, `허용`, `취소`를 보여 준다. 이미 동의했으면 바로 돌아간다 |
| C4 | 이동하기 전에 돌아갈 주소가 허용 목록(libproject 웹의 콜백, `localone://auth-callback`)에 있는지 본다. 없으면 이동하지 않는다 |
| C5 | 만료, 잘못된 요청, 연결 실패를 구분해 안내한다. 만료면 libproject에서 다시 시작하라고 알린다 |
| C6 | `authorization_id`, 토큰, `code`를 로그와 오류 문구에 넣지 않는다 |

`다른 계정 사용`은 이 브라우저의 drawyourhtml도 로그아웃시킨다. 누르기 전에 알린다. 배치와 문구는 8c에서 시안을 확정받고 구현한다.

## 7. libproject의 로그인과 세션

`mobile/src/auth/supabase.ts`를 자체 OAuth 세션 모듈로 바꾼다. 화면이 쓰는 `useAuth()`의 모양은 바꾸지 않는다. `supabase-js`는 의존성에서 뺀다.

| ID | 규칙 |
| --- | --- |
| S1 | 공개 클라이언트와 PKCE `S256`을 쓴다. 난수와 해시는 이미 있는 `expo-crypto`로 만든다. client secret은 없다 |
| S2 | 요청마다 새 `state`를 만들고 돌아온 값과 대조한다. 다르면 코드를 교환하지 않는다. 같은 `code`는 한 번만 교환한다 |
| S3 | 웹 콜백은 `<웹 주소>/login`, 앱 콜백은 `localone://auth-callback`이다. 웹은 처리한 뒤 주소창에서 `code`, `state`, 오류 값을 지운다 |
| S4 | 교환과 갱신은 모두 `/auth/v1/oauth/token`으로 보낸다. 만료 60초 전부터 요청 직전에 갱신한다 |
| S5 | 동시에 갱신하지 않는다. 앱은 진행 중인 갱신을 함께 기다리고, 웹은 `navigator.locks`로 탭끼리도 한 번만 한다. 잠금을 얻으면 저장된 세션을 다시 읽는다 |
| S6 | Supabase가 refresh 토큰을 분명히 거절했을 때(`invalid_grant`)만 세션을 지운다. 연결 실패, 429, 5xx, `invalid_client`에서는 남긴다 |
| S7 | 로그아웃하면 화면 상태와 기기의 세션을 먼저 지우고 R1을 부른다. 접근 토큰이 만료됐으면 한 번 갱신해 부른다. 실패해도 기기에서는 로그아웃된다 |
| S8 | 로그아웃이나 계정 전환 전에 시작한 갱신 결과는 저장하지 않는다 |
| S9 | 새 저장 키를 쓴다. 옛 `supabase-js` 세션은 읽지 않고 지운다 |
| S10 | 토큰, `code`, `state`를 로그와 오류 문구에 넣지 않는다 |

앱의 세션 저장 위치(AsyncStorage)는 지금과 같다. 기기 저장소 암호화는 이번 범위에 넣지 않는다. Apple 로그인은 꺼진 채로 코드를 지운다. 다시 넣으려면 §6의 화면에 더해야 한다.

## 8. DB, 사진, 배포

**개인 서버 구성**(기존 Coolify와 Cloudflare Tunnel을 쓴다)

| 구성 | 공개 | 보존 |
| --- | --- | --- |
| 웹(nginx, 정적 파일) | HTTPS 주소 1개 | 없음 |
| API(기존 `server/Dockerfile`) | HTTPS 주소 1개 | 사진 볼륨 |
| PostgreSQL 17 | **공개하지 않음** | DB 볼륨 |

- **DB:** 빈 DB에 기존 마이그레이션을 처음부터 적용한다. 옛 사용자와 글은 옮기지 않는다. 도서관 목록은 기존 수집 기능으로 채운다.
- **사진:** `PostImageStorage`를 구현하는 디스크 저장소를 더한다. `POST_IMAGE_DIR`에 쓰고 API가 읽어 준다. 경로는 `<uuid>/<uuid>.jpg`와 `avatars/<uuid>/<uuid>.jpg`만 받는다. 임시 파일에 쓴 뒤 이름을 바꾸고 기존 파일은 덮어쓰지 않는다. 주소를 아는 사람이 볼 수 있는 것은 지금의 공개 버킷과 같다.
- **마이그레이션:** 배포할 때 한 번 실행하고, 실패하면 새 버전을 띄우지 않는다.
- **백업:** DB 덤프와 사진 볼륨을 하루 한 번 다른 디스크나 장치로 복사한다. 공개하기 전에 복원을 한 번 해 본다. 저장할 곳은 8f에서 정한다.

| 환경변수 | 위치 | 비밀 |
| --- | --- | --- |
| `DATABASE_URL`, 도서 제공자 API 키 | API | **예** |
| `SUPABASE_URL`, `SUPABASE_CLIENT_ID` | API | 아니오 |
| `PUBLIC_API_URL`, `POST_IMAGE_DIR`, `CORS_ALLOWED_ORIGINS` | API | 아니오 |
| `EXPO_PUBLIC_API_URL`, `EXPO_PUBLIC_SUPABASE_URL`, `EXPO_PUBLIC_SUPABASE_PUBLISHABLE_KEY`, `EXPO_PUBLIC_SUPABASE_CLIENT_ID` | 앱 빌드 | 아니오 |

`SUPABASE_SERVICE_ROLE_KEY`, `POST_IMAGE_BUCKET`, `AUTH_SESSION_CHECK`는 없앤다. **drawyourhtml 운영의 `service_role` 키는 libproject 어디에도 두지 않는다.**

## 9. 단계

PR은 단계마다 하나다. 앞 단계가 끝난 뒤 다음을 시작한다. push, Release 게시, 운영 배포는 각각 직전에 확인받고 PR 머지는 사용자가 한다.

| 단계 | 저장소 | 내용 | 담당 | 통과 조건 |
| --- | --- | --- | --- | --- |
| **8a** | auth-kit | J10과 `0.2.0` 게시 | AI. 게시 승인은 사용자 | T1 |
| **8b** | drawyourhtml | 서버에 `0.2.0`과 `directLoginOnly` 적용, 운영 배포 | AI. 배포 승인은 사용자 | T2, T3 |
| **8c** | drawyourhtml | 로그인·동의 화면, 운영 배포 | AI. 시안과 배포 승인은 사용자 | T4, T5 |
| **8d** | libproject | 옛 배포와 연결 끊기, 서버의 토큰 검사, 로그아웃 기록, 디스크 사진 저장 | AI | T6~T9 |
| **8e** | libproject | 앱 로그인과 세션, 시험 프로젝트로 로컬 확인 | AI | T10~T14 |
| **8f** | libproject, 콘솔 | 운영 OAuth 켜기, 개인 서버 배포, 실제 로그인 | 콘솔 설정과 비밀값 입력은 사용자, 나머지는 AI | T15~T19 |
| **8g** | auth-kit, 콘솔 | 옛 서비스와 시험 프로젝트 정리, 기록 | 승인과 옛 계정 작업은 사용자, 나머지는 AI | T20 |

**순서를 바꾸면 안 되는 곳:** 8b를 운영에 배포하고 T3를 확인하기 전에는 운영 프로젝트의 OAuth 서버를 켜지 않는다. 먼저 켜면 libproject 토큰이 drawyourhtml에서 통한다.

8d를 머지하고 8e를 머지할 때까지 libproject `main`의 로그인은 동작하지 않는다. 옛 배포는 별개라 영향이 없다.

### 바꿀 파일

| 단계 | 파일 | 변경 |
| --- | --- | --- |
| 8a | `jvm/src/main/kotlin/authkit/SupabaseJwtVerifier.kt`, `SupabaseJwtVerifierTest.kt`, `jvm/build.gradle.kts`, `README.md` | J10, 버전, 사용법 |
| 8b | `backend/build.gradle.kts`, `backend/gradle/verification-metadata.xml`, `backend/src/main/kotlin/dyh/Main.kt`, `AuthApiTest.kt`, 시험용 토큰 도구 | kit 버전과 해시, 옵션, 시험 |
| 8c | `frontend/src/`의 진입 파일, 동의 화면(신규), `cloud/auth.ts`, `cloud/fakeAuth.ts`, E2E(신규), 화면 계약 문서 | §6. 기존 로그인 동작은 바꾸지 않는다 |
| 8d | `scripts/deploy-web.sh`(삭제), `mobile/.env.production`, `README.md`, `.github/workflows/device-builds.yml` | 옛 주소 제거. 새 주소가 정해질 때까지 기기 빌드는 실패하게 둔다 |
| 8d | `server/app/auth.py`, `settings.py`, `main.py`, `services/post_storage.py`, 사진을 읽는 라우터, `server/migrations/versions/0034_*`(신규), `.env.example` | §4, §5, §8 |
| 8d | `server/tests/conftest.py`, `test_auth_*`, `test_post_storage.py`와 `Settings`를 직접 만드는 시험 | 새 설정과 규칙 |
| 8e | `mobile/src/auth/`의 세션 모듈(신규), `supabase.ts`(삭제), `AuthProvider.tsx`, `platform.ts`, `apiFetch.ts`와 시험, `mobile/app/login.tsx`, `package.json`, `app.config.js`, `mobile/.env.example` | §7 |
| 8f | 웹 이미지의 Dockerfile과 nginx 설정(신규), 배포용 compose(신규), `mobile/.env.production`, `README.md` | §8 |

이 표에 없는 파일이 한 단계에서 3개를 넘게 필요하면 먼저 알린다.

### 콘솔 설정

| 시점 | 곳 | 할 일 | 담당 |
| --- | --- | --- | --- |
| 8e | 시험 프로젝트 | Site URL을 로컬 drawyourhtml 주소로, 복귀 허용 주소에 로컬 `/oauth/consent`를, 앱 A의 콜백에 로컬 libproject `/login`과 `localone://auth-callback`을 등록 | 사용자 |
| 8f | 운영 프로젝트 | Site URL이 현재 drawyourhtml 웹 주소인지 확인. 복귀 허용 주소에 `<drawyourhtml 웹>/oauth/consent` 추가 | 사용자 |
| 8f | 운영 프로젝트 | OAuth Server 켜기, Authorization Path `/oauth/consent`, 동적 클라이언트 등록 끄기 | 사용자 |
| 8f | 운영 프로젝트 | **Public** 클라이언트 `libproject` 하나 등록. 콜백은 libproject 웹의 `/login`과 `localone://auth-callback` | 사용자 |
| 8f | Coolify, Cloudflare | 웹·API 주소 2개 연결, 비밀값 입력 | 사용자 |
| 8f | 카카오 개발자 콘솔 | 새 웹 주소 등록 | 사용자 |

Google 쪽 설정은 바꾸지 않는다. Google 로그인은 지금처럼 drawyourhtml의 Supabase 콜백으로만 돌아온다. Google 동의 화면에는 drawyourhtml 쪽 이름이 보인다.

## 10. 시험

| ID | 확인 | 방법 |
| --- | --- | --- |
| T1 | J10: 문자열, 빈 값, `null`, 숫자, 배열 `client_id`가 모두 거절되고 `client_id`가 없으면 통과. 두 옵션을 함께 정하면 실패. 기존 시험 전체 통과 | kit 시험 |
| T2 | **V14 ①:** 다른 조건은 모두 맞고 `client_id`만 있는 토큰이 drawyourhtml REST와 실시간 티켓 발급에서 401. 같은 토큰에서 `client_id`를 빼면 200. PAT와 기존 시험 전체 통과 | 서버 시험 |
| T3 | 배포 뒤 V7. 배포 전에 저장된 로그인이 유지됨 | 공개 주소 점검, 로그. 실제 사용자 요청이 없으면 미검증 |
| T4 | 동의 화면: 비로그인, 로그인됨, 첫 동의, 이미 동의, 취소, 만료, 잘못된 ID, 연결 실패, 다른 계정, 허용하지 않은 복귀 주소. 계정을 보여 주기 전에는 조회 요청이 0건 | E2E(가짜 인증) |
| T5 | drawyourhtml E2E 전체 통과. 비로그인 첫 화면의 외부 요청 0건. 운영 웹 서버에서 `/oauth/consent`를 바로 열어도 화면이 나옴 | Playwright, 공개 주소 점검 |
| T6 | **V14 ②:** `client_id`가 없음, 다른 값, 문자열이 아님, 익명 토큰이 libproject의 필수 로그인·선택 로그인·세션 등록 경로에서 401. 자기 값이면 200 | 서버 시험 |
| T7 | 로그아웃 뒤 같은 세션의 토큰과 갱신한 토큰이 401. 다른 기기의 세션은 200. 두 번 로그아웃해도 204 | 서버 시험(PostgreSQL) |
| T8 | 사진: 저장, 읽기, 재시작 뒤 유지, 경로 이탈(`..`, 절대 경로, 인코딩, 심볼릭 링크) 거절, 덮어쓰기 거절, 디스크 오류는 503 | 서버 시험 |
| T9 | 빈 DB에 마이그레이션 전체 적용. 필수 설정이 없으면 시작 실패. 저장소에 옛 배포를 가리키는 실행 설정이 없음 | 서버 시험, 검색 |
| T10 | 세션: PKCE와 `state`, 다른 `state` 거절, 같은 `code` 한 번만 교환, 취소와 오류 | 단위 시험 |
| T11 | 갱신: 동시 요청 10개와 두 탭에서 한 번만 갱신. 연결 실패, 429, 500, `invalid_client`에서 세션 유지, `invalid_grant`에서만 로그아웃. 로그아웃 뒤 늦게 온 갱신 결과를 버림 | 단위 시험, 브라우저 두 탭 |
| T12 | 시험 프로젝트로 로컬 두 앱을 띄워 웹 로그인 → 새로고침 → 갱신 → 로그아웃. **브라우저에서** 교환과 갱신 요청이 CORS에 막히지 않음 | 브라우저로 직접 조작하고 스크린샷 |
| T13 | **V14 실제 토큰:** 시험 프로젝트에서 받은 두 앱의 토큰을 서로의 로컬 API에 보내면 401, 자기 API에서는 200 | 로컬 서버 두 개 |
| T14 | iOS 시뮬레이터에서 로그인, 복귀, 재실행 뒤 유지. iOS·Android 번들 생성. 앱 시험 전체 통과 | 시뮬레이터, CI |
| T15 | 운영 OAuth를 켜기 직전에 AK-7의 시험을 시험 프로젝트에서 다시 실행해 5개 통과 | `LiveClientIdTest` |
| T16 | 운영에서 OAuth를 켠 뒤 drawyourhtml의 기존 로그인과 새 로그인이 정상 | 공개 주소 점검, 사용자 로그인 |
| T17 | 개인 서버의 libproject: 실제 Google 로그인, 글과 사진 올리기, 로그아웃. 다시 배포한 뒤 데이터 유지. DB 포트가 밖에서 열리지 않음 | 사용자 로그인 1회, 나머지는 AI |
| T18 | **V14 운영:** 두 앱의 실제 토큰을 서로의 운영 API에 보내면 401. 토큰은 화면과 파일에 남기지 않는다. libproject 토큰으로 데이터 API를 불러도 drawyourhtml 데이터가 나오지 않음 | 브라우저 안에서 상태 코드만 확인 |
| T19 | 백업에서 별도 DB와 폴더로 복원해 행 수와 사진이 맞음 | 개인 서버 |
| T20 | 옛 서비스를 멈춘 뒤에도 새 libproject가 정상. 설정과 번들에 옛 주소가 없음 | 공개 주소 점검, 검색 |

**V14가 하나라도 실패하면 배포하지 않는다.**

T12와 T13의 시험 사용자는 비밀번호로 만든 계정이다. drawyourhtml 화면에는 Google 로그인만 있으므로, 시험할 때는 스크립트로 로그인해 로컬 저장소에 세션을 넣는다. 제품 코드에 비밀번호 로그인을 더하지 않는다.

**자동으로 못 보는 항목:** 실제 Google 로그인(T16, T17), iPhone 실기기의 로그인 복귀(서명 없는 IPA를 LiveContainer에서 확인), Android 실기기, 장기간 갱신. 못 본 것은 미검증으로 적는다.

## 11. 옛 서비스 정리(8g)

T17~T19가 통과하고 7일 동안 문제가 없을 때 시작한다.

1. 대상(서비스 이름, 프로젝트, 표별 행 수, 사진 수)을 사용자에게 보여 준다. 함께 만든 팀원이 아직 쓰는지도 사용자가 확인한다.
2. 남길 데이터가 있으면 먼저 내려받는다.
3. **먼저 멈춘다.** Cloud Run은 공개 접근을 막고 Supabase는 일시정지한다. 이 단계는 되돌릴 수 있다.
4. T20을 확인한 뒤 삭제를 따로 승인받는다. 삭제는 되돌릴 수 없다.
5. 시험 프로젝트 `authkit-ak7`도 따로 승인받고 지운다. 8e와 8f의 T15에서 쓰므로 그 전에는 지우지 않는다.

옛 Supabase는 지금 연결된 두 계정에 없다. 그 계정의 소유자가 콘솔에서 직접 하거나 연결을 추가해야 한다. 팀 저장소는 바꾸지 않는다.

## 12. 되돌리기

| 단계 | 방법 | 주의 |
| --- | --- | --- |
| 8b | 이전 버전을 다시 배포한다 | **운영 OAuth를 켠 뒤에는 8b를 되돌리지 않는다.** 꼭 필요하면 OAuth 서버를 먼저 끄고, 발급된 접근 토큰이 만료되도록 1시간을 기다린다 |
| 8c | 화면을 되돌린다 | libproject의 새 로그인만 막힌다. 로그인된 세션은 유지된다 |
| 8d, 8e | PR을 되돌린다 | 함께 되돌린다. `revoked_sessions` 표는 남겨도 된다 |
| 8f | 이전 이미지를 다시 배포한다. 로그인에 문제가 있으면 운영 OAuth 서버를 끈다 | drawyourhtml의 직접 로그인에는 영향이 없어야 한다. DB와 사진 볼륨은 지우지 않는다 |
| 8g | 삭제 전까지는 옛 서비스를 다시 켠다 | 삭제한 뒤에는 되돌릴 수 없다 |

## 13. 위험

| 위험 | 대응 |
| --- | --- |
| OAuth 서버가 베타라 동작이 바뀔 수 있다 | T15를 배포 직전에 다시 실행한다. 장애 때 drawyourhtml의 직접 로그인은 계속 쓸 수 있다. 못 쓰게 되면 libproject를 전용 프로젝트로 옮긴다. 이때 사용자 ID가 바뀐다 |
| Supabase 프로젝트가 멈추거나 설정을 잘못 바꾸면 두 앱의 로그인이 함께 멈춘다 | 운영 설정은 표의 항목만, 한 번에 하나씩 바꾸고 T16을 확인한다 |
| libproject에 로그인하려면 drawyourhtml 웹이 떠 있어야 한다 | 이미 로그인한 사용자는 영향이 없다 |
| drawyourhtml 웹을 개인 서버로 옮기면(F7) Site URL이 바뀐다 | F7의 확인 항목에 Site URL, 복귀 주소, 동의 화면을 더한다. 8c를 시작할 때 F7 진행 상태를 먼저 본다 |
| 세션을 직접 관리하므로 갱신 결함이 생길 수 있다 | S5·S6·S8과 T11 |
| 개인 서버가 고장 나면 libproject 데이터를 잃는다 | T19를 통과하기 전에는 공개하지 않는다 |
| 옛 도서 제공자 API 키를 팀과 함께 쓰고 있을 수 있다 | 8f에서 개인용 키를 새로 받아 넣는다 |

**아직 확인하지 않은 것:** 개인 서버의 남은 메모리와 디스크, libproject에 쓸 주소, 도서관 목록을 빈 DB에 채우는 시간과 호출 한도, 운영 프로젝트의 현재 Site URL. 8f를 시작할 때 확인한다.
