package authkit

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.net.URI
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

/** 명세 §9 V3. 시간은 가짜 시계로만 움직인다. */
class HttpJwksProviderTest {
    private val t = TestTokens
    private val requests = AtomicInteger()
    private val clock = MutableClock()
    private val executor = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    @Volatile private var status = 200
    @Volatile private var body = t.jwks
    @Volatile private var beforeResponse: () -> Unit = {}

    // 캐시 시간과 재조회 간격은 넘기지 않는다. 기본값(J6)을 검사한다
    private lateinit var provider: HttpJwksProvider

    @BeforeTest
    fun start() {
        server.executor = executor
        server.createContext("/jwks") { exchange ->
            requests.incrementAndGet()
            beforeResponse()
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        provider = HttpJwksProvider(URI("http://127.0.0.1:${server.address.port}/jwks"), clock)
    }

    @AfterTest
    fun stop() {
        server.stop(0)
        executor.shutdownNow()
    }

    private fun resolve(kid: String = t.EC_KID) = runBlocking { provider.resolveKey(kid) }

    @Test
    fun `키를 10분 동안 캐시한다`() {
        val start = clock.now
        assertNotNull(resolve())
        clock.now = start.plus(Duration.ofMinutes(10)).minusSeconds(1)
        assertNotNull(resolve())
        assertNotNull(resolve(t.RSA_KID))
        assertEquals(1, requests.get())
        clock.now = start.plus(Duration.ofMinutes(10))
        assertNotNull(resolve())
        assertEquals(2, requests.get())
    }

    @Test
    fun `실패하면 기존 키를 쓰고 10초 동안 다시 조회하지 않는다`() {
        assertNotNull(resolve())
        clock.now = clock.now.plus(Duration.ofMinutes(11))
        status = 500
        assertNotNull(resolve())
        assertEquals(2, requests.get())

        clock.now = clock.now.plusSeconds(9)
        assertNotNull(resolve())
        assertNull(resolve("unknown"))
        assertEquals(2, requests.get())

        clock.now = clock.now.plusSeconds(1)
        status = 200
        assertNotNull(resolve())
        assertEquals(3, requests.get())
    }

    @Test
    fun `모르는 kid는 캐시가 유효해도 다시 조회해 새 키를 찾는다`() {
        body = """{"keys":[${t.rsaJwk}]}"""
        assertNotNull(resolve(t.RSA_KID))
        body = t.jwks
        assertNull(resolve(), "10초 안에는 다시 조회하지 않는다")
        clock.now = clock.now.plusSeconds(10)
        assertNotNull(resolve())
        assertEquals(2, requests.get())
    }

    @Test
    fun `불량 키 하나가 나머지 키를 막지 않는다`() {
        val bad = listOf(
            """{"kty":"EC","crv":"P-256","kid":"bad-point","x":"***","y":"AA"}""",
            """{"kty":"EC","crv":"P-384","kid":"bad-curve","x":"AA","y":"AA"}""",
            """{"kty":"RSA","kid":"bad-rsa","n":[],"e":"AQAB"}""",
            """{"kty":"oct","kid":"bad-oct","k":"AA"}""",
            t.ecJwk.replace("\"sig\"", "\"enc\"").replace(t.EC_KID, "bad-use"),
            "42"
        )
        body = """{"keys":[${(bad + t.ecJwk).joinToString(",")}]}"""
        assertNotNull(resolve())
        assertEquals(listOf(t.EC_KID), JwksParser.parseJwks(body).map { it.kid })
        assertEquals(emptyList(), JwksParser.parseJwks("not json"))
    }

    @Test
    fun `만료 뒤 동시 요청 20개는 한 번만 조회하고 모두 키를 받는다`() = runBlocking {
        assertNotNull(provider.resolveKey(t.EC_KID))
        clock.now = clock.now.plus(Duration.ofMinutes(11))
        val arrived = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        beforeResponse = {
            arrived.complete(Unit)
            release.await(5, TimeUnit.SECONDS)
        }
        val first = async(Dispatchers.IO) { provider.resolveKey(t.EC_KID) }
        arrived.await()
        // 조회가 진행 중인 동안에는 기존 키로 답한다
        val others = List(19) { async(Dispatchers.IO) { provider.resolveKey(t.EC_KID) } }.awaitAll()
        release.countDown()
        assertTrue((others + first.await()).all { it != null })
        assertEquals(2, requests.get())
    }
}
