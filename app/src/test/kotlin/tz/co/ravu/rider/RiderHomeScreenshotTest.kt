package tz.co.ravu.rider

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Native comparison at the 393 x 852 design size and at 200% text. */
@RunWith(Parameterized::class)
class RiderHomeScreenshotTest(private val language: String, private val fontScale: Float) {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(
            screenWidth = 1179, screenHeight = 2556, density = Density.XXHIGH,
            xdpi = 480, ydpi = 480, locale = language, fontScale = fontScale,
        ),
        maxPercentDifference = 0.1,
    )

    @Test fun home() {
        paparazzi.snapshot(name = "rider_home_${language}_${fontScale}") {
            RiderApp(ConnectionStatus.Available, onRetry = {}, accountContent = { _, _, _ -> })
        }
    }

    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}_{1}")
        fun states() = listOf(arrayOf<Any>("en", 1f), arrayOf<Any>("sw", 1f), arrayOf<Any>("en", 2f))
    }
}
