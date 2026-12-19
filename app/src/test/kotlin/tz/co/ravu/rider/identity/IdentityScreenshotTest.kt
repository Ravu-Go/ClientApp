package tz.co.ravu.rider.identity

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import tz.co.ravu.rider.R

@RunWith(Parameterized::class)
class IdentityScreenshotTest(private val language: String, private val screen: String) {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1179, screenHeight = 2556, density = Density.XXHIGH,
            xdpi = 480, ydpi = 480, locale = language),
        maxPercentDifference = 0.1,
    )

    @Test fun identity() {
        paparazzi.snapshot(name = "${screen}_$language") {
            when (screen) {
                "signin" -> PhoneContent(IdentityState(phase = IdentityPhase.Phone), 0, onSend = {})
                "register" -> PhoneContent(IdentityState(phase = IdentityPhase.Phone, draft = LoginDraft(registration = true)), 0, onSend = {})
                "verify" -> OtpContent(IdentityState(phase = IdentityPhase.Otp, draft = LoginDraft(phone = "+255712345678"),
                    pending = PendingCode("synthetic", 300000, 60000)), 0, {}, {}, {})
                else -> IdentityPage(R.string.profile_edit) {
                    EditProfileFields(RiderProfile("42", "Example Rider", "+255712345678", null, true, false,
                        language, false, false, false), false, { _, _, _, _ -> }, {})
                }
            }
        }
    }

    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}_{1}")
        fun states() = listOf(arrayOf("en", "signin"), arrayOf("sw", "signin"), arrayOf("en", "register"),
            arrayOf("en", "verify"), arrayOf("sw", "verify"), arrayOf("en", "profile"))
    }
}
