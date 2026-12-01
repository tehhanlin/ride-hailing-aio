package sg.tehhanlin.ridecompare.data.providers.grab

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import sg.tehhanlin.ridecompare.domain.GeoPoint
import java.math.BigDecimal

class GrabApiClientTest {

    private lateinit var server: MockWebServer
    private val now = 1_700_000_000L

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `parses documented estimate response into SGD quotes`() = runTest {
        server.enqueue(tokenResponse())
        server.enqueue(MockResponse().setBody(estimateResponse()))

        val estimate = client().estimate(
            GeoPoint(1.3521, 103.8198),
            GeoPoint(1.3644, 103.9915),
        )

        assertEquals("est-1", estimate.estimationId)
        assertEquals(1, estimate.quotes.size)
        val quote = estimate.quotes.single()
        assertEquals("GrabCar", quote.serviceName)
        assertEquals(0, quote.minFare.amount.compareTo(BigDecimal("12.25")))
        assertEquals(0, quote.maxFare.amount.compareTo(BigDecimal("14.50")))
        assertEquals("SGD", quote.minFare.currencyCode)
        assertEquals("S$12.25 – S$14.50", quote.priceLabel())
        assertEquals(now + 1_800, quote.expiresAtEpochSeconds)

        val tokenRequest = server.takeRequest()
        assertEquals("/grabid/v1/oauth2/token", tokenRequest.path)
        val tokenBody = tokenRequest.body.readUtf8()
        assertTrue(tokenBody.contains("\"grant_type\":\"client_credentials\""))
        assertTrue(tokenBody.contains("\"scope\":\"transport.rides poi-partner poi.get_places\""))

        val estimateRequest = server.takeRequest()
        assertEquals("Bearer test-token", estimateRequest.getHeader("Authorization"))
        val body = estimateRequest.body.readUtf8()
        assertTrue(body.contains("\"latitude\":1.352100"))
        assertTrue(body.contains("\"longitude\":103.819800"))
        assertTrue(body.contains("\"latitude\":1.364400"))
    }

    @Test
    fun `reuses cached partner token across estimates`() = runTest {
        server.enqueue(tokenResponse())
        server.enqueue(MockResponse().setBody(estimateResponse()))
        server.enqueue(MockResponse().setBody(estimateResponse()))

        val api = client()
        api.estimate(GeoPoint(1.35, 103.82), GeoPoint(1.36, 103.99))
        api.estimate(GeoPoint(1.35, 103.82), GeoPoint(1.36, 103.99))

        assertEquals(3, server.requestCount)
    }

