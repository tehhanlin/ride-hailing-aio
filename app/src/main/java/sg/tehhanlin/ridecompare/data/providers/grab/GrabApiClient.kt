package sg.tehhanlin.ridecompare.data.providers.grab

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import sg.tehhanlin.ridecompare.domain.FareQuote
import sg.tehhanlin.ridecompare.domain.GeoPoint
import sg.tehhanlin.ridecompare.domain.Money
import sg.tehhanlin.ridecompare.domain.ProviderId
import sg.tehhanlin.ridecompare.domain.QuoteSource
import java.io.IOException
import java.math.BigDecimal
import java.util.Locale
import java.util.concurrent.TimeUnit

class GrabApiException(
    val userMessage: String,
    val retryable: Boolean,
    cause: Throwable? = null,
) : Exception(userMessage, cause)

data class GrabEstimate(
    val quotes: List<FareQuote>,
    val estimationId: String?,
)

/**
 * Minimal client for Grab's documented Public Partner API:
 * - POST /grabid/v1/oauth2/token (client_credentials)
 * - POST /transport/partner/v1/rides/estimate
 *
 * Only the documented production hosts are used, and every failure is mapped to a human-readable
 * reason. No credentials or tokens are ever logged.
 */
class GrabApiClient(
    private val config: GrabConfig,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val json: Json = defaultJson(),
    private val nowEpochSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    private val tokenMutex = Mutex()

    @Volatile
    private var cachedToken: CachedToken? = null

    suspend fun estimate(pickup: GeoPoint, dropoff: GeoPoint): GrabEstimate = withContext(ioDispatcher) {
        if (!config.isConfigured) {
            throw GrabApiException(
                "Grab fares need an approved partner account or a configured fare proxy.",
                retryable = false,
            )
        }
        val body = if (config.usesProxy) {
            executeProxy(pickup, dropoff)
        } else {
            try {
                executeEstimate(accessToken(forceRefresh = false), pickup, dropoff)
            } catch (refresh: UnauthorizedException) {
                // Token may have been revoked before its stated expiry: refresh once, then give up.
                try {
                    executeEstimate(accessToken(forceRefresh = true), pickup, dropoff)
                } catch (stillUnauthorized: UnauthorizedException) {
                    throw GrabApiException("Grab rejected the partner credentials.", retryable = false)
                }
            }
        }
        parseEstimate(body)
    }

    private suspend fun accessToken(forceRefresh: Boolean): String = tokenMutex.withLock {
        val now = nowEpochSeconds()
        val cached = cachedToken
        if (!forceRefresh && cached != null && cached.expiresAtEpochSeconds > now) {
            return cached.value
        }
        val responseBody = try {
            execute(
                request = Request.Builder()
                    .url(config.tokenUrl)
                    .post(
                        json.encodeToString(
                            GrabTokenRequest(
                                clientId = config.clientId,
                                clientSecret = config.clientSecret,
                                scope = config.scope,
                            ),
                        ).toRequestBody(JSON_MEDIA_TYPE),
                    )
                    .build(),
                tokenRequest = true,
            )
        } catch (e: IOException) {
            throw GrabApiException("Couldn't reach Grab. Check your connection and try again.", true, e)
        }

        val token = try {
            json.decodeFromString<GrabTokenResponse>(responseBody)
        } catch (e: SerializationException) {
            throw GrabApiException("Grab returned an unexpected token response.", true, e)
        }
        val ttlSeconds = (token.expiresInSeconds - TOKEN_EXPIRY_SKEW_SECONDS).coerceAtLeast(30)
        cachedToken = CachedToken(token.accessToken, now + ttlSeconds)
        token.accessToken
    }

    private fun estimatePayload(pickup: GeoPoint, dropoff: GeoPoint): String = """
        {"icon_size":"xxhdpi","itineraries":[
          ${coordinatesJson(pickup)},
          ${coordinatesJson(dropoff)}
        ]}
    """.trimIndent()

    private fun executeEstimate(token: String, pickup: GeoPoint, dropoff: GeoPoint): String {
        val request = Request.Builder()
            .url(config.estimateUrl)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .post(estimatePayload(pickup, dropoff).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            execute(request, refreshableAuth = true)
        } catch (e: IOException) {
            throw GrabApiException("Couldn't reach Grab. Check your connection and try again.", true, e)
        }
    }

    /**
     * Pass-through proxy: the backend injects Grab auth and returns the documented response shape,
     * so the partner secret never ships in the APK. Contract is documented in docs/PROVIDERS.md.
     */
    private fun executeProxy(pickup: GeoPoint, dropoff: GeoPoint): String {
        val request = Request.Builder()
            .url(config.proxyUrl)
            .header("Accept", "application/json")
            .post(estimatePayload(pickup, dropoff).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            execute(request, viaProxy = true)
        } catch (e: IOException) {
            throw GrabApiException("Couldn't reach the fare proxy. Check your connection and try again.", true, e)
        }
    }

    private fun execute(
        request: Request,
        refreshableAuth: Boolean = false,
        viaProxy: Boolean = false,
        tokenRequest: Boolean = false,
    ): String {
        val response = httpClient.newCall(request).execute()
        response.use { result ->
            val body = result.body?.string().orEmpty()
            if (result.code == 401 && refreshableAuth) throw UnauthorizedException()
            if (!result.isSuccessful) throw httpError(result.code, body, viaProxy, tokenRequest)
            return body
        }
    }

    private fun parseEstimate(body: String): GrabEstimate {
        val dto = try {
            json.decodeFromString<GrabEstimateResponse>(body)
        } catch (e: SerializationException) {
            throw GrabApiException("Grab returned an unexpected response.", true, e)
        }
        val currencyCode = dto.currency?.code?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT) ?: "SGD"
        val exponent = dto.currency?.exponent?.takeIf { it in 0..3 } ?: 2
        val fetchedAt = nowEpochSeconds()

        val quotes = dto.estimations.mapNotNull { estimation ->
            val low = estimation.fare?.lowEstimate ?: return@mapNotNull null
            val high = estimation.fare?.highEstimate ?: low
            if (low <= 0.0 || high < low) return@mapNotNull null
            FareQuote(
                provider = ProviderId.GRAB,
                serviceName = estimation.service?.name?.takeIf { it.isNotBlank() } ?: "Grab",
                minFare = Money(low.toAmount(exponent), currencyCode),
                maxFare = Money(high.toAmount(exponent), currencyCode),
                fetchedAtEpochSeconds = fetchedAt,
                expiresAtEpochSeconds = dto.expiresAtEpochSeconds,
                includesAllFees = null,
                source = QuoteSource.LIVE_API,
            )
        }
        return GrabEstimate(quotes = quotes, estimationId = dto.estimationId)
    }

    private fun httpError(
        code: Int,
        body: String,
        viaProxy: Boolean = false,
        tokenRequest: Boolean = false,
    ): GrabApiException {
        val detail = runCatching { json.decodeFromString<GrabErrorBody>(body) }.getOrNull()
            ?.let { it.message ?: it.reason ?: it.error }
            ?.takeIf { it.isNotBlank() }
            ?.take(MAX_ERROR_DETAIL_CHARS)
        val base = when {
            viaProxy -> when (code) {
                401, 403 -> "The fare proxy rejected the request. Check its configuration."
                429 -> "The fare proxy is rate-limiting requests. Try again in a moment."
                in 500..599 -> "The fare proxy had a temporary problem. Try again."
                else -> "The fare proxy returned an error ($code)."
            }
            tokenRequest -> when (code) {
                in 400..403 -> "Grab rejected the token request. Check the client ID, secret and scope."
                429 -> "Grab is rate-limiting token requests. Try again in a moment."
                in 500..599 -> "Grab had a temporary problem issuing a token. Try again."
                else -> "Grab returned an error ($code) while requesting a token."
            }
            else -> when (code) {
                400 -> "Grab couldn't estimate this route. Check the pickup and destination."
                401 -> "Grab rejected the partner credentials."
                403 -> "Grab rejected the request as forbidden. Check this account's partner approvals."
                404 -> "Grab has no estimate for this route."
                429 -> "Grab is rate-limiting requests. Try again in a moment."
                in 500..599 -> "Grab had a temporary problem. Try again."
                else -> "Grab returned an error ($code)."
            }
        }
        return GrabApiException(
            userMessage = if (detail == null) base else "$base $detail",
            retryable = code == 429 || code >= 500,
        )
    }

    private fun coordinatesJson(point: GeoPoint): String =
        """{"coordinates":{"latitude":${point.latitude.sixDecimals()},"longitude":${point.longitude.sixDecimals()}}}"""

    private fun Double.toAmount(exponent: Int): BigDecimal =
        BigDecimal.valueOf(this).movePointLeft(exponent).stripTrailingZeros()

    private fun Double.sixDecimals(): String = String.format(Locale.US, "%.6f", this)

    private data class CachedToken(val value: String, val expiresAtEpochSeconds: Long)

    private class UnauthorizedException : Exception()

    companion object {
        private const val MAX_ERROR_DETAIL_CHARS = 140
        private const val TOKEN_EXPIRY_SKEW_SECONDS = 60L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
