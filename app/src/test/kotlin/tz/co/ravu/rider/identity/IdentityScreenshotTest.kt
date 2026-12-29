package tz.co.ravu.rider.identity

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import tz.co.ravu.rider.R
import tz.co.ravu.rider.RiderApp
import tz.co.ravu.rider.ConnectionStatus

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
                "welcome" -> OnboardingContent(0, {}, {})
                "sharing" -> OnboardingContent(1, {}, {})
                "safety" -> OnboardingContent(2, {}, {})
                "signin" -> PhoneContent(IdentityState(phase = IdentityPhase.Phone), 0, onSend = {}, onBack = {})
                "register" -> PhoneContent(IdentityState(phase = IdentityPhase.Phone, draft = LoginDraft(registration = true)), 0, onSend = {}, onBack = {})
                "verify" -> OtpContent(IdentityState(phase = IdentityPhase.Otp, draft = LoginDraft(phone = "+255712345678"),
                    pending = PendingCode("synthetic", 300000, 60000)), 0, {}, {}, {})
                "account" -> RiderApp(ConnectionStatus.Available, {}, initialTab = "Account") { _, _, _ ->
                    AccountOverview(RiderProfile("42", "Example Rider", "+255712345678", null, true, false, language, false, false, false), null, {}, {})
                }
                "error" -> OtpContent(IdentityState(phase = IdentityPhase.Otp, draft = LoginDraft(phone = "+255712345678"), pending = PendingCode("synthetic", 300000, 0), error = IdentityError.Invalid), 0, {}, {}, {})
                else -> IdentityPage(R.string.profile_edit, back = {}) {
                    ProfileForm(RiderProfile("42", "Example Rider", "+255712345678", "rider@example.com", true, false,
                        language, false, false, false), null, false, {}, {}, {}, {})
                }
            }
        }
    }

    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}_{1}")
        fun states() = listOf(arrayOf("en", "signin"), arrayOf("sw", "signin"), arrayOf("en", "register"),
            arrayOf("en", "verify"), arrayOf("sw", "verify"), arrayOf("en", "profile"), arrayOf("en", "account"), arrayOf("sw", "profile"), arrayOf("en", "welcome"), arrayOf("en", "sharing"), arrayOf("en", "safety"), arrayOf("en", "error"))
    }
}
