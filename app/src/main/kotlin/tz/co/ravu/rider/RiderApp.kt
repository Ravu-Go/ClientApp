package tz.co.ravu.rider

import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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
fun RiderApp(connection: ConnectionStatus, onRetry: () -> Unit, initialTab: String = "Home", bookingContent: (@Composable (Int, () -> Unit) -> Unit)? = null, tripsContent: (@Composable () -> Unit)? = null, openFeature: ((Int) -> Unit)? = null, accountContent: (@Composable (Boolean, (Boolean) -> Unit, (Int) -> Unit) -> Unit)? = null) {
    RavuTheme {
        var selected by rememberSaveable { mutableStateOf(initialTab) }
        val tab = RiderTab.valueOf(selected)
        var editing by rememberSaveable { mutableStateOf(false) }
        var notice by rememberSaveable { mutableStateOf<Int?>(null) }
        var bookingEntry by rememberSaveable { mutableStateOf<Int?>(null) }
        val open: (Int) -> Unit = { feature ->
            if (bookingContent != null && feature in setOf(R.string.search, R.string.pickup, R.string.schedule, R.string.home_place, R.string.work, R.string.see_all, R.string.profile_saved_locations)) bookingEntry = feature
            else if (openFeature != null && feature in setOf(R.string.notifications, R.string.profile_support, R.string.m5_close_account, R.string.market, R.string.services, R.string.m6_referrals, R.string.refer)) openFeature(if (feature == R.string.refer) R.string.m6_referrals else feature)
            else notice = feature
        }
        if (bookingEntry != null && bookingContent != null) {
            bookingContent(requireNotNull(bookingEntry)) { bookingEntry = null }
            return@RavuTheme
        }
        Surface(color = C.White, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(top = 16.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().riderPageMotion(tab).verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (tab == RiderTab.Home) Header { open(R.string.notifications) }
                    when (tab) {
                        RiderTab.Home -> Home(connection, onRetry, open, accountContent != null)
                        RiderTab.Trips -> if (tripsContent != null) tripsContent() else TripsPlaceholder()
                        RiderTab.Wallet -> WalletPlaceholder(open)
                        RiderTab.Account -> if (accountContent != null) accountContent(editing, { editing = it }, open) else TabNotice(R.string.account, R.string.account_pending)
                    }
                }
                if (!editing) BottomTabs(tab) { selected = it.name }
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
    if (connection == ConnectionStatus.Unavailable || connection == ConnectionStatus.NotConfigured) {
        ActionRow(R.string.pickup, RiderIcons.Pin, open, outlined = true)
        OfflineHome(connection, onRetry, open)
        return
    }
    DestinationCard { open(R.string.search) }
    if (LocalConfiguration.current.fontScale >= 1.5f) {
        ActionRow(R.string.pickup, RiderIcons.Pin, open, outlined = true)
        ActionRow(R.string.schedule, RavuIcons.Clock, open)
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionRow(R.string.pickup, RiderIcons.Pin, open, outlined = true, modifier = Modifier.weight(1f).fillMaxHeight(), label = R.string.home_pickup_short)
            ActionRow(R.string.schedule, RavuIcons.Clock, open, modifier = Modifier.weight(1f).fillMaxHeight(), label = R.string.home_schedule_short)
        }
    }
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
        ExploreCard(R.string.market, R.string.shops, RavuIcons.Market, Modifier.fillMaxWidth(), open)
        ExploreCard(R.string.services, R.string.provider, RavuIcons.Document, Modifier.fillMaxWidth(), open)
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ExploreCard(R.string.market, R.string.shops, RavuIcons.Market, Modifier.weight(1f).fillMaxHeight(), open)
            ExploreCard(R.string.services, R.string.provider, RavuIcons.Document, Modifier.weight(1f).fillMaxHeight(), open)
        }
    }
    ActionRow(R.string.refer, RavuIcons.Gift, open, arrow = true)
    if (connection == ConnectionStatus.Checking) FoundationNotice(connection, onRetry, signedIn)
}

