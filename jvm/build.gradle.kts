plugins {
    // doloop과 같은 버전. 더 높이면 doloop이 읽지 못할 수 있다(명세 §4)
    kotlin("jvm") version "2.2.21"
}

group = "authkit"
version = "0.2.0"

repositories {
    mavenCentral()
}

dependencies {
    // 두 앱이 Ktor 3.6.2로 이미 쓰는 버전. Release의 jar에는 의존성 정보가 없으므로 앱이 갖고 있어야 한다
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    testImplementation(kotlin("test-junit5"))
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

// 같은 소스에서 같은 해시의 jar가 나오게 한다
tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
