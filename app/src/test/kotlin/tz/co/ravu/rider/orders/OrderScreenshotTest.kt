package tz.co.ravu.rider.orders

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import tz.co.ravu.rider.R
import tz.co.ravu.rider.booking.PlacePoint
import tz.co.ravu.rider.identity.IdentityPage
import java.time.Instant

@RunWith(Parameterized::class)
class OrderScreenshotTest(private val width: Int, private val height: Int, private val language: String, private val scale: Float) {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = width * 3, screenHeight = height * 3, density = Density.XXHIGH, xdpi = 480, ydpi = 480, locale = language, fontScale = scale), maxPercentDifference = 0.1)
    private val lines = listOf(OrderLine("Pilau", 2, 12000), OrderLine("Mango juice", 1, 3000))

    @Test fun menu() = paparazzi.snapshot(name = "menu") {
        IdentityPage(R.string.order_start, {}) {
            MenuContent(listOf(MenuItem("1", "Pilau", "meals", 6000, Benefit("5", "Offer", 600)), MenuItem("2", "Chicken and chips", "meals", 9000), MenuItem("3", "Mango juice", "drinks", 3000)), mapOf("1" to 2, "3" to 1), true, { _, _ -> }) {}
        }
    }
    @Test fun checkout() = paparazzi.snapshot(name = "checkout") {
        IdentityPage(R.string.order_checkout, {}) {
            CheckoutContent(BasketQuote("5", "Member lunch offer", lines, 15000, 1200, 13800, DeliveryQuote(3000)), true, PlacePoint("Mikocheni B, Dar es Salaam", -6.76, 39.24), "Blue gate, second floor", "", true, {}, {}, {}, {}, {}) {}
        }
    }
    @Test fun onItsWay() = paparazzi.snapshot(name = "on_its_way") {
        IdentityPage(R.string.order_title, {}) {
            OrderContent(PartnerOrder("ORD-AB12CD34", "Example Cafe", "Mikocheni", "out_for_delivery", true, "Blue gate, second floor · Mikocheni B", "4821", null, lines, 1200, 13800, Instant.parse("2026-12-29T10:00:00Z"), 3000,
                OrderDelivery("out", OrderDriver("Juma Ally Mwakasege", "+255700000002", "Boxer BM150, MC123ABC"), PlacePoint("driver", -6.77, 39.25), PlacePoint("dropoff", -6.76, 39.24), 16800)), liveMap = false)
        }
    }
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}x{1}_{2}_{3}")
        fun cases() = listOf(arrayOf<Any>(393, 1100, "en", 1f), arrayOf<Any>(360, 1100, "sw", 1f), arrayOf<Any>(430, 1700, "en", 2f))
    }
}
