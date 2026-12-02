package sg.tehhanlin.ridecompare

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import sg.tehhanlin.ridecompare.ui.compare.CompareRoute
import sg.tehhanlin.ridecompare.ui.compare.CompareViewModel
import sg.tehhanlin.ridecompare.ui.theme.RideCompareTheme

class MainActivity : ComponentActivity() {

    private val container by lazy { (application as RideCompareApplication).container }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RideCompareTheme {
                val viewModel: CompareViewModel = viewModel(
                    factory = CompareViewModel.factory(
                        providers = container.providers,
                        handoff = container.handoff,
                        locationSource = container.locationSource,
                        geocoder = container.geocoder,
                    ),
                )
                CompareRoute(viewModel)
            }
        }
    }
}
