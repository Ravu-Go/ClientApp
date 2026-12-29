package tz.co.ravu.rider.identity

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tz.co.ravu.rider.R
import tz.co.ravu.rider.designsystem.RavuColors as C
import tz.co.ravu.rider.designsystem.RavuType as T
import tz.co.ravu.rider.designsystem.RavuIcons
import tz.co.ravu.rider.designsystem.RavuTheme

private data class WelcomeCopy(val badge: Int, val heading: Int, val accent: Int, val body: Int, val title: Int, val detail: Int)

private val onboardingPages = listOf(
    WelcomeCopy(R.string.onboard_welcome, R.string.onboard_further, R.string.onboard_together, R.string.onboard_welcome_body,
        R.string.onboard_city, R.string.onboard_city_body),
    WelcomeCopy(R.string.onboard_share, R.string.onboard_share_heading, R.string.onboard_keep, R.string.onboard_share_body,
        R.string.onboard_better, R.string.onboard_better_body),
    WelcomeCopy(R.string.onboard_safety, R.string.onboard_feel_safe, R.string.onboard_every_mile, R.string.onboard_safety_body,
        R.string.onboard_confidence, R.string.onboard_confidence_body),
)

/** Three original onboarding frames (14:506, 14:1107, 14:1155). */
@Composable
internal fun OnboardingContent(page: Int, onNext: () -> Unit, onSignIn: () -> Unit) {
    val copy = onboardingPages[page]
    RavuTheme {
        Surface(color = C.White, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Box(Modifier.fillMaxWidth().heightIn(min = 389.dp).background(C.Navy)) {
                    Image(painterResource(R.drawable.onboarding_mountain), null, contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(C.Navy.copy(alpha = .15f), C.Navy.copy(alpha = .35f)))))
                    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 24.dp, vertical = 20.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.SpaceBetween) {
                            Image(painterResource(R.drawable.ravu_logo_white), stringResource(R.string.brand), contentScale = ContentScale.Fit,
                                modifier = Modifier.width(72.dp).height(78.dp))
                            Surface(color = Color.White.copy(alpha = .12f), shape = RoundedCornerShape(18.dp)) {
                                Text(stringResource(copy.badge), color = C.White, style = T.Tag.copy(fontSize = 11.sp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                            }
                        }
                        Spacer(Modifier.height(34.dp))
                        Text(stringResource(copy.heading), color = C.White, style = T.Heading.copy(fontSize = 38.sp, lineHeight = 46.sp))
                        Text(stringResource(copy.accent), color = C.Sky, style = T.Heading.copy(fontSize = 38.sp, lineHeight = 46.sp))
                        Spacer(Modifier.height(16.dp))
                        Text(stringResource(copy.body), color = C.White, style = T.Supporting.copy(fontSize = 14.sp, lineHeight = 24.sp))
                        Spacer(Modifier.height(20.dp))
                    }
                }
                Surface(color = C.White, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), modifier = Modifier.fillMaxWidth().offset(y = (-24).dp)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp).navigationBarsPadding()) {
                        when (page) {
                            0 -> Image(painterResource(R.drawable.ravu_vehicle), null, modifier = Modifier.fillMaxWidth().height(224.dp), contentScale = ContentScale.Fit)
                            1 -> Image(painterResource(R.drawable.onboarding_sharing), null,
                                modifier = Modifier.fillMaxWidth().height(224.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                            else -> SafetyIllustration()
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(copy.title), style = T.Title.copy(fontSize = 24.sp, lineHeight = 30.sp), color = C.Ink)
                        Spacer(Modifier.height(10.dp))
                        Text(stringResource(copy.detail), style = T.Supporting.copy(fontSize = 14.sp, lineHeight = 20.sp), color = C.Muted)
                        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                            repeat(3) { index -> Box(Modifier.size(7.dp).background(if (index == page) C.Navy else C.Line, CircleShape)) }
                        }
                        IdentityButton(if (page == 2) R.string.onboard_get_started else R.string.onboard_next, onClick = onNext)
                        if (page == 2) TextButton(onClick = onSignIn, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text(stringResource(R.string.onboard_existing), color = C.Ink, style = T.Supporting.copy(fontSize = 13.sp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SafetyIllustration() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(color = C.Surface, shape = RoundedCornerShape(16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 84.dp).padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Image(painterResource(R.drawable.onboarding_portrait), null, modifier = Modifier.size(53.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.onboard_driver), style = T.Label.copy(fontSize = 14.sp, lineHeight = 18.sp), color = C.Ink)
                    Text(stringResource(R.string.onboard_driver_info), style = T.Supporting.copy(fontSize = 10.sp, lineHeight = 14.sp), color = C.Muted)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(119.dp).clip(RoundedCornerShape(16.dp))) {
            Image(painterResource(R.drawable.onboarding_map), null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
            Surface(Modifier.align(Alignment.TopStart).padding(14.dp), color = C.Navy, shape = RoundedCornerShape(10.dp)) {
                Text(stringResource(R.string.onboard_trip_view), color = C.White, style = T.Label.copy(fontSize = 12.sp),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp))
            }
            Surface(Modifier.align(Alignment.BottomEnd).padding(14.dp), color = C.Error, shape = RoundedCornerShape(20.dp)) {
                Text("SOS", color = C.White, style = T.Label.copy(fontSize = 14.sp), modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp))
            }
        }
    }
}
