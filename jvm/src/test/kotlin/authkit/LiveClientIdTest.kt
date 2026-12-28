package authkit

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * V15: 실제 Supabase 프로젝트에서 두 앱의 토큰을 client_id로 구분한다(AK-7 명세 §6).
 * AK7_* 환경변수가 하나도 없으면 건너뛴다. 실패 문구에 토큰, 이메일, 주소, client_id를 넣지 않는다.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LiveClientIdTest {
    private class App(val name: String, val clientId: String, val redirectUri: String)
    private class Tokens(val access: String, val refresh: String) {
        val claims: JsonObject = Json.parseToJsonElement(
            String(Base64.getUrlDecoder().decode(access.split('.')[1]))
        ).jsonObject
        val clientId: String? get() = claims.text("client_id")
        val issuedAt: Long get() = claims.getValue("iat").jsonPrimitive.long
        override fun toString() = "Tokens(생략)"
    }
    private class Reply(val status: Int, val location: String?, val body: JsonObject?) {
        /** 서버가 정한 오류 코드만 보인다. 본문과 문구는 넣지 않는다. */
        val summary: String
            get() = "HTTP $status, 오류 코드 " +
                (body?.text("error_code") ?: body?.text("error")?.takeIf { Regex("[a-z_]+").matches(it) } ?: "없음")
    }

    private companion object {
        const val SITE = "http://localhost:8787"
        val NAMES = listOf(
            "AK7_SUPABASE_URL", "AK7_PUBLISHABLE_KEY", "AK7_CLIENT_A", "AK7_CLIENT_B", "AK7_EMAIL", "AK7_PASSWORD"
        )
        fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun enc(value: String): String = URLEncoder.encode(value, Charsets.UTF_8)
        fun random(): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
    }

    private val env = NAMES.associateWith { System.getenv(it)?.trim().orEmpty() }
    private val auth = env.getValue("AK7_SUPABASE_URL").trimEnd('/') + "/auth/v1"
    private val apiKey = env.getValue("AK7_PUBLISHABLE_KEY")
    private val appA = App("A", env.getValue("AK7_CLIENT_A"), "$SITE/a/callback")
    private val appB = App("B", env.getValue("AK7_CLIENT_B"), "$SITE/b/callback")
    private val http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build()

    private val direct by lazy { login() }
    private val firstA by lazy { tokensFor(appA) }
    private val firstB by lazy { tokensFor(appB) }
    private val refreshedA by lazy { refreshTwice(appA, firstA) }
    private val refreshedB by lazy { refreshTwice(appB, firstB) }

    @BeforeAll
    fun checkSettings() {
        val missing = env.filterValues { it.isEmpty() }.keys
        assumeTrue(missing.size < NAMES.size, "AK7_* 설정이 없어 실제 프로젝트 시험을 건너뜁니다.")
        assertTrue(missing.isEmpty(), "빠진 설정: $missing")
        assertTrue(auth.startsWith("https://"), "AK7_SUPABASE_URL은 https 주소여야 합니다.")
        assertTrue(!apiKey.startsWith("sb_secret_"), "secret 키는 쓰지 않습니다. publishable 키를 넣으세요.")

        val version = send("GET", "/health").body?.text("version") ?: "모름"
        val keys = send("GET", "/.well-known/jwks.json").body?.get("keys") as? JsonArray ?: JsonArray(emptyList())
        val algorithms = keys.map { it.jsonObject.text("alg") }
        println("AK-7 Auth 서버 버전: $version, JWKS alg: $algorithms")
        assertTrue(algorithms.any { it == "ES256" || it == "RS256" }, "kit이 받는 서명 키가 없습니다: $algorithms")
    }

    @Test
    fun `L1 최초 발급한 두 앱의 토큰은 client_id로 구분된다`() {
        assertTrue(appA.clientId != appB.clientId, "두 앱의 등록 값이 같습니다.")
        assertTrue(firstA.clientId == appA.clientId, "A 토큰의 client_id가 등록 값과 다릅니다.")
        assertTrue(firstB.clientId == appB.clientId, "B 토큰의 client_id가 등록 값과 다릅니다.")
        for (name in listOf("iss", "aud", "sub")) {
            assertTrue(firstA.claims[name] != null && firstA.claims[name] == firstB.claims[name], "$name 값이 다릅니다.")
        }
    }

    @Test
    fun `L2 두 번 갱신해도 client_id가 유지된다`() {
        assertTrue((refreshedA + refreshedB).size == 4)
    }

    @Test
    fun `L3 kit은 허용한 앱의 토큰만 받는다`() {
        val a = refreshedA + firstA
        val b = refreshedB + firstB
        val open = verifier(null)
        // 아래의 거절이 만료나 서명 때문이 아님을 먼저 확인한다
        (a + b + direct).forEach { accepts(open, it) }
        assertTrue("client_id" !in direct.claims, "직접 로그인 토큰에 client_id가 있습니다.")

        verifier(setOf(appA.clientId)).let { only ->
            a.forEach { accepts(only, it) }
            (b + direct).forEach { rejects(only, it) }
        }
        verifier(setOf(appB.clientId)).let { only ->
            b.forEach { accepts(only, it) }
            (a + direct).forEach { rejects(only, it) }
        }
    }

    @Test
    fun `L4 refresh 토큰은 다른 앱이나 일반 갱신 주소에서 쓸 수 없다`() {
        for ((owner, other, last) in listOf(
            Triple(appA, appB, refreshedA.last()), Triple(appB, appA, refreshedB.last())
        )) {
            denied("${owner.name}의 refresh 토큰을 ${other.name}로 갱신", refreshReply(other, last), 400, 401, 403)
            denied(
                "${owner.name}의 refresh 토큰을 일반 주소로 갱신",
                send("POST", "/token?grant_type=refresh_token", json = buildJsonObject { put("refresh_token", last.refresh) }),
                400, 401, 403
            )
            // 원래 앱에서는 여전히 쓸 수 있어야 위의 거절이 앱 구분 때문이라고 말할 수 있다
            assertTrue(refresh(owner, last).clientId == owner.clientId, "${owner.name}의 client_id가 바뀌었습니다.")
        }
    }

    @Test
    fun `L5 한 앱의 토큰으로 다른 앱의 승인 요청을 처리할 수 없다`() {
        for ((holder, target) in listOf(firstA to appB, firstB to appA)) {
            val verifier = random()
            val id = authorize(target, verifier)
            denied("승인 요청 조회", send("GET", "/oauth/authorizations/$id", bearer = holder.access), 401, 403)
            denied("승인", consent(id, holder.access), 401, 403)
            // 같은 요청을 직접 로그인한 사용자는 처리할 수 있어야 한다
            assertTrue(exchange(target, approve(id), verifier).clientId == target.clientId)
        }
    }

    private fun verifier(allowed: Set<String>?) = SupabaseJwtVerifier(
        SupabaseAuthConfig(auth, jwksProvider = jwks, allowedClientIds = allowed)
    )
    private val jwks by lazy { HttpJwksProvider(URI("$auth/.well-known/jwks.json")) }

    private fun accepts(verifier: SupabaseJwtVerifier, tokens: Tokens) {
        val user = runBlocking { verifier.verifyToken(tokens.access) }
        assertTrue(user.id.toString() == tokens.claims.text("sub"), "사용자가 다릅니다.")
    }

    private fun rejects(verifier: SupabaseJwtVerifier, tokens: Tokens) {
        assertFailsWith<InvalidTokenException>("다른 앱의 토큰이 통과했습니다.") {
            runBlocking { verifier.verifyToken(tokens.access) }
        }
    }

    private fun denied(what: String, reply: Reply, vararg expected: Int) {
        println("AK-7 $what: ${reply.summary}")
        assertTrue(reply.body?.containsKey("access_token") != true, "$what: 토큰이 발급됐습니다.")
        assertTrue(reply.status in expected, "$what: 예상한 거절이 아닙니다. ${reply.summary}")
    }

    private fun login(): Tokens = tokens("직접 로그인", send("POST", "/token?grant_type=password", json = buildJsonObject {
        put("email", env.getValue("AK7_EMAIL"))
        put("password", env.getValue("AK7_PASSWORD"))
    }))

    private fun tokensFor(app: App): Tokens {
        val verifier = random()
        return exchange(app, approve(authorize(app, verifier)), verifier)
    }

    /** 승인 요청을 만들고 authorization_id를 돌려준다. */
    private fun authorize(app: App, verifier: String): String {
        val challenge = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val query = form(
            "response_type" to "code", "client_id" to app.clientId, "redirect_uri" to app.redirectUri,
            "state" to random(), "scope" to "email", "code_challenge" to challenge, "code_challenge_method" to "S256"
        )
        val reply = send("GET", "/oauth/authorize?$query")
        return reply.location?.let { queryValue(it, "authorization_id") }
            ?: fail("${app.name} 승인 요청을 만들지 못했습니다. ${reply.summary}")
    }

    /** 직접 로그인한 사용자로 승인한다. 이미 동의했으면 조회할 때 이동 주소가 바로 온다. */
    private fun approve(id: String): String {
        val details = send("GET", "/oauth/authorizations/$id", bearer = direct.access)
        assertTrue(details.status == 200, "승인 요청 조회 실패. ${details.summary}")
        val target = details.body?.text("redirect_url") ?: consent(id, direct.access).let {
            it.body?.text("redirect_url") ?: fail("승인 실패. ${it.summary}")
        }
        return queryValue(target, "code") ?: fail("이동 주소에 code가 없습니다.")
    }

    private fun consent(id: String, bearer: String): Reply =
        send("POST", "/oauth/authorizations/$id/consent", bearer = bearer, json = buildJsonObject { put("action", "approve") })

    private fun exchange(app: App, code: String, verifier: String): Tokens = tokens(
        "${app.name} 코드 교환",
        send("POST", "/oauth/token", form = form(
            "grant_type" to "authorization_code", "code" to code, "client_id" to app.clientId,
            "redirect_uri" to app.redirectUri, "code_verifier" to verifier
        ))
    )

    private fun refreshTwice(app: App, first: Tokens): List<Tokens> {
        val once = refresh(app, first)
        val twice = refresh(app, once)
        listOf(once, twice).forEachIndexed { i, it ->
            assertTrue(it.clientId == app.clientId, "${app.name}의 ${i + 1}번째 갱신에서 client_id가 유지되지 않았습니다.")
        }
        return listOf(once, twice)
    }

    private fun refresh(app: App, previous: Tokens): Tokens {
        Thread.sleep(1100) // iat는 초 단위라 새로 발급한 토큰인지 가리려면 1초가 지나야 한다
        val next = tokens("${app.name} 갱신", refreshReply(app, previous))
        assertTrue(next.issuedAt > previous.issuedAt, "${app.name} 갱신이 새 토큰을 주지 않았습니다.")
        return next
    }

    private fun refreshReply(app: App, previous: Tokens): Reply = send("POST", "/oauth/token", form = form(
        "grant_type" to "refresh_token", "refresh_token" to previous.refresh, "client_id" to app.clientId
    ))

    private fun tokens(what: String, reply: Reply): Tokens {
        val access = reply.body?.text("access_token")
        val refresh = reply.body?.text("refresh_token")
        if (reply.status != 200 || access == null || refresh == null) fail("$what 실패. ${reply.summary}")
        return Tokens(access, refresh)
    }

    private fun form(vararg values: Pair<String, String>): String =
        values.joinToString("&") { (name, value) -> "$name=${enc(value)}" }

    private fun queryValue(url: String, name: String): String? = URI(url).rawQuery.orEmpty().split('&')
        .firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.let { URLDecoder.decode(it, Charsets.UTF_8) }

    private fun send(
        method: String, path: String, bearer: String? = null, json: JsonObject? = null, form: String? = null
    ): Reply {
        val request = HttpRequest.newBuilder(URI(auth + path)).timeout(Duration.ofSeconds(15))
            .header("apikey", apiKey).header("Origin", SITE)
        bearer?.let { request.header("Authorization", "Bearer $it") }
        val body = json?.toString() ?: form
        if (body != null) {
            request.header("Content-Type", if (json != null) "application/json" else "application/x-www-form-urlencoded")
        }
        request.method(method, body?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody())
        val response = http.send(request.build(), HttpResponse.BodyHandlers.ofString())
        // 호출 제한과 서버 오류는 통과도 거절도 아니다(명세 §7)
        if (response.statusCode() == 429 || response.statusCode() >= 500) {
            fail("판정 불가: HTTP ${response.statusCode()}. 잠시 뒤 다시 실행하세요.")
        }
        return Reply(
            response.statusCode(),
            response.headers().firstValue("location").orElse(null),
            runCatching { Json.parseToJsonElement(response.body()).jsonObject }.getOrNull()
        )
    }
}