@Composable
private fun DestinationCard(onSearch: () -> Unit) {
    BrandCard(Modifier.fillMaxWidth().heightIn(min = 154.dp)) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.title), style = T.CardTitle, color = C.White, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.subtitle), style = T.Supporting.copy(fontSize = 14.sp, lineHeight = 18.sp), color = C.White)
                Spacer(Modifier.height(4.dp))
                MotionSurface(onClick = onSearch, shape = RoundedCornerShape(18.dp), color = C.White, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(RiderIcons.Pin, null, tint = C.Blue, modifier = Modifier.size(22.dp))
                        Text(stringResource(R.string.search), color = C.Ink, style = T.Label)
                    }
                }
            }
    }
}

@Composable
internal fun BrandCard(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Surface(modifier = modifier, color = C.Navy, shape = RoundedCornerShape(24.dp)) {
        Box(Modifier.fillMaxWidth()) {
            Image(painterResource(R.drawable.ravu_card_pattern), null, modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.FillBounds)
            content()
        }
    }
}

@Composable
private fun Section(@StringRes title: Int) {
    Text(stringResource(title), style = T.Section, color = C.Ink, modifier = Modifier.semantics { heading() })
}
@Composable
private fun ActionRow(@StringRes title: Int, icon: ImageVector, open: (Int) -> Unit,
                      outlined: Boolean = false, arrow: Boolean = false, modifier: Modifier = Modifier.fillMaxWidth(), @StringRes label: Int = title) {
    MotionSurface(onClick = { open(title) }, modifier = modifier.heightIn(min = 56.dp),
        color = if (outlined) C.White else C.Surface, shape = RoundedCornerShape(14.dp),
        border = if (outlined) BorderStroke(1.dp, C.Line) else null) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = C.Blue, modifier = Modifier.size(22.dp))
            Text(stringResource(label), style = T.Label, color = C.Ink, modifier = Modifier.weight(1f))
            if (arrow) Icon(RavuIcons.ArrowRight, null, tint = C.Navy, modifier = Modifier.size(20.dp))
        }
    }
}
@Composable
private fun ExploreCard(@StringRes title: Int, @StringRes description: Int, icon: ImageVector,
                        modifier: Modifier, open: (Int) -> Unit) {
    MotionSurface(onClick = { open(title) }, modifier = modifier.heightIn(min = 112.dp),
        shape = RoundedCornerShape(22.dp), color = C.White, border = BorderStroke(1.dp, C.Line)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.size(36.dp).background(C.Pale, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = C.Blue, modifier = Modifier.size(20.dp))
                }
                Icon(RavuIcons.ArrowRight, null, tint = C.Navy, modifier = Modifier.size(18.dp))
            }
            Text(stringResource(title), style = T.Label.copy(fontSize = 16.sp, lineHeight = 20.sp), color = C.Ink)
            Text(stringResource(description), style = T.Supporting.copy(fontSize = 13.sp, lineHeight = 16.sp), color = C.Muted)
        }
    }
}
@Composable
private fun FoundationNotice(connection: ConnectionStatus, onRetry: () -> Unit, signedIn: Boolean) {
    Column(Modifier.fillMaxWidth().background(C.Surface, RoundedCornerShape(12.dp)).padding(12.dp)) {
        if (!signedIn) Text(stringResource(if (BuildConfig.FLAVOR == "dev") R.string.dev_preview else R.string.preview),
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
private fun OfflineHome(connection: ConnectionStatus, retry: () -> Unit, open: (Int) -> Unit) {
    Surface(color = C.Surface, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(RavuIcons.Alert, null, tint = C.Ink)
                Text(stringResource(R.string.home_offline), style = T.Label, color = C.Ink)
            }
            Text(stringResource(if (connection == ConnectionStatus.NotConfigured) R.string.config_missing else R.string.home_offline_body), style = T.Supporting.copy(fontSize = 13.sp), color = C.Muted)
        }
    }
    Button(onClick = retry, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Navy)) {
        Text(stringResource(R.string.retry), style = T.Label)
    }
    Section(R.string.saved)
    Text(stringResource(R.string.home_offline_places), style = T.Supporting.copy(fontSize = 13.sp), color = C.Muted)
    ActionRow(R.string.home_place, RiderIcons.Pin, open, outlined = true)
    ActionRow(R.string.work, RiderIcons.Pin, open, outlined = true)
}

