package tz.co.ravu.rider

import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tz.co.ravu.rider.designsystem.RavuColors as C
import tz.co.ravu.rider.designsystem.RavuIcons
import tz.co.ravu.rider.designsystem.RavuTheme
import tz.co.ravu.rider.designsystem.RavuType as T

private object RiderIcons {
    private fun icon(name: String, vararg paths: String) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { path ->
                addPath(pathData = PathParser().parsePathString(path).toNodes(), stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }.build()
    val Pin = icon("pin", "M19 10c0 5-7 11-7 11S5 15 5 10a7 7 0 1 1 14 0Z", "M12 7a3 3 0 1 1 0 6 3 3 0 0 1 0-6Z")
    val Bell = icon("bell", "M18 8a6 6 0 0 0-12 0v6l-2 3h16l-2-3ZM10 21h4")
    val Wallet = icon("wallet", "M20 7H5a2 2 0 0 1 0-4h13v4M3 5v14h18V7M21 11h-6v5h6")
}
private enum class RiderTab(@param:StringRes val label: Int, val icon: ImageVector) {
    Home(R.string.home, RavuIcons.Home), Trips(R.string.trips, RavuIcons.Car),
    Wallet(R.string.wallet, RiderIcons.Wallet), Account(R.string.account, RavuIcons.Account)
}

@Composable
fun RiderApp(connection: ConnectionStatus, onRetry: () -> Unit, accountContent: (@Composable () -> Unit)? = null) {
    RavuTheme {
        var selected by rememberSaveable { mutableStateOf(RiderTab.Home.name) }
        val tab = RiderTab.valueOf(selected)
        var notice by rememberSaveable { mutableStateOf<Int?>(null) }
        val open: (Int) -> Unit = { notice = it }
        Surface(color = C.White, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Header { open(R.string.notifications) }
                    when (tab) {
                        RiderTab.Home -> Home(connection, onRetry, open, accountContent != null)
                        RiderTab.Trips -> TabNotice(R.string.trips, R.string.trips_pending)
                        RiderTab.Wallet -> TabNotice(R.string.wallet, R.string.wallet_pending)
                        RiderTab.Account -> if (accountContent != null) accountContent() else TabNotice(R.string.account, R.string.account_pending)
                    }
                }
                BottomTabs(tab) { selected = it.name }
            }
        }
        notice?.let { feature ->
            AlertDialog(
                onDismissRequest = { notice = null },
                title = { Text(stringResource(feature), style = T.Title) },
                text = { Text(stringResource(R.string.pending), style = T.Supporting) },
                confirmButton = { TextButton(onClick = { notice = null }) { Text(stringResource(R.string.close)) } },
            )
        }
    }
}
@Composable
private fun Header(onNotifications: () -> Unit) {
    val language = LocalConfiguration.current.locales[0].language
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.brand), style = T.ScreenTitle, color = C.Navy, modifier = Modifier.weight(1f))
        Surface(onClick = onNotifications, color = C.Surface, shape = RoundedCornerShape(12.dp)) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(RiderIcons.Bell, stringResource(R.string.notifications), tint = C.Navy, modifier = Modifier.size(24.dp))
            }
        }
        Row(Modifier.background(C.Surface, RoundedCornerShape(16.dp)).selectableGroup()) {
            for ((locale, label) in listOf("en" to R.string.en, "sw" to R.string.sw)) {
                val chosen = if (language == "sw") locale == "sw" else locale == "en"
                Surface(
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .selectable(selected = chosen, role = Role.RadioButton, onClick = {
                            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(locale))
                        }),
                    shape = RoundedCornerShape(14.dp), color = if (chosen) C.Navy else C.Surface,
                ) {
                    Box(Modifier.padding(10.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(label), color = if (chosen) C.White else C.Navy, style = T.Label)
                    }
                }
            }
        }
    }
}

@Composable
private fun Home(connection: ConnectionStatus, onRetry: () -> Unit, open: (Int) -> Unit, signedIn: Boolean) {
    ActionRow(R.string.pickup, RiderIcons.Pin, open, outlined = true)
    DestinationCard { open(R.string.search) }
    ActionRow(R.string.schedule, RavuIcons.Clock, open)
    Section(R.string.saved)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (label in listOf(R.string.home_place, R.string.work, R.string.see_all)) {
            Surface(modifier = Modifier.weight(1f).heightIn(min = 48.dp), onClick = { open(label) },
                shape = RoundedCornerShape(14.dp), color = C.White, border = BorderStroke(1.dp, C.Line)) {
                Box(Modifier.padding(8.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(label), style = T.Label, color = C.Ink, textAlign = TextAlign.Center)
                }
            }
        }
    }
    Section(R.string.explore)
    if (LocalConfiguration.current.fontScale >= 1.5f) {
        ExploreCard(R.string.market, R.string.shops, RiderIcons.Pin, Modifier.fillMaxWidth(), open)
        ExploreCard(R.string.services, R.string.provider, RavuIcons.Document, Modifier.fillMaxWidth(), open)
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ExploreCard(R.string.market, R.string.shops, RiderIcons.Pin, Modifier.weight(1f).fillMaxHeight(), open)
            ExploreCard(R.string.services, R.string.provider, RavuIcons.Document, Modifier.weight(1f).fillMaxHeight(), open)
        }
    }
    ActionRow(R.string.refer, RavuIcons.Person, open, arrow = true)
    FoundationNotice(connection, onRetry, signedIn)
}

