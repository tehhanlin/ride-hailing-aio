package sg.tehhanlin.ridecompare.data.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sg.tehhanlin.ridecompare.data.handoff.HandoffPlanner
import sg.tehhanlin.ridecompare.data.handoff.HandoffTarget
import sg.tehhanlin.ridecompare.data.handoff.toProviderApp
import sg.tehhanlin.ridecompare.domain.ProviderCapability
import sg.tehhanlin.ridecompare.domain.ProviderId

class ProviderCatalogTest {

    @Test
    fun `catalog contains exactly the four supported providers in display order`() {
        assertEquals(
            listOf(ProviderId.GRAB, ProviderId.GOJEK, ProviderId.TADA, ProviderId.CDG_ZIG),
            ProviderCatalog.all.map { it.id },
        )
    }

    @Test
    fun `package names match the published Play Store apps`() {
        assertEquals("com.grabtaxi.passenger", ProviderCatalog.GRAB.packageName)
        assertEquals("com.gojek.app", ProviderCatalog.GOJEK.packageName)
        assertEquals("io.mvlchain.tada", ProviderCatalog.TADA.packageName)
        assertEquals("com.codigo.comfort", ProviderCatalog.CDG_ZIG.packageName)
    }

    @Test
    fun `capabilities reflect documented integration status`() {
        assertEquals(ProviderCapability.LIVE_FARE_API, ProviderCatalog.GRAB.capability)
        assertEquals(ProviderCapability.NO_PUBLIC_FARE_API, ProviderCatalog.GOJEK.capability)
        assertEquals(ProviderCapability.PARTNER_API_ONLY, ProviderCatalog.TADA.capability)
        assertEquals(ProviderCapability.NO_PUBLIC_FARE_API, ProviderCatalog.CDG_ZIG.capability)
    }

    @Test
    fun `play store urls point at the right package`() {
        ProviderCatalog.all.forEach { info ->
            assertTrue(info.playStoreUrl.contains(info.packageName))
        }
    }

    @Test
    fun `handoff chooses app when installed and store when missing`() {
        val app = ProviderCatalog.GRAB.toProviderApp()

        assertEquals(HandoffTarget.App::class.java, HandoffPlanner.choose(app, installed = true)::class.java)
        val target = HandoffPlanner.choose(app, installed = false)
        assertTrue(target is HandoffTarget.Store)
        assertEquals("com.grabtaxi.passenger", (target as HandoffTarget.Store).app.packageName)
        assertEquals("market://details?id=com.grabtaxi.passenger", target.app.marketUri)
    }

    @Test
    fun `handoff never switches to a different provider`() {
        ProviderCatalog.all.forEach { info ->
            val app = info.toProviderApp()
            val target = HandoffPlanner.choose(app, installed = false)
            assertEquals(info.id, (target as HandoffTarget.Store).app.id)
        }
    }
}
