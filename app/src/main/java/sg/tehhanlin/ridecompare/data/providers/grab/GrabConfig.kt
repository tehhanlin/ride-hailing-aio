package sg.tehhanlin.ridecompare.data.providers.grab

import sg.tehhanlin.ridecompare.BuildConfig

/**
 * Configuration for Grab's Public Partner API (PPA).
 *
 * Preferred: [proxyUrl] points at a backend that holds the partner secret. For local development,
 * direct [clientId]/[clientSecret] can be injected at build time from local.properties or
 * environment variables; they are never committed. A completely empty config means "not
 * configured": the app reports Grab as unavailable instead of showing a made-up fare.
 */
data class GrabConfig(
    val clientId: String,
    val clientSecret: String,
    val tokenUrl: String,
    val estimateUrl: String,
    val scope: String = DEFAULT_SCOPE,
    /**
     * Recommended deployment: your own backend proxy that holds the Grab partner secret and
     * forwards documented PPA requests/responses. When set, no credentials ship in the APK.
     */
    val proxyUrl: String = "",
) {
    val usesProxy: Boolean get() = proxyUrl.isNotBlank()

    val isConfigured: Boolean
        get() = usesProxy ||
            (clientId.isNotBlank() && clientSecret.isNotBlank() && tokenUrl.isNotBlank() && estimateUrl.isNotBlank())

    companion object {
        const val DEFAULT_SCOPE = "transport.rides poi-partner poi.get_places"

        /** Documented production hosts (Grab Public Partner API integration guide). */
        const val DEFAULT_TOKEN_URL = "https://partner-api.grab.com/grabid/v1/oauth2/token"
        const val DEFAULT_ESTIMATE_URL = "https://partner-api.grab.com/transport/partner/v1/rides/estimate"

        fun fromBuildConfig(): GrabConfig = GrabConfig(
            clientId = BuildConfig.GRAB_CLIENT_ID,
            clientSecret = BuildConfig.GRAB_CLIENT_SECRET,
            tokenUrl = BuildConfig.GRAB_TOKEN_URL.ifBlank { DEFAULT_TOKEN_URL },
            estimateUrl = BuildConfig.GRAB_ESTIMATE_URL.ifBlank { DEFAULT_ESTIMATE_URL },
            proxyUrl = BuildConfig.GRAB_PROXY_URL,
        )
    }
}
