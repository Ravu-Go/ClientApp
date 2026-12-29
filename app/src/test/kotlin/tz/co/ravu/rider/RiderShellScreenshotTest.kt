package tz.co.ravu.rider

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test

class RiderShellScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1179, screenHeight = 2556,
            density = Density.XXHIGH, xdpi = 480, ydpi = 480, locale = "en"),
        maxPercentDifference = 0.1,
    )

    @Test fun offline() = paparazzi.snapshot(name = "offline") {
        RiderApp(ConnectionStatus.Unavailable, {}, accountContent = { _, _, _ -> })
    }

    @Test fun wallet() = paparazzi.snapshot(name = "wallet") {
        RiderApp(ConnectionStatus.Available, {}, initialTab = "Wallet", accountContent = { _, _, _ -> })
    }

    @Test fun trips() = paparazzi.snapshot(name = "trips") {
        RiderApp(ConnectionStatus.Available, {}, initialTab = "Trips", accountContent = { _, _, _ -> })
    }
}
