package sg.tehhanlin.ridecompare.data.handoff

import sg.tehhanlin.ridecompare.domain.ProviderId
import sg.tehhanlin.ridecompare.domain.ProviderInfo

/** A provider's Android app: what to launch, and where to send the user if it isn't installed. */
data class ProviderApp(
    val id: ProviderId,
    val displayName: String,
    val packageName: String,
    val playStoreUrl: String,
) {
    val marketUri: String get() = "market://details?id=$packageName"
}

fun ProviderInfo.toProviderApp(): ProviderApp = ProviderApp(
    id = id,
    displayName = displayName,
    packageName = packageName,
    playStoreUrl = playStoreUrl,
)

sealed interface HandoffTarget {
    data class App(val app: ProviderApp) : HandoffTarget
    data class Store(val app: ProviderApp) : HandoffTarget
}

/**
 * Pure decision logic for handoff, kept free of Android APIs so it can be unit tested.
 * The app never silently redirects to a different provider: if the chosen app is missing,
 * the user is offered that provider's own store listing.
 */
object HandoffPlanner {
    fun choose(app: ProviderApp, installed: Boolean): HandoffTarget =
        if (installed) HandoffTarget.App(app) else HandoffTarget.Store(app)
}

sealed interface HandoffOutcome {
    data class OpenedApp(val app: ProviderApp) : HandoffOutcome
    data class OpenedStore(val app: ProviderApp) : HandoffOutcome
    data class Failed(val message: String) : HandoffOutcome
}

interface HandoffGateway {
    fun isInstalled(app: ProviderApp): Boolean
    fun openApp(app: ProviderApp): HandoffOutcome
    fun openStore(app: ProviderApp): HandoffOutcome
}
