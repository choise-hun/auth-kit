package authkit

import kotlinx.serialization.json.*
import java.net.URI
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.time.Clock
import java.util.Base64
import java.util.UUID

/**
 * JWT 검증을 통과한 인증 사용자 컨텍스트.
 * [expiresAtEpochSecond]는 토큰의 만료 시각(초)이다.
 */
data class AuthenticatedUser(
    val id: UUID,
    val email: String,
    val displayNameHint: String,
    val expiresAtEpochSecond: Long? = null
)

/**
 * [allowedClientIds]는 여러 앱이 Supabase 프로젝트 하나를 함께 쓸 때만 정한다.
 * 정하면 `client_id`가 목록에 있는 토큰만 받는다. `client_id`가 없는 일반 로그인 토큰도 거절한다.
 * [directLoginOnly]가 true이면 `client_id`가 없는 토큰만 받는다. 두 옵션은 함께 쓸 수 없다.
 * 두 옵션 모두 기본값이면 `client_id`를 검사하지 않는다.
 */
data class SupabaseAuthConfig(
    val issuer: String,
    val audience: String = "authenticated",
    val jwksProvider: JwksProvider,
    val clock: Clock = Clock.systemUTC(),
    val allowedClientIds: Set<String>? = null,
    val directLoginOnly: Boolean = false
) {
    init {
        require(!directLoginOnly || allowedClientIds == null) {
            "directLoginOnly와 allowedClientIds는 함께 설정할 수 없습니다."
        }
        require(allowedClientIds == null || (allowedClientIds.isNotEmpty() && allowedClientIds.none { it.isBlank() })) {
            "allowedClientIds는 비어 있거나 빈 값을 담을 수 없습니다."
        }
    }

    companion object {
        fun fromEnvOrNull(env: Map<String, String> = System.getenv()): SupabaseAuthConfig? {
            val rawUrl = env["SUPABASE_URL"]?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
                ?: return null
            val issuer = "$rawUrl/auth/v1"
            val jwksUri = URI("$issuer/.well-known/jwks.json")
            return SupabaseAuthConfig(
                issuer = issuer,
                audience = "authenticated",
                jwksProvider = HttpJwksProvider(jwksUri)
            )
        }
    }
}

class SupabaseJwtVerifier(private val config: SupabaseAuthConfig) {

    companion object {
        private val ALLOWED_ALGORITHMS = setOf("ES256", "RS256")
        private val urlDecoder = Base64.getUrlDecoder()
    }

    suspend fun verifyBearerHeader(authHeader: String?): AuthenticatedUser {
        return verifyToken(parseBearer(authHeader))
    }

