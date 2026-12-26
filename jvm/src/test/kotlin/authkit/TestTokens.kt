package authkit

import kotlinx.serialization.json.*
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.ECGenParameterSpec
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Base64

/** 실행할 때마다 새 키를 만든다. 비밀키를 파일로 두지 않는다. */
object TestTokens {
    const val ISSUER = "https://testproj.supabase.co/auth/v1"
    const val EC_KID = "test-ec-key-1"
    const val RSA_KID = "test-rsa-key-1"
    val NOW: Instant = Instant.parse("2026-10-30T12:00:00Z")

    private val encoder = Base64.getUrlEncoder().withoutPadding()

    private fun ecPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    private fun rsaPair(): KeyPair =
        KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

    val ec: KeyPair = ecPair()
    val rsa: KeyPair = rsaPair()
    val otherEc: KeyPair = ecPair()
    val otherRsa: KeyPair = rsaPair()

    val ecJwk: String = (ec.public as ECPublicKey).let {
        """{"kty":"EC","crv":"P-256","alg":"ES256","use":"sig","kid":"$EC_KID","x":"${b64(it.w.affineX, 32)}","y":"${b64(it.w.affineY, 32)}"}"""
    }
    val rsaJwk: String = (rsa.public as RSAPublicKey).let {
        """{"kty":"RSA","alg":"RS256","use":"sig","kid":"$RSA_KID","n":"${b64(it.modulus, 256)}","e":"${b64(it.publicExponent, 3)}"}"""
    }
    val jwks: String = """{"keys":[$ecJwk,$rsaJwk]}"""

    private fun b64(n: BigInteger, length: Int): String {
        val raw = n.toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
        return encoder.encodeToString(ByteArray(length - raw.size) + raw)
    }

    fun encode(text: String): String = encoder.encodeToString(text.toByteArray())

    fun verifier(allowedClientIds: Set<String>? = null, provider: JwksProvider = StaticJwksProvider.fromJwksJson(jwks)) =
        SupabaseJwtVerifier(
            SupabaseAuthConfig(ISSUER, jwksProvider = provider, clock = Clock.fixed(NOW, ZoneOffset.UTC), allowedClientIds = allowedClientIds)
        )

    fun header(alg: String = "ES256", kid: String = EC_KID): String = """{"alg":"$alg","typ":"JWT","kid":"$kid"}"""

    /** 정상 클레임에서 [changes]만 바꾼다. 값은 JSON 원문이고 null이면 그 클레임을 뺀다. */
    fun payload(sub: String, vararg changes: Pair<String, String?>): String {
        val claims = linkedMapOf<String, String?>(
            "iss" to "\"$ISSUER\"",
            "aud" to "\"authenticated\"",
            "sub" to "\"$sub\"",
            "email" to "\"player@example.com\"",
            "exp" to "${NOW.epochSecond + 3600}"
        )
        claims.putAll(changes)
        return claims.filterValues { it != null }.entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" }
    }

    /** 서명 방식은 헤더의 alg가 아니라 [key]의 종류를 따른다. */
    fun sign(header: String, payload: String, key: PrivateKey = ec.private): String {
        val input = "${encode(header)}.${encode(payload)}"
        val algorithm = if (key.algorithm == "RSA") "SHA256withRSA" else "SHA256withECDSAinP1363Format"
        val signature = Signature.getInstance(algorithm).run {
            initSign(key)
            update(input.toByteArray())
            sign()
        }
        return "$input.${encoder.encodeToString(signature)}"
    }
}

class MutableClock(var now: Instant = TestTokens.NOW) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = now
}
