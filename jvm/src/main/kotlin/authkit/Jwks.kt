package authkit

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.future.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import java.math.BigInteger
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.PublicKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.RSAPublicKeySpec
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Base64

/**
 * JWKS에서 파싱된 개별 서명 검증 공개키.
 */
data class JwkKey(
    val kid: String,
    val kty: String,
    val alg: String,
    val publicKey: PublicKey
) {
    override fun toString(): String = "JwkKey(kid=$kid, kty=$kty, alg=$alg)"
}

fun interface JwksProvider {
    suspend fun resolveKey(kid: String): JwkKey?
}

/**
 * 고정된 공개키 목록 또는 JWKS JSON 문자열을 사용하는 JwksProvider (단위·통합 테스트용).
 */
class StaticJwksProvider(keys: List<JwkKey>) : JwksProvider {
    private val keyMap: Map<String, JwkKey> = keys.associateBy { it.kid }

    override suspend fun resolveKey(kid: String): JwkKey? = keyMap[kid]

    companion object {
        fun fromJwksJson(jwksJson: String): StaticJwksProvider =
            StaticJwksProvider(JwksParser.parseJwks(jwksJson))
    }
}

/**
 * Supabase JWKS 엔드포인트(`https://<project-ref>.supabase.co/auth/v1/.well-known/jwks.json`)에서
 * 공개키를 조회하고 메모리에 캐싱하는 Provider.
 *
 * - HTTP 호출은 `withContext(Dispatchers.IO)`에서 수행하여 Ktor 작업 스레드를 블로킹하지 않는다.
 * - 성공 시각(`lastFetchedAt`)과 시도 시각(`lastAttemptAt`)을 분리하여, 조회 실패 시에도
 *   `minRefreshInterval` 동안 재조회를 억제한다.
 * - 가진 키로 답할 수 없는 요청은 진행 중인 조회가 끝날 때까지 기다린다. 조회 전체는 5초로 제한한다.
 */
class HttpJwksProvider(
    private val jwksUri: URI,
    private val clock: Clock = Clock.systemUTC(),
    private val cacheTtl: Duration = Duration.ofMinutes(10),
    private val minRefreshInterval: Duration = Duration.ofSeconds(10),
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build()
) : JwksProvider {

    private val refreshMutex = Mutex()

    @Volatile
    private var cachedKeys: Map<String, JwkKey> = emptyMap()

    @Volatile
    private var lastFetchedAt: Instant = Instant.EPOCH

    @Volatile
    private var lastAttemptAt: Instant = Instant.EPOCH

    override suspend fun resolveKey(kid: String): JwkKey? {
        val now = clock.instant()
        val currentMap = cachedKeys
        val isExpired = lastFetchedAt == Instant.EPOCH || Duration.between(lastFetchedAt, now) >= cacheTtl

        if (!isExpired) {
            currentMap[kid]?.let { return it }
        }

        if (lastAttemptAt != Instant.EPOCH && Duration.between(lastAttemptAt, now) < minRefreshInterval) {
            // 키가 없으면 돌아가지 않는다. 진행 중인 조회가 있으면 아래 잠금에서 그 결과를 기다린다
            currentMap[kid]?.let { return it }
        }

        return refreshMutex.withLock {
            val nowInside = clock.instant()
            val expiredInside = lastFetchedAt == Instant.EPOCH || Duration.between(lastFetchedAt, nowInside) >= cacheTtl
            if (!expiredInside) {
                cachedKeys[kid]?.let { return@withLock it }
            }
            if (lastAttemptAt != Instant.EPOCH && Duration.between(lastAttemptAt, nowInside) < minRefreshInterval) {
                return@withLock cachedKeys[kid]
            }

            lastAttemptAt = nowInside

            try {
                // HttpRequest.timeout은 응답 헤더까지만 잰다. 본문이 멈춰도 끝나게 전체를 제한한다
                val body = withTimeoutOrNull(FETCH_TIMEOUT.toMillis()) {
                    withContext(Dispatchers.IO) {
                        val req = HttpRequest.newBuilder(jwksUri)
                            .timeout(FETCH_TIMEOUT)
                            .header("Accept", "application/json")
                            .GET()
                            .build()
                        val res = httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofString()).await()
                        if (res.statusCode() in 200..299) res.body() else null
                    }
                }
                if (body != null) {
                    val parsed = JwksParser.parseJwks(body).associateBy { it.kid }
                    cachedKeys = parsed
                    lastFetchedAt = nowInside
                    parsed[kid]
                } else {
                    cachedKeys[kid]
                }
            } catch (e: CancellationException) {
                // 첫 조회를 하던 요청이 취소되면 다음 요청이 바로 이어서 조회하게 한다
                if (cachedKeys.isEmpty()) lastAttemptAt = Instant.EPOCH
                throw e
            } catch (_: Exception) {
                cachedKeys[kid]
            }
        }
    }

    private companion object {
        val FETCH_TIMEOUT: Duration = Duration.ofSeconds(5)
    }
}

