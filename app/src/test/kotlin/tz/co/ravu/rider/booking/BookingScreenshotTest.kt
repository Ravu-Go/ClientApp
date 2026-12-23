package tz.co.ravu.rider.booking

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test
import tz.co.ravu.rider.R
import tz.co.ravu.rider.identity.IdentityPage
import java.time.Instant

class BookingScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(
        screenWidth = 1179, screenHeight = 2556, density = Density.XXHIGH, xdpi = 480, ydpi = 480, locale = "en"),
        maxPercentDifference = 0.1)

    private val pickup = PlacePoint("Example pickup, Dar es Salaam", -6.81, 39.24)
    private val destination = PlacePoint("Example destination, Dar es Salaam", -6.79, 39.28)
    private val now = Instant.parse("2026-12-19T10:00:00Z")
    private val share = RideProduct("share", "car", 4, 2, 2, 480, 1000)

    @Test fun destination() = paparazzi.snapshot(name = "destination") {
        IdentityPage(R.string.booking_plan, {}) {
            val area = OperatingArea("1", "dar", "Dar es Salaam", "Dar es Salaam")
            DestinationContent(pickup, destination, 1, null, listOf(area), area,
                listOf(SavedPlace("1", "Example home", pickup), SavedPlace("2", "Example work", destination)),
                "en", false, {}, {}, {}, {}, {}, {}, {}, {})
        }
    }

    @Test fun productChoices() = paparazzi.snapshot(name = "products") {
        IdentityPage(R.string.booking_choose, {}) {
            val shared = share.copy(id = "share")
            val go = share.copy(code = "go", id = "go", maxCoRiders = 0, maxDetourSeconds = 0)
            val xl = go.copy(code = "xl", id = "xl")
            val previews = mapOf(
                "share" to VehicleFare("s", 4500, 12400, 1560, now.plusSeconds(300), true, "share", geometry = listOf(pickup, destination)),
                "go" to VehicleFare("g", 6500, 12400, 1560, now.plusSeconds(300), true, "go"),
                "xl" to VehicleFare("x", 9500, 12400, 1560, now.plusSeconds(300), true, "xl"),
            )
            RideChoicesContent(pickup, destination, listOf(shared, go, xl), shared, 1, false, {}, {}, previews = previews, clock = { now })
        }
    }

    @Test fun estimate() = paparazzi.snapshot(name = "estimate") {
        IdentityPage(R.string.booking_review, {}) {
            ReviewFare(share, pickup, destination, VehicleFare("fixture", 4500, 4500, 600, now.plusSeconds(300), true), 1, null, { now })
        }
    }

    @Test fun schedule() = paparazzi.snapshot(name = "schedule") {
        IdentityPage(R.string.schedule, {}) {
            ScheduleForm(now.plusSeconds(3600), { now }, {})
        }
    }
}
