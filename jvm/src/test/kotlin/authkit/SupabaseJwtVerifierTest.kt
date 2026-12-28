package authkit

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.time.Clock
import java.time.ZoneOffset
import java.util.Base64
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.*

/** 명세 §9 V1·V2. */
class SupabaseJwtVerifierTest {
    private val t = TestTokens
    private val id = UUID.randomUUID()
    private val sub = id.toString()
    private val now = t.NOW.epochSecond

    private fun token(vararg changes: Pair<String, String?>) = t.sign(t.header(), t.payload(sub, *changes))

    private fun verify(token: String) = runBlocking { t.verifier().verifyToken(token) }

    /** 거절 문구까지 확인해, 다른 이유로 거절된 것을 통과로 보지 않는다. */
    private fun assertRejected(name: String, message: String, token: String) {
        val e = assertFailsWith<InvalidTokenException>(name) { verify(token) }
        assertEquals(message, e.message, name)
    }

    @Test
    fun `V1 정상 ES256과 RS256 토큰은 통과한다`() {
        val expected = AuthenticatedUser(id, "player@example.com", "player", now + 3600)
        assertEquals(expected, verify(token()))
        assertEquals(expected, verify(t.sign(t.header("RS256", t.RSA_KID), t.payload(sub), t.rsa.private)))
    }

    @Test
    fun `V1 정상 토큰의 여러 모양`() {
        verify(token("aud" to """["other","authenticated"]"""))
        verify(token("nbf" to "$now"))
        verify(token("nbf" to "null"))
        verify(token("exp" to "${now + 1}"))
        verify(token("is_anonymous" to "false"))
        assertEquals("", verify(token("email" to null)).email)
        assertEquals("미나", verify(token("user_metadata" to """{"full_name":" 미나 ","name":"다른 이름"}""")).displayNameHint)
        assertEquals("다른 이름", verify(token("user_metadata" to """{"full_name":" ","name":"다른 이름"}""")).displayNameHint)
        assertEquals("가".repeat(100), verify(token("user_metadata" to """{"name":"${"가".repeat(120)}"}""")).displayNameHint)
        assertEquals("a".repeat(100), verify(token("email" to "\"${"a".repeat(120)}@example.com\"")).displayNameHint)
    }

