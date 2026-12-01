package sg.tehhanlin.ridecompare

import android.app.Application
import sg.tehhanlin.ridecompare.di.AppContainer

class RideCompareApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