    suspend fun verifyToken(token: String): AuthenticatedUser {
        val parts = token.split('.')
        if (parts.size != 3 || parts.any { it.isEmpty() }) {
            throw InvalidTokenException("올바르지 않은 JWT 형식입니다.")
        }

        val headerB64 = parts[0]
        val payloadB64 = parts[1]
        val signatureB64 = parts[2]

        val headerObj = decodeJsonObject(headerB64, "JWT 헤더")
        val alg = headerObj["alg"].primitiveContent()
            ?: throw InvalidTokenException("JWT 헤더에 alg가 없습니다.")
        if (alg !in ALLOWED_ALGORITHMS) {
            throw InvalidTokenException("지원하지 않는 서명 알고리즘입니다.")
        }

        val kid = headerObj["kid"].primitiveContent()?.takeIf { it.isNotBlank() }
            ?: throw InvalidTokenException("JWT 헤더에 kid가 없습니다.")

        val jwkKey = config.jwksProvider.resolveKey(kid)
            ?: throw InvalidTokenException("알 수 없는 서명 키(kid)입니다.")

        if (jwkKey.alg != alg) {
            throw InvalidTokenException("토큰 알고리즘과 서명 키 알고리즘이 일치하지 않습니다.")
        }

        val signatureBytes = try {
            urlDecoder.decode(signatureB64)
        } catch (_: IllegalArgumentException) {
            throw InvalidTokenException("올바르지 않은 서명 인코딩입니다.")
        }

        val signingInput = "$headerB64.$payloadB64".toByteArray(Charsets.US_ASCII)
        val verified = verifySignature(alg, jwkKey.publicKey, signingInput, signatureBytes)
        if (!verified) {
            throw InvalidTokenException("토큰 서명 검증에 실패했습니다.")
        }

        val payloadObj = decodeJsonObject(payloadB64, "JWT 페이로드")

        // 1. iss 검증
        val iss = payloadObj["iss"].primitiveContent()
        if (iss != config.issuer) {
            throw InvalidTokenException("유효하지 않은 토큰 발급자(iss)입니다.")
        }

        // 2. aud 검증 ("authenticated")
        val audElement = payloadObj["aud"]
            ?: throw InvalidTokenException("토큰에 대상(aud) 클레임이 없습니다.")
        val audMatches = when (audElement) {
            is JsonPrimitive -> audElement.isString && audElement.content == config.audience
            is JsonArray -> audElement.any { it is JsonPrimitive && it.isString && it.content == config.audience }
            else -> false
        }
        if (!audMatches) {
            throw InvalidTokenException("유효하지 않은 토큰 대상(aud)입니다.")
        }

        // 2-1. client_id 검증(J8, J10) — JSON null도 클레임이 있는 경우다
        if (config.directLoginOnly && "client_id" in payloadObj) {
            throw InvalidTokenException("이 앱에서 발급받은 토큰이 아닙니다.")
        }
        if (config.allowedClientIds != null) {
            val clientId = (payloadObj["client_id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (clientId == null || clientId !in config.allowedClientIds) {
                throw InvalidTokenException("이 앱에서 발급받은 토큰이 아닙니다.")
            }
        }

        // 3. exp 및 nbf 검증
        val nowEpochSec = config.clock.instant().epochSecond
        val exp = payloadObj["exp"].primitiveLong()
            ?: throw InvalidTokenException("토큰에 만료 시각(exp) 클레임이 없습니다.")
        if (nowEpochSec >= exp) {
            throw InvalidTokenException("만료된 인증 토큰입니다.")
        }

        val nbfElement = payloadObj["nbf"]
        val nbf = nbfElement.primitiveLong()
        if (nbfElement != null && nbfElement !is JsonNull && nbf == null) {
            throw InvalidTokenException("토큰의 유효 시각(nbf) 형식이 올바르지 않습니다.")
        }
        if (nbf != null && nowEpochSec < nbf) {
            throw InvalidTokenException("아직 유효 시각(nbf)이 도래하지 않은 토큰입니다.")
        }

        // 4. sub (users.id UUID) 검증
        val subStr = payloadObj["sub"].primitiveContent()?.takeIf { it.isNotBlank() }
            ?: throw InvalidTokenException("토큰에 사용자 식별자(sub)가 없습니다.")
        val userId = try {
            UUID.fromString(subStr)
        } catch (_: IllegalArgumentException) {
            throw InvalidTokenException("유효한 UUID 형식의 사용자 식별자(sub)가 아닙니다.")
        }

        // 5. 익명 로그인 토큰 거부(J5) — 익명 토큰도 aud=authenticated로 온다
        val isAnonymous = (payloadObj["is_anonymous"] as? JsonPrimitive)?.booleanOrNull
        if (isAnonymous == true) {
            throw InvalidTokenException("익명 로그인 토큰은 사용할 수 없습니다.")
        }

        // 선택 클레임도 있으면 원시 타입이어야 한다(배열·객체는 잘못된 토큰)
        val emailElement = payloadObj["email"]
        if (emailElement != null && emailElement !is JsonPrimitive) {
            throw InvalidTokenException("토큰의 이메일(email) 형식이 올바르지 않습니다.")
        }
        val email = emailElement.primitiveContent()?.trim().orEmpty()
        val metadataObj = payloadObj["user_metadata"] as? JsonObject
        for (key in listOf("full_name", "name")) {
            val v = metadataObj?.get(key)
            if (v != null && v !is JsonPrimitive) {
                throw InvalidTokenException("토큰의 사용자 메타데이터 형식이 올바르지 않습니다.")
            }
        }
        val metaName = metadataObj?.get("full_name").primitiveContent()?.trim()?.takeIf { it.isNotEmpty() }
            ?: metadataObj?.get("name").primitiveContent()?.trim()?.takeIf { it.isNotEmpty() }
        val displayNameHint = (metaName ?: email.substringBefore('@')).take(100)

        return AuthenticatedUser(
            id = userId,
            email = email,
            displayNameHint = displayNameHint,
            expiresAtEpochSecond = exp
        )
    }

    private fun decodeJsonObject(base64Url: String, label: String): JsonObject {
        return try {
            val decoded = String(urlDecoder.decode(base64Url), Charsets.UTF_8)
            Json.parseToJsonElement(decoded).jsonObject
        } catch (_: Exception) {
            throw InvalidTokenException("$label 파싱에 실패했습니다.")
        }
    }

    private fun verifySignature(
        alg: String,
        publicKey: PublicKey,
        signingInput: ByteArray,
        signatureBytes: ByteArray
    ): Boolean {
        return try {
            when (alg) {
                "ES256" -> {
                    if (publicKey !is ECPublicKey || signatureBytes.size != 64) return false
                    Signature.getInstance("SHA256withECDSAinP1363Format").run {
                        initVerify(publicKey)
                        update(signingInput)
                        verify(signatureBytes)
                    }
                }
                "RS256" -> {
                    if (publicKey !is RSAPublicKey) return false
                    Signature.getInstance("SHA256withRSA").run {
                        initVerify(publicKey)
                        update(signingInput)
                        verify(signatureBytes)
                    }
                }
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }
}

/** 값이 JSON 원시(문자열·숫자·불리언)가 아니면(배열·객체) null. `jsonPrimitive`는 그때 예외를 던져 500이 된다 */
private fun JsonElement?.primitiveContent(): String? = (this as? JsonPrimitive)?.contentOrNull

private fun JsonElement?.primitiveLong(): Long? = (this as? JsonPrimitive)?.longOrNull
