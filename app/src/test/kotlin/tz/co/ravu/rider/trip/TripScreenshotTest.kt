package tz.co.ravu.rider.trip

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test
import tz.co.ravu.rider.booking.PlacePoint
import tz.co.ravu.rider.designsystem.RavuTheme

class TripScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1179,
        screenHeight = 2556, density = Density.XXHIGH, xdpi = 480, ydpi = 480, locale = "en"), maxPercentDifference = 0.1)
    private val start = PlacePoint("Mlimani City", -6.77, 39.23)
    private val end = PlacePoint("Posta", -6.81, 39.28)
    private val trip = ActiveTrip("9", "accepted", 1, 2, "7", "Example driver", "+255700000001", "T 842 DXY", "Navy SUV", "share", start, end, listOf(start, end), "2741", 240, 800, 12400, 1560)

    @Test fun arrival() = paparazzi.snapshot(name = "arrival") { RavuTheme {
        RidePanel(trip, false, false, null, false, {}, {}, {}, {}, {}, {}, {}, {}, {}, liveMap = false)
    } }
    @Test fun inProgress() = paparazzi.snapshot(name = "live_trip") { RavuTheme {
        RidePanel(trip.copy(status = "in_progress", pickupCode = null, etaSeconds = 1080), false, false, null, false, {}, {}, {}, {}, {}, {}, {}, {}, {}, liveMap = false)
    } }
}
