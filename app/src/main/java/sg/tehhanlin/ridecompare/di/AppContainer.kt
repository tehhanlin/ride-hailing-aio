package sg.tehhanlin.ridecompare.di

import android.content.Context
import sg.tehhanlin.ridecompare.data.geo.AddressGeocoder
import sg.tehhanlin.ridecompare.data.geo.AndroidAddressGeocoder
import sg.tehhanlin.ridecompare.data.geo.AndroidLocationSource
import sg.tehhanlin.ridecompare.data.geo.LocationSource
import sg.tehhanlin.ridecompare.data.handoff.AndroidHandoffGateway
import sg.tehhanlin.ridecompare.data.handoff.HandoffGateway
import sg.tehhanlin.ridecompare.data.providers.CdgZigProvider
import sg.tehhanlin.ridecompare.data.providers.GojekProvider
import sg.tehhanlin.ridecompare.data.providers.TadaProvider
import sg.tehhanlin.ridecompare.data.providers.grab.GrabConfig
import sg.tehhanlin.ridecompare.data.providers.grab.GrabProvider
import sg.tehhanlin.ridecompare.domain.RideProvider

/**
 * Small manual DI container. No service locator framework for an app this size.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val geocoder: AddressGeocoder = AndroidAddressGeocoder(appContext)
    val locationSource: LocationSource = AndroidLocationSource(appContext)
    val handoff: HandoffGateway = AndroidHandoffGateway(appContext)

    val providers: List<RideProvider> = listOf(
        GrabProvider(config = GrabConfig.fromBuildConfig(), geocoder = geocoder),
        GojekProvider(),
        TadaProvider(),
        CdgZigProvider(),
    )
}