/**
 * RFC 7517 JWK Set 파서 (ES256 P-256 및 RS256 지원).
 * 개별 키 파싱 오류는 키 단위로 격리(`runCatching`)하여 불량 키 1개가 전체 JWKS를 무효화하지 않도록 한다.
 */
object JwksParser {
    private val urlDecoder = Base64.getUrlDecoder()

    fun parseJwks(jwksJson: String): List<JwkKey> {
        val root = runCatching { Json.parseToJsonElement(jwksJson).jsonObject }.getOrNull()
            ?: return emptyList()
        val keysArray = root["keys"] as? JsonArray ?: return emptyList()
        val result = mutableListOf<JwkKey>()

        for (elem in keysArray) {
            val parsedKey = runCatching {
                val obj = elem as? JsonObject ?: return@runCatching null
                val use = obj["use"]?.jsonPrimitive?.contentOrNull
                if (use != null && use != "sig") return@runCatching null

                val kid = obj["kid"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return@runCatching null
                val kty = obj["kty"]?.jsonPrimitive?.contentOrNull
                    ?: return@runCatching null
                val alg = obj["alg"]?.jsonPrimitive?.contentOrNull

                when (kty) {
                    "EC" -> {
                        val crv = obj["crv"]?.jsonPrimitive?.contentOrNull
                        if (crv != "P-256") return@runCatching null
                        if (alg != null && alg != "ES256") return@runCatching null
                        val xStr = obj["x"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null
                        val yStr = obj["y"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null
                        val pubKey = buildEcP256PublicKey(xStr, yStr)
                        JwkKey(kid = kid, kty = "EC", alg = "ES256", publicKey = pubKey)
                    }
                    "RSA" -> {
                        if (alg != null && alg != "RS256") return@runCatching null
                        val nStr = obj["n"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null
                        val eStr = obj["e"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null
                        val pubKey = buildRsaPublicKey(nStr, eStr)
                        JwkKey(kid = kid, kty = "RSA", alg = "RS256", publicKey = pubKey)
                    }
                    else -> null
                }
            }.getOrNull()

            if (parsedKey != null) {
                result.add(parsedKey)
            }
        }
        return result
    }

    private fun buildEcP256PublicKey(xBase64Url: String, yBase64Url: String): ECPublicKey {
        val xBytes = urlDecoder.decode(xBase64Url)
        val yBytes = urlDecoder.decode(yBase64Url)
        if (xBytes.isEmpty() || yBytes.isEmpty()) {
            throw IllegalArgumentException("Empty EC coordinate")
        }
        val point = ECPoint(BigInteger(1, xBytes), BigInteger(1, yBytes))
        val params = AlgorithmParameters.getInstance("EC").apply {
            init(ECGenParameterSpec("secp256r1"))
        }
        val ecSpec = params.getParameterSpec(ECParameterSpec::class.java)
        val keySpec = ECPublicKeySpec(point, ecSpec)
        return KeyFactory.getInstance("EC").generatePublic(keySpec) as ECPublicKey
    }

    private fun buildRsaPublicKey(nBase64Url: String, eBase64Url: String): RSAPublicKey {
        val nBytes = urlDecoder.decode(nBase64Url)
        val eBytes = urlDecoder.decode(eBase64Url)
        if (nBytes.isEmpty() || eBytes.isEmpty()) {
            throw IllegalArgumentException("Empty RSA modulus or exponent")
        }
        val keySpec = RSAPublicKeySpec(BigInteger(1, nBytes), BigInteger(1, eBytes))
        return KeyFactory.getInstance("RSA").generatePublic(keySpec) as RSAPublicKey
    }
}