    @Test
    fun `refreshes token once when estimate returns 401`() = runTest {
        server.enqueue(tokenResponse())
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"reason":"unauthorized"}"""))
        server.enqueue(tokenResponse())
        server.enqueue(MockResponse().setBody(estimateResponse()))

        val estimate = client().estimate(GeoPoint(1.35, 103.82), GeoPoint(1.36, 103.99))

        assertEquals(1, estimate.quotes.size)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `403 maps to a non retryable partner approval error`() = runTest {
        server.enqueue(tokenResponse())
        server.enqueue(
            MockResponse().setResponseCode(403).setBody("""{"message":"partner not approved"}"""),
        )

        val error = runCatching {
            client().estimate(GeoPoint(1.35, 103.82), GeoPoint(1.36, 103.99))
        }.exceptionOrNull()

        assertTrue(error is GrabApiException)
        error as GrabApiException
        assertFalse(error.retryable)
        assertTrue(error.userMessage.contains("partner", ignoreCase = true))
    }

    @Test
    fun `429 is retryable`() = runTest {
        server.enqueue(tokenResponse())
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"message":"slow down"}"""))

        val error = runCatching {
            client().estimate(GeoPoint(1.35, 103.82), GeoPoint(1.36, 103.99))
        }.exceptionOrNull() as GrabApiException

        assertTrue(error.retryable)
    }

    @Test
    fun `malformed estimate body becomes a retryable API error`() = runTest {
        server.enqueue(tokenResponse())
        server.enqueue(MockResponse().setBody("this is not json"))

        val error = runCatching {
            client().estimate(GeoPoint(1.35, 103.82), GeoPoint(1.36, 103.99))
        }.exceptionOrNull() as GrabApiException

        assertTrue(error.retryable)
        assertTrue(error.userMessage.contains("unexpected", ignoreCase = true))
    }

    @Test
    fun `missing credentials fail without any network call`() = runTest {
        val unconfigured = GrabApiClient(
            config = GrabConfig("", "", "", ""),
            httpClient = OkHttpClient(),
            json = GrabApiClient.defaultJson(),
            nowEpochSeconds = { now },
        )

        val error = runCatching {
            unconfigured.estimate(GeoPoint(1.35, 103.82), GeoPoint(1.36, 103.99))
        }.exceptionOrNull() as GrabApiException

        assertFalse(error.retryable)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `empty estimations is not an error`() = runTest {
        server.enqueue(tokenResponse())
        server.enqueue(
            MockResponse().setBody("""{"estimations":[],"currency":{"code":"SGD","exponent":2}}"""),
        )

        val estimate = client().estimate(GeoPoint(1.35, 103.82), GeoPoint(1.36, 103.99))

        assertTrue(estimate.quotes.isEmpty())
    }

    @Test
    fun `proxy mode calls the proxy and never requests a partner token`() = runTest {
        server.enqueue(MockResponse().setBody(estimateResponse()))
        val proxyConfig = GrabConfig(
            clientId = "",
            clientSecret = "",
            tokenUrl = "",
            estimateUrl = "",
            proxyUrl = server.url("/fare/estimate").toString(),
        )

        val estimate = client(proxyConfig).estimate(
            GeoPoint(1.3521, 103.8198),
            GeoPoint(1.3644, 103.9915),
        )

        assertEquals(1, estimate.quotes.size)
        assertEquals(1, server.requestCount)
        val request = server.takeRequest()
        assertEquals("/fare/estimate", request.path)
        assertNull(request.getHeader("Authorization"))
        assertTrue(request.body.readUtf8().contains("1.352100"))
    }

    @Test
    fun `proxy 401 is reported as a proxy configuration failure`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"bad proxy key"}"""))
        val proxyConfig = GrabConfig(
            clientId = "",
            clientSecret = "",
            tokenUrl = "",
            estimateUrl = "",
            proxyUrl = server.url("/fare/estimate").toString(),
        )

        val error = runCatching {
            client(proxyConfig).estimate(GeoPoint(1.35, 103.82), GeoPoint(1.36, 103.99))
        }.exceptionOrNull()

        assertTrue(error is GrabApiException)
        error as GrabApiException
        assertFalse(error.retryable)
        assertTrue(error.userMessage.contains("fare proxy", ignoreCase = true))
    }

    @Test
    fun `invalid fare bounds are dropped`() = runTest {
        server.enqueue(tokenResponse())
        server.enqueue(
            MockResponse().setBody(
                """
                {"currency":{"code":"SGD","exponent":2},"estimations":[
                  {"service":{"name":"Zero"},"fare":{"low_estimate":0,"high_estimate":0}},
                  {"service":{"name":"Inverted"},"fare":{"low_estimate":900,"high_estimate":100}}
                ]}
                """.trimIndent(),
            ),
        )

        val estimate = client().estimate(GeoPoint(1.35, 103.82), GeoPoint(1.36, 103.99))

        assertTrue(estimate.quotes.isEmpty())
    }

    private fun client(config: GrabConfig = directConfig()): GrabApiClient = GrabApiClient(
        config = config,
        httpClient = OkHttpClient(),
        json = GrabApiClient.defaultJson(),
        nowEpochSeconds = { now },
    )

    private fun directConfig(): GrabConfig = GrabConfig(
        clientId = "test-client",
        clientSecret = "test-secret",
        tokenUrl = server.url("/grabid/v1/oauth2/token").toString(),
        estimateUrl = server.url("/transport/partner/v1/rides/estimate").toString(),
    )

    private fun tokenResponse(): MockResponse = MockResponse().setBody(
        """{"access_token":"test-token","token_type":"Bearer","expires_in":3600}""",
    )

    private fun estimateResponse(): String = """
        {
          "estimation_id": "est-1",
          "expires_at": ${now + 1_800},
          "currency": {"code": "SGD", "symbol": "S$", "exponent": 2},
          "estimations": [
            {
              "service": {"id": "1", "name": "GrabCar", "capacity": "4"},
              "fare": {"low_estimate": 1225, "high_estimate": 1450}
            }
          ]
        }
    """.trimIndent()
}
