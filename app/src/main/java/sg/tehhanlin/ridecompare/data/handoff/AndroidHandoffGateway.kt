package sg.tehhanlin.ridecompare.data.handoff

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Launches provider apps through their normal launcher intent.
 *
 * None of Grab, Gojek, TADA or CDG Zig documents a consumer "book this exact trip" deep link,
 * so this class deliberately does not invent URI schemes. The trip is shown to the user before
 * handoff and they confirm it inside the provider app.
 */
class AndroidHandoffGateway(private val context: Context) : HandoffGateway {

    override fun isInstalled(app: ProviderApp): Boolean =
        runCatching { context.packageManager.getLaunchIntentForPackage(app.packageName) != null }
            .getOrDefault(false)

    override fun openApp(app: ProviderApp): HandoffOutcome {
        val intent = runCatching { context.packageManager.getLaunchIntentForPackage(app.packageName) }
            .getOrNull()
            ?: return HandoffOutcome.Failed("${app.displayName} isn't installed.")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return start(intent, app)
    }

    override fun openStore(app: ProviderApp): HandoffOutcome {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse(app.marketUri))
        market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (startSafely(market)) {
            return HandoffOutcome.OpenedStore(app)
        }
        val web = Intent(Intent.ACTION_VIEW, Uri.parse(app.playStoreUrl))
        web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (startSafely(web)) {
            HandoffOutcome.OpenedStore(app)
        } else {
            HandoffOutcome.Failed("Couldn't open the Play Store.")
        }
    }

    private fun start(intent: Intent, app: ProviderApp): HandoffOutcome =
        if (startSafely(intent)) {
            HandoffOutcome.OpenedApp(app)
        } else {
            HandoffOutcome.Failed("Couldn't open ${app.displayName}.")
        }

    private fun startSafely(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}
