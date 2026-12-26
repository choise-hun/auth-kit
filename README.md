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
    implementation("authkit:auth-kit-jvm:<버전>")
}
```

jar에는 의존성 정보가 없다. 앱에 `kotlinx-serialization-json`과 `kotlinx-coroutines-core`가 있어야 한다(Ktor 3.6.2 앱은 이미 갖고 있다).

### Supabase 프로젝트를 여러 앱이 함께 쓸 때

앱 전용 프로젝트면 `SupabaseAuthConfig.fromEnvOrNull()`만 쓰면 된다. 프로젝트 하나를 함께 쓰는 앱은 자기 `client_id`를 반드시 정한다. 정하지 않으면 다른 앱의 토큰도 통과한다.

```kotlin
val config = SupabaseAuthConfig.fromEnvOrNull()?.copy(allowedClientIds = setOf("<이 앱의 client_id>"))
```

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
      <component group="authkit" name="auth-kit-jvm" version="<버전>">
         <artifact name="auth-kit-jvm-<버전>.jar">
            <sha256 value="<SHA256SUMS의 값>"/>
         </artifact>
      </component>
   </components>
</verification-metadata>
```

`v0.0.1-probe`는 Release로 받는 방식만 확인한 시험 파일이다. 앱에서 쓰지 않는다.