@Composable
private fun DestinationCard(onSearch: () -> Unit) {
    Surface(color = C.Navy, shape = RoundedCornerShape(16.dp)) {
        Box(Modifier.fillMaxWidth()) {
            Canvas(Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                listOf(0f to C.PatternDeep, .23f to C.PatternMid, .48f to C.PatternLight).forEach { (shift, color) ->
                    drawPath(Path().apply {
                        moveTo(w * (.10f + shift), h)
                        cubicTo(w * .46f, h * .48f, w * .70f, h * (.05f + shift), w, h * shift)
                        lineTo(w, h * (shift + .18f))
                        cubicTo(w * .74f, h * (.24f + shift), w * .48f, h * .68f, w * (.20f + shift), h)
                        close()
                    }, color.copy(alpha = .48f))
                }
            }
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.title), style = T.Title, color = C.White, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.subtitle), style = T.Supporting, color = C.White)
                Spacer(Modifier.height(4.dp))
                Surface(onClick = onSearch, shape = RoundedCornerShape(14.dp), color = C.White, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(RiderIcons.Pin, null, tint = C.Blue, modifier = Modifier.size(22.dp))
                        Text(stringResource(R.string.search), color = C.Ink, style = T.Label)
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(@StringRes title: Int) {
    Text(stringResource(title), style = T.Section, color = C.Ink, modifier = Modifier.semantics { heading() })
}
@Composable
private fun ActionRow(@StringRes title: Int, icon: ImageVector, open: (Int) -> Unit,
                      outlined: Boolean = false, arrow: Boolean = false) {
    Surface(onClick = { open(title) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        color = if (outlined) C.White else C.Surface, shape = RoundedCornerShape(14.dp),
        border = if (outlined) BorderStroke(1.dp, C.Line) else null) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = C.Blue, modifier = Modifier.size(22.dp))
            Text(stringResource(title), style = T.Label, color = C.Ink, modifier = Modifier.weight(1f))
            if (arrow) Icon(RavuIcons.ArrowRight, null, tint = C.Navy, modifier = Modifier.size(20.dp))
        }
    }
}
@Composable
private fun ExploreCard(@StringRes title: Int, @StringRes description: Int, icon: ImageVector,
                        modifier: Modifier, open: (Int) -> Unit) {
    Surface(onClick = { open(title) }, modifier = modifier.heightIn(min = 112.dp),
        shape = RoundedCornerShape(16.dp), color = C.White, border = BorderStroke(1.dp, C.Line)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.size(36.dp).background(C.Pale, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = C.Blue, modifier = Modifier.size(20.dp))
                }
                Icon(RavuIcons.ArrowRight, null, tint = C.Navy, modifier = Modifier.size(18.dp))
            }
            Text(stringResource(title), style = T.Label, color = C.Ink)
            Text(stringResource(description), style = T.Supporting, color = C.Muted)
        }
    }
}
@Composable
private fun FoundationNotice(connection: ConnectionStatus, onRetry: () -> Unit, signedIn: Boolean) {
    Column(Modifier.fillMaxWidth().background(C.Surface, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Text(stringResource(if (signedIn) R.string.home_next else if (BuildConfig.FLAVOR == "dev") R.string.dev_preview else R.string.preview),
            style = T.Supporting, color = C.Ink)
        when (connection) {
            ConnectionStatus.NotConfigured -> Text(stringResource(R.string.config_missing), style = T.Supporting, color = C.Error)
            ConnectionStatus.Checking -> Text(stringResource(R.string.connecting), style = T.Supporting, color = C.Muted)
            ConnectionStatus.Unavailable -> {
                Text(stringResource(R.string.offline), style = T.Supporting, color = C.Error)
                TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
            ConnectionStatus.Available -> Unit
        }
    }
}
@Composable
private fun TabNotice(@StringRes title: Int, @StringRes message: Int) {
    Section(title)
    Text(stringResource(message), style = T.Body, color = C.Muted)
}
@Composable
private fun BottomTabs(active: RiderTab, change: (RiderTab) -> Unit) {
    val columns = if (LocalConfiguration.current.fontScale >= 1.5f) 2 else 4
    Surface(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp), color = C.White, border = BorderStroke(1.dp, C.Line)) {
        Column(Modifier.selectableGroup().padding(4.dp)) {
            RiderTab.entries.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    row.forEach { tab ->
                        val selected = active == tab
                        Column(
                            Modifier.weight(1f).heightIn(min = 56.dp).selectable(
                                selected = selected, role = Role.Tab, onClick = { change(tab) },
                            ).padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.fillMaxWidth().height(36.dp).background(
                                if (selected) C.Pale else C.White, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                                Icon(tab.icon, null, tint = if (selected) C.Navy else C.Muted, modifier = Modifier.size(22.dp))
                            }
                            Text(stringResource(tab.label),
                                style = (if (selected) T.Label else T.Supporting).copy(fontSize = 14.sp, lineHeight = 20.sp),
                                color = if (selected) C.Navy else C.Muted, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