@Composable
private fun TripsPlaceholder() {
    var past by rememberSaveable { mutableStateOf(true) }
    Text(stringResource(R.string.trips_title), style = T.ScreenTitle.copy(fontSize = 28.sp, lineHeight = 34.sp), color = C.Ink)
    Text(stringResource(R.string.trips_subtitle), style = T.Supporting.copy(fontSize = 14.sp), color = C.Muted)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth().background(C.Surface, RoundedCornerShape(14.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(true to R.string.trips_past, false to R.string.trips_upcoming).forEach { (value, title) ->
            Surface(onClick = { past = value }, color = if (past == value) C.White else C.Surface, shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Box(contentAlignment = Alignment.Center) { Text(stringResource(title), style = T.Label.copy(fontSize = 14.sp), color = if (past == value) C.Navy else C.Muted) }
            }
        }
    }
    Surface(color = C.Surface, shape = RoundedCornerShape(16.dp)) {
        Text(stringResource(R.string.trips_pending), style = T.Supporting, color = C.Muted, modifier = Modifier.fillMaxWidth().padding(24.dp))
    }
}

@Composable
private fun WalletPlaceholder(open: (Int) -> Unit) {
    Text(stringResource(R.string.wallet_title), style = T.ScreenTitle.copy(fontSize = 28.sp, lineHeight = 34.sp), color = C.Ink)
    Text(stringResource(R.string.wallet_subtitle), style = T.Supporting.copy(fontSize = 13.sp), color = C.Muted)
    Spacer(Modifier.height(12.dp))
    BrandCard(Modifier.fillMaxWidth().heightIn(min = 199.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.wallet_tag), style = T.Tag, color = C.Sky)
            Text("—", style = T.Heading, color = C.White)
            Text(stringResource(R.string.wallet_balance_unavailable), style = T.Supporting.copy(fontSize = 13.sp), color = C.White)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.wallet_topup)) }
                OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.wallet_send)) }
            }
        }
    }
    Section(R.string.wallet_payment_methods)
    Surface(color = C.Surface, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(RiderIcons.Wallet, null, tint = C.Blue)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.wallet_cash), style = T.Label, color = C.Ink)
                Text(stringResource(R.string.wallet_default), style = T.Supporting.copy(fontSize = 12.sp), color = C.Muted)
            }
            Icon(RavuIcons.Check, null, tint = C.Blue)
        }
    }
    TextButton(onClick = { open(R.string.wallet_payment_methods) }) { Text(stringResource(R.string.wallet_add_method), color = C.Blue) }
    Section(R.string.wallet_recent)
    Text(stringResource(R.string.wallet_pending), style = T.Supporting.copy(fontSize = 14.sp), color = C.Muted)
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
                        val selectionColor by animateColorAsState(
                            if (selected) C.Pale else C.White, spring(stiffness = 600f), label = "tab selection")
                        val iconColor by animateColorAsState(
                            if (selected) C.Navy else C.Muted, spring(stiffness = 600f), label = "tab tint")
                        Column(
                            Modifier.weight(1f).heightIn(min = 56.dp).selectable(
                                selected = selected, role = Role.Tab, onClick = { change(tab) },
                            ).padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.fillMaxWidth().height(36.dp).background(
                                selectionColor, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                                Icon(tab.icon, null, tint = iconColor, modifier = Modifier.size(22.dp))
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
