package sg.tehhanlin.ridecompare.data.handoff

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/**
 * Launches provider apps through their normal launcher intent.
 *
 * None of Grab, Gojek, TADA or CDG Zig documents a consumer "book this exact trip" deep link,
 * so this class deliberately does not invent URI schemes. The trip is shown to the user before
 * handoff and they confirm it inside the provider app.
 */
class AndroidHandoffGateway(private val context: Context) : HandoffGateway {

    private val packageManager: PackageManager get() = context.packageManager

    override fun isInstalled(app: ProviderApp): Boolean =
        launchIntentFor(app) != null || isPackageInstalled(app.packageName)

    override fun openApp(app: ProviderApp): HandoffOutcome {
        val intent = launchIntentFor(app)
            ?: return HandoffOutcome.Failed(
                "${app.displayName} isn't installed, or it has no launchable screen.",
            )
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return start(intent, app)
    }

    override fun openStore(app: ProviderApp): HandoffOutcome {
        for (intent in storeIntents(app)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (startSafely(intent)) return HandoffOutcome.OpenedStore(app)
        }
        return HandoffOutcome.Failed(
            "Couldn't open the Play Store. Search for ${app.displayName} in the Play Store.",
        )
    }

    /**
     * Some OEM builds return null from getLaunchIntentForPackage even when the app is installed.
     * Fall back to querying the MAIN/LAUNCHER activity directly.
     */
    private fun launchIntentFor(app: ProviderApp): Intent? {
        packageManager.getLaunchIntentForPackage(app.packageName)?.let { return it }
        val query = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(app.packageName)
        val activity = runCatching { packageManager.queryIntentActivities(query, 0) }
            .getOrNull()
            ?.firstOrNull()
            ?: return null
        return Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.packageName, activity.activityInfo.name))
    }

    private fun isPackageInstalled(packageName: String): Boolean = try {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(packageName, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    private fun storeIntents(app: ProviderApp): List<Intent> = listOf(
        Intent(Intent.ACTION_VIEW, Uri.parse(app.marketUri)).setPackage("com.android.vending"),
        Intent(Intent.ACTION_VIEW, Uri.parse(app.marketUri)),
        Intent(Intent.ACTION_VIEW, Uri.parse(app.playStoreUrl)),
    )

    private fun start(intent: Intent, app: ProviderApp): HandoffOutcome =
        if (startSafely(intent)) {
            HandoffOutcome.OpenedApp(app)
        } else {
            HandoffOutcome.Failed("Couldn't open ${app.displayName}. Try its Play Store listing.")
        }

    private fun startSafely(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    } catch (e: IllegalArgumentException) {
        false
    }
}
