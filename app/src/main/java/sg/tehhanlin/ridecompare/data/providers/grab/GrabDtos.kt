package sg.tehhanlin.ridecompare.data.providers.grab

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Subset of the documented Grab Public Partner API token response. */
@Serializable
internal data class GrabTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("expires_in") val expiresInSeconds: Long = 3600,
)

@Serializable
internal data class GrabTokenRequest(
    @SerialName("client_id") val clientId: String,
    @SerialName("client_secret") val clientSecret: String,
    @SerialName("grant_type") val grantType: String = "client_credentials",
    val scope: String,
)

/** Subset of the documented "Get Estimates" response used by this app. */
@Serializable
internal data class GrabEstimateResponse(
    @SerialName("estimation_id") val estimationId: String? = null,
    @SerialName("expires_at") val expiresAtEpochSeconds: Long? = null,
    val estimations: List<GrabEstimation> = emptyList(),
    val currency: GrabCurrency? = null,
)

@Serializable
internal data class GrabEstimation(
    val service: GrabService? = null,
    val fare: GrabFare? = null,
)

@Serializable
internal data class GrabService(
    val id: String? = null,
    val name: String? = null,
    val category: String? = null,
    val description: String? = null,
)

@Serializable
internal data class GrabFare(
    @SerialName("low_estimate") val lowEstimate: Double? = null,
    @SerialName("high_estimate") val highEstimate: Double? = null,
    val id: String? = null,
)

@Serializable
internal data class GrabCurrency(
    val code: String = "SGD",
    val symbol: String? = null,
    val exponent: Int = 2,
)

@Serializable
internal data class GrabErrorBody(
    val reason: String? = null,
    val message: String? = null,
    val error: String? = null,
)