    @Test
    fun `V2 위조 서명과 알고리즘 바꿔치기`() {
        val signature = "토큰 서명 검증에 실패했습니다."
        val algorithm = "지원하지 않는 서명 알고리즘입니다."
        val mismatch = "토큰 알고리즘과 서명 키 알고리즘이 일치하지 않습니다."
        val (h, p, s) = token().split('.')

        assertRejected("다른 EC 키", signature, t.sign(t.header(), t.payload(sub), t.otherEc.private))
        assertRejected("다른 RSA 키", signature, t.sign(t.header("RS256", t.RSA_KID), t.payload(sub), t.otherRsa.private))
        assertRejected("내용만 교체", signature, "$h.${t.encode(t.payload(UUID.randomUUID().toString()))}.$s")
        assertRejected("0으로 채운 서명", signature, "$h.$p.${Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(64))}")
        assertRejected("DER 길이 서명", signature, "$h.$p.${Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(70))}")
        assertRejected("서명 인코딩", "올바르지 않은 서명 인코딩입니다.", "$h.$p.***")

        assertRejected("alg none", algorithm, t.sign(t.header("none"), t.payload(sub)))
        assertRejected("alg ES384", algorithm, t.sign(t.header("ES384"), t.payload(sub)))
        // 공개키를 HMAC 비밀키로 쓰는 공격
        val input = "${t.encode(t.header("HS256", t.RSA_KID))}.${t.encode(t.payload(sub))}"
        val mac = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(t.rsa.public.encoded, "HmacSHA256"))
            doFinal(input.toByteArray())
        }
        assertRejected("HS256 혼동", algorithm, "$input.${Base64.getUrlEncoder().withoutPadding().encodeToString(mac)}")
        assertRejected("RSA kid에 ES256", mismatch, t.sign(t.header("ES256", t.RSA_KID), t.payload(sub)))
        assertRejected("EC kid에 RS256", mismatch, t.sign(t.header("RS256", t.EC_KID), t.payload(sub), t.rsa.private))
        assertRejected("모르는 kid", "알 수 없는 서명 키(kid)입니다.", t.sign(t.header(kid = "unknown"), t.payload(sub)))
    }

    @Test
    fun `V2 잘못된 클레임 값`() {
        val iss = "유효하지 않은 토큰 발급자(iss)입니다."
        val aud = "유효하지 않은 토큰 대상(aud)입니다."
        val exp = "만료된 인증 토큰입니다."
        val uuid = "유효한 UUID 형식의 사용자 식별자(sub)가 아닙니다."
        assertRejected("iss 다름", iss, token("iss" to "\"https://other.supabase.co/auth/v1\""))
        assertRejected("iss 끝 슬래시", iss, token("iss" to "\"${t.ISSUER}/\""))
        assertRejected("iss 없음", iss, token("iss" to null))
        assertRejected("aud 다름", aud, token("aud" to "\"anon\""))
        assertRejected("aud 배열에 없음", aud, token("aud" to """["anon"]"""))
        assertRejected("aud 없음", "토큰에 대상(aud) 클레임이 없습니다.", token("aud" to null))
        assertRejected("만료", exp, token("exp" to "${now - 10}"))
        assertRejected("만료 경계", exp, token("exp" to "$now"))
        assertRejected("exp 없음", "토큰에 만료 시각(exp) 클레임이 없습니다.", token("exp" to null))
        assertRejected("이른 nbf", "아직 유효 시각(nbf)이 도래하지 않은 토큰입니다.", token("nbf" to "${now + 60}"))
        assertRejected("sub UUID 아님", uuid, token("sub" to "\"not-a-uuid\""))
        assertRejected("sub 없음", "토큰에 사용자 식별자(sub)가 없습니다.", token("sub" to null))
        assertRejected("익명", "익명 로그인 토큰은 사용할 수 없습니다.", token("is_anonymous" to "true"))
    }

    @Test
    fun `V2 배열과 객체 클레임`() {
        val messages = mapOf(
            "iss" to "유효하지 않은 토큰 발급자(iss)입니다.",
            "exp" to "토큰에 만료 시각(exp) 클레임이 없습니다.",
            "nbf" to "토큰의 유효 시각(nbf) 형식이 올바르지 않습니다.",
            "sub" to "토큰에 사용자 식별자(sub)가 없습니다.",
            "email" to "토큰의 이메일(email) 형식이 올바르지 않습니다."
        )
        for ((claim, message) in messages) for (value in listOf("[]", "{}")) {
            assertRejected("$claim $value", message, token(claim to value))
        }
        assertRejected("nbf 문자열", messages.getValue("nbf"), token("nbf" to "\"soon\""))
        assertRejected("aud 객체", "유효하지 않은 토큰 대상(aud)입니다.", token("aud" to "{}"))
        for (key in listOf("full_name", "name")) for (value in listOf("[]", "{}")) {
            assertRejected(
                "$key $value", "토큰의 사용자 메타데이터 형식이 올바르지 않습니다.",
                token("user_metadata" to """{"$key":$value}""")
            )
        }
        for (value in listOf("[]", "{}")) {
            assertRejected("alg $value", "JWT 헤더에 alg가 없습니다.", t.sign("""{"alg":$value,"kid":"${t.EC_KID}"}""", t.payload(sub)))
            assertRejected("kid $value", "JWT 헤더에 kid가 없습니다.", t.sign("""{"alg":"ES256","kid":$value}""", t.payload(sub)))
        }
    }

    @Test
    fun `V2 깨진 토큰과 Bearer 헤더`() {
        val valid = token()
        val (h, p) = valid.split('.')
        for (broken in listOf("abc", "$h.$p", "$h.$p.", "$valid.x")) {
            assertRejected(broken.take(5), "올바르지 않은 JWT 형식입니다.", broken)
        }
        assertRejected("헤더가 JSON 아님", "JWT 헤더 파싱에 실패했습니다.", "abc.$p.abc")
        assertRejected("내용이 객체 아님", "JWT 페이로드 파싱에 실패했습니다.", t.sign(t.header(), "[]"))

        assertEquals(valid, parseBearer("Bearer $valid"))
        assertEquals(valid, parseBearer("bearer  $valid "))
        assertEquals(id, runBlocking { t.verifier().verifyBearerHeader("Bearer $valid") }.id)
        val headers = listOf(
            null to "Authorization 헤더가 누락되었습니다.",
            " " to "Authorization 헤더가 누락되었습니다.",
            "Basic $valid" to "Bearer 토큰 형식이 아닙니다.",
            "Bearer    " to "인증 토큰이 비어 있습니다."
        )
        for ((header, message) in headers) {
            assertEquals(message, assertFailsWith<InvalidTokenException> { parseBearer(header) }.message)
            assertEquals(message, assertFailsWith<InvalidTokenException> { runBlocking { t.verifier().verifyBearerHeader(header) } }.message)
        }
    }

    @Test
    fun `J2 취소는 토큰 거절로 바꾸지 않는다`() {
        val verifier = t.verifier(provider = { throw CancellationException("cancelled") })
        assertFailsWith<CancellationException> { runBlocking { verifier.verifyToken(token()) } }
    }

    @Test
    fun `환경변수로 설정을 만든다`() {
        assertNull(SupabaseAuthConfig.fromEnvOrNull(emptyMap()))
        assertNull(SupabaseAuthConfig.fromEnvOrNull(mapOf("SUPABASE_URL" to " ")))
        val config = assertNotNull(SupabaseAuthConfig.fromEnvOrNull(mapOf("SUPABASE_URL" to " https://testproj.supabase.co/ ")))
        assertEquals(t.ISSUER, config.issuer)
        assertEquals("authenticated", config.audience)
        assertNull(config.allowedClientIds)
        assertFalse(config.directLoginOnly)
    }

    @Test
    fun `V13 허용한 앱의 토큰만 받는다`() {
        val verifier = t.verifier(allowedClientIds = setOf("app-a", "app-a-mobile"))
        fun check(token: String) = runBlocking { verifier.verifyToken(token) }

        assertEquals(id, check(token("client_id" to "\"app-a\"")).id)
        assertEquals(id, check(token("client_id" to "\"app-a-mobile\"")).id)
        val rejected = listOf(null, "null", "\"app-b\"", "\"APP-A\"", "\"app-a \"", "\"\"", "1", "[\"app-a\"]", "{}")
        for (value in rejected) {
            val e = assertFailsWith<InvalidTokenException>("$value") { check(token("client_id" to value)) }
            assertEquals("이 앱에서 발급받은 토큰이 아닙니다.", e.message, "$value")
        }
        // 서명 검사가 먼저다. client_id만 맞춘 위조 토큰은 통과하지 못한다
        val forged = t.sign(t.header(), t.payload(sub, "client_id" to "\"app-a\""), t.otherEc.private)
        assertEquals("토큰 서명 검증에 실패했습니다.", assertFailsWith<InvalidTokenException> { check(forged) }.message)
    }

    private val clientIdValues = listOf("\"app-a\"", "\"\"", "\" \"", "null", "1", "[\"app-a\"]", "[]", "{}", "false")

    @Test
    fun `T1 기본 설정은 client_id와 무관하게 같은 사용자를 반환한다`() {
        val expected = verify(token())
        for (value in clientIdValues) {
            assertEquals(expected, verify(token("client_id" to value)), value)
        }
    }

    @Test
    fun `T1 직접 로그인 전용이면 client_id가 없는 토큰만 받는다`() {
        val config = SupabaseAuthConfig(
            t.ISSUER,
            jwksProvider = StaticJwksProvider.fromJwksJson(t.jwks),
            clock = Clock.fixed(t.NOW, ZoneOffset.UTC),
            directLoginOnly = true
        )
        val verifier = SupabaseJwtVerifier(config)
        val direct = token()
        assertEquals(verify(direct), runBlocking { verifier.verifyToken(direct) })
        for (value in clientIdValues) {
            val jwt = token("client_id" to value)
            val e = assertFailsWith<InvalidTokenException>(value) { runBlocking { verifier.verifyToken(jwt) } }
            assertEquals("이 앱에서 발급받은 토큰이 아닙니다.", e.message, value)
        }
    }

    @Test
    fun `T1 직접 로그인 전용과 허용 목록은 함께 설정할 수 없다`() {
        val config = assertNotNull(SupabaseAuthConfig.fromEnvOrNull(mapOf("SUPABASE_URL" to "https://testproj.supabase.co")))
        assertFailsWith<IllegalArgumentException> {
            config.copy(directLoginOnly = true, allowedClientIds = setOf("app-a"))
        }
    }

    @Test
    fun `V13 목록을 정하지 않으면 client_id를 보지 않는다`() {
        for (value in listOf(null, "\"app-b\"", "[]")) assertEquals(id, verify(token("client_id" to value)).id)
    }

    @Test
    fun `V13 빈 목록은 설정할 때 거절한다`() {
        for (ids in listOf(emptySet(), setOf("app-a", " "))) {
            assertFailsWith<IllegalArgumentException> { t.verifier(allowedClientIds = ids) }
        }
    }
}
