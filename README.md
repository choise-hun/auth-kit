# auth-kit

여러 앱이 함께 쓰는 Supabase 로그인 코드. 앱에 넣어 빌드하며 따로 띄우는 서버는 없다.

- 명세: [AK_구현명세.md](AK_구현명세.md)
- 진행: [진행_AK.md](진행_AK.md)

## 서버 모듈 (`jvm/`)

JDK 21로 `cd jvm && ./gradlew build`를 실행하면 시험과 jar 생성을 함께 한다.

앱의 `build.gradle.kts`에서 Release의 jar를 받는다.

```kotlin
repositories {
    mavenCentral()
    exclusiveContent {
        forRepository {
            ivy {
                url = uri("https://github.com/choise-hun/auth-kit/releases/download")
                patternLayout { artifact("v[revision]/[artifact]-[revision].[ext]") }
                metadataSources { artifact() }
            }
        }
        filter { includeGroup("authkit") }
    }
}

dependencies {
    implementation("authkit:auth-kit-jvm:0.2.0")
}
```

jar에는 의존성 정보가 없다. 앱에 `kotlinx-serialization-json`과 `kotlinx-coroutines-core`가 있어야 한다(Ktor 3.6.2 앱은 이미 갖고 있다).

### Supabase 프로젝트를 여러 앱이 함께 쓸 때

앱 전용 프로젝트에서는 `SupabaseAuthConfig.fromEnvOrNull()`만 쓰면 된다. 기본값에서는 `client_id`를 검사하지 않으므로 프로젝트를 공유할 때는 앱마다 아래 두 방식 중 하나를 정한다.

**직접 로그인 앱**은 프로젝트마다 하나만 둔다. `0.2.0`부터 `directLoginOnly = true`를 쓰면 `client_id`가 있는 토큰은 빈 문자열이나 JSON `null`을 포함해 모두 거절한다. 직접 로그인 앱이 둘이면 두 앱의 토큰을 구분할 수 없다.

```kotlin
val config = SupabaseAuthConfig.fromEnvOrNull()?.copy(directLoginOnly = true)
```

**OAuth 앱**은 자기 `client_id`만 허용한다. 직접 로그인 토큰도 거절한다.

```kotlin
val config = SupabaseAuthConfig.fromEnvOrNull()?.copy(allowedClientIds = setOf("<이 앱의 client_id>"))
```

`directLoginOnly = true`와 `allowedClientIds`를 함께 지정하면 설정을 만들 때 `IllegalArgumentException`이 발생한다. `0.1.0`에서 올릴 때는 생성자와 `copy`의 인자가 추가됐으므로 앱을 다시 빌드한다.

### 해시 대조

해시는 `gradle/verification-metadata.xml`로 대조한다. 값은 Release의 `SHA256SUMS`에 있다.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<verification-metadata xmlns="https://schema.gradle.org/dependency-verification">
   <configuration>
      <verify-metadata>false</verify-metadata>
      <verify-signatures>false</verify-signatures>
      <trusted-artifacts>
         <trust group="^(?!authkit$).*$" regex="true"/>
      </trusted-artifacts>
   </configuration>
   <components>
      <component group="authkit" name="auth-kit-jvm" version="0.2.0">
         <artifact name="auth-kit-jvm-0.2.0.jar">
            <sha256 value="<SHA256SUMS의 값>"/>
         </artifact>
      </component>
   </components>
</verification-metadata>
```

`v0.0.1-probe`는 Release로 받는 방식만 확인한 시험 파일이다. 앱에서 쓰지 않는다.
