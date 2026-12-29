package tz.co.ravu.rider.trip

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.graphics.BitmapFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import tz.co.ravu.rider.R
import tz.co.ravu.rider.booking.LiveRideMap
import tz.co.ravu.rider.designsystem.RavuColors as C
import tz.co.ravu.rider.designsystem.RavuType as T
import tz.co.ravu.rider.designsystem.RavuIcons as I
import tz.co.ravu.rider.identity.*
import tz.co.ravu.rider.account.CompletionFlow

private fun newKey() = UUID.randomUUID().toString()
private fun statusLabel(status: String) = when (status) {
    "scheduled" -> R.string.booking_scheduled
    "searching" -> R.string.booking_searching
    "accepted" -> R.string.trip_confirmed
    "arrived" -> R.string.trip_arrived
    "in_progress" -> R.string.trip_underway
    "awaiting_fare" -> R.string.trip_fare_due
    "completed" -> R.string.trip_completed
    "cancelled" -> R.string.trip_cancelled
    else -> R.string.trip_expired
}

@Composable
internal fun ActiveTrips(repo: IdentityRepository, sessionLost: () -> Unit, open: (String) -> Unit) {
    var rides by remember { mutableStateOf<List<TripSummary>?>(null) }
    var error by remember { mutableStateOf<IdentityError?>(null) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(repo, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try { rides = repo.trips(); error = null }
                catch (e: IdentityException) { if (e.reason == IdentityError.SessionLost) sessionLost() else error = e.reason }
                delay(10000)
            }
        }
    }
    Text(stringResource(R.string.trips), style = T.ScreenTitle, color = C.Ink)
    IdentityNoticeView(error, null)
    if (rides == null && error == null) CircularProgressIndicator()
    if (rides?.isEmpty() == true) Text(stringResource(R.string.trip_no_active), style = T.Supporting)
    rides.orEmpty().forEach { ride ->
        Surface(onClick = { open(ride.id) }, shape = RoundedCornerShape(16.dp), color = C.Surface) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(ride.destination, style = T.Emphasis, color = C.Ink)
                    Text(stringResource(statusLabel(ride.status)), style = T.Supporting, color = C.Muted)
                }
                Icon(I.Chevron, null, tint = C.Blue)
            }
        }
    }
}

private enum class TripPage { Ride, Safety, Sos, Incident, Messages, Support }

@Composable
internal fun TripFlow(id: String, repo: IdentityRepository, sessionLost: () -> Unit, initialReceipt: Boolean = false, close: () -> Unit) {
    var ride by remember(id) { mutableStateOf<ActiveTrip?>(null) }
    var page by remember(id) { mutableStateOf(TripPage.Ride) }
    var stale by remember(id) { mutableStateOf(true) }
    var error by remember(id) { mutableStateOf<IdentityError?>(null) }
    var incidentError by remember(id) { mutableStateOf(false) }
    var incident by remember(id) { mutableStateOf<TripIncident?>(null) }
    var messages by remember(id) { mutableStateOf<List<TripMessage>>(emptyList()) }
    var share by remember(id) { mutableStateOf<TripShare?>(null) }
    var shareDialog by remember(id) { mutableStateOf(false) }
    var driverPhoto by remember(id) { mutableStateOf<ImageBitmap?>(null) }
    var photoCheckedAt by remember(id) { mutableLongStateOf(0L) }
    var socketIdentity by remember(id) { mutableStateOf<SocketIdentity?>(null) }
    var connected by remember(id) { mutableStateOf(false) }
    val updates = remember(id) { Channel<Unit>(Channel.CONFLATED) }
    val socket = remember { TripSocket() }
    var draft by remember(id) { mutableStateOf("") }
    var supportDraft by remember(id) { mutableStateOf("") }
    var supportSent by remember(id) { mutableStateOf(false) }
    var cancel by remember(id) { mutableStateOf(false) }
    var reason by remember(id) { mutableStateOf("") }
    var busy by remember(id) { mutableStateOf(false) }
    var sosKey by remember(id) { mutableStateOf(newKey()) }
    var messageKey by remember(id) { mutableStateOf(newKey()) }
    var shareKey by remember(id) { mutableStateOf(newKey()) }
    var cancelKey by remember(id) { mutableStateOf(newKey()) }
    var supportKey by remember(id) { mutableStateOf(newKey()) }
    val scope = rememberCoroutineScope()
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                stale = true; messages = emptyList(); shareDialog = false; driverPhoto = null; photoCheckedAt = 0L
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    fun fail(e: IdentityException) {
        if (e.reason in setOf(IdentityError.SessionLost, IdentityError.Unauthorized, IdentityError.Storage)) { ride = null; messages = emptyList(); share = null; sessionLost() }
        else error = e.reason
    }
    suspend fun refresh() {
        val next = repo.trip(id)
        if (ride?.epoch != next.epoch || ride?.driverId != next.driverId || !next.canContact) {
            messages = emptyList(); draft = ""; share = null; shareDialog = false; cancel = false; driverPhoto = null; photoCheckedAt = 0L; messageKey = newKey(); shareKey = newKey()
            if (page == TripPage.Messages) page = TripPage.Ride
        }
        ride = next; stale = false; error = null
        socketIdentity = if (next.realtime != null) repo.socketIdentity() else null
        if (!next.driverHasPhoto || !next.canContact) { driverPhoto = null; photoCheckedAt = 0L }
        else if (android.os.SystemClock.elapsedRealtime() - photoCheckedAt >= 30000 || photoCheckedAt == 0L) {
            photoCheckedAt = android.os.SystemClock.elapsedRealtime()
            val bytes = repo.driverPhoto(requireNotNull(next.driverId))
            driverPhoto = bytes?.let {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(it, 0, it.size, bounds)
                if (bounds.outWidth !in 1..12000 || bounds.outHeight !in 1..12000) null else {
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 256) sample *= 2
                    BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
                }
            }
        }
        try {
            val known = repo.incidents(id)
            incident = known.firstOrNull { it.status != "resolved" } ?: known.firstOrNull()
            incidentError = false
        } catch (e: IdentityException) { incidentError = true; fail(e) }
        if (page == TripPage.Messages && next.canContact) messages = repo.messages(next)
    }
    fun act(action: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null
        scope.launch {
            try { action() }
            catch (e: IdentityException) { fail(e) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = IdentityError.Unavailable }
            finally { busy = false }
        }
    }
    LaunchedEffect(id, owner, page) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                if (!busy) try { refresh() }
                catch (e: IdentityException) { stale = true; messages = emptyList(); fail(e) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { stale = true; messages = emptyList(); error = IdentityError.Unavailable }
                withTimeoutOrNull(if (connected) 30000L else 8000L) { updates.receive() }
            }
        }
    }
    val socketConfig = ride?.realtime
    val channels = ride?.let { socketIdentity?.channels(it) }.orEmpty()
    LaunchedEffect(owner, socketConfig, channels) {
        connected = false
        val identity = socketIdentity
        if (socketConfig == null || identity == null || channels.isEmpty()) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var retry = 1000L
            while (true) {
                try {
                    socket.events(socketConfig.url, channels) { socketId, channel -> repo.socketAuth(identity, socketId, channel) }.collect { signal ->
                        if (signal == SocketSignal.Connected) { connected = true; retry = 1000L }
                        updates.trySend(Unit)
                    }
                } finally { connected = false; updates.trySend(Unit) }
                delay(retry); retry = (retry * 2).coerceAtMost(30000L)
            }
        }
    }
    fun back() { if (page == TripPage.Ride) close() else page = TripPage.Ride }
    fun createShare() {
        ride?.takeIf { it.canContact && !stale }?.let { trip ->
            if (share != null) shareDialog = true
            else act { share = repo.shareTrip(trip, shareKey); shareDialog = true }
        }
    }
    BackHandler(onBack = ::back)
    val current = ride
    if (current == null) {
        IdentityPage(R.string.trips, ::back) { IdentityNoticeView(error, null); if (error == null) CircularProgressIndicator(); IdentityButton(R.string.retry, !busy) { act { refresh() } } }
        return
    }
    if (page == TripPage.Ride && current.status in setOf("awaiting_fare", "completed")) {
        CompletionFlow(current, repo, sessionLost, close, onIncident = if (incident != null) ({ page = TripPage.Incident }) else null, initialReceipt = initialReceipt)
        return
    }
    when (page) {
        TripPage.Ride -> RidePanel(current, stale, busy, error, incident != null, onBack = close,
            onSafety = { page = TripPage.Safety }, onSos = { page = TripPage.Sos }, onMessages = { page = TripPage.Messages },
            onCall = { current.phone?.takeIf { !stale && it.matches(Regex("[+0-9]{7,16}")) }?.let { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", it, null))) } },
            onShare = ::createShare, onCancel = { cancel = true }, onIncident = { page = TripPage.Incident }, onRefresh = { act { refresh() } }, driverPhoto = driverPhoto)
        TripPage.Safety -> IdentityPage(R.string.trip_safety, ::back) {
            SafetyHero(R.string.trip_safety_title, R.string.trip_safety_subtitle, false)
            SafetyRow(R.string.trip_emergency, R.string.trip_emergency_body, true, !stale && current.canContact) { page = TripPage.Sos }
            SafetyRow(R.string.trip_share, R.string.trip_share_body, false, !stale && current.canContact && !busy, ::createShare)
            SafetyRow(R.string.trip_support, R.string.trip_support_body, false, true) { page = TripPage.Support }
            Spacer(Modifier.height(24.dp)); Text(stringResource(R.string.trip_your_trip), style = T.Emphasis)
            TripDetails(current, stale)
            incident?.let { TextButton(onClick = { page = TripPage.Incident }) { Text(stringResource(R.string.trip_incident)) } }
            Spacer(Modifier.height(24.dp)); IdentityButton(R.string.trip_return, onClick = ::back)
            IdentityNoticeView(error, null)
        }
        TripPage.Sos -> IdentityPage(R.string.trip_sos, ::back) {
            SafetyHero(R.string.trip_urgent_title, R.string.trip_urgent_body, true)
            Surface(color = C.Surface, shape = RoundedCornerShape(16.dp)) { Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text(stringResource(R.string.trip_your_trip), style = T.Supporting, color = C.Muted); Spacer(Modifier.height(10.dp)); TripDetails(current, stale)
            } }
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.trip_sos_notice), color = C.Error, style = T.Supporting)
            IdentityNoticeView(error, null)
            Spacer(Modifier.height(28.dp))
            Button(onClick = { act { incident = repo.sos(id, sosKey); incidentError = false; page = TripPage.Incident } },
                enabled = !busy && !stale && current.canContact, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Error)) { Text(stringResource(R.string.trip_send_sos)) }
            TextButton(onClick = ::back, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.trip_return)) }
        }
        TripPage.Incident -> IdentityPage(R.string.trip_incident, ::back) {
            val status = incident?.status
            SafetyHero(when (status) { "received" -> R.string.trip_sos_received; "acknowledged", "responding", "escalated" -> R.string.trip_sos_acknowledged; "resolved" -> R.string.trip_sos_resolved; else -> R.string.trip_sos_unknown }, R.string.trip_sos_notice, true)
            if (incidentError || stale) Text(stringResource(R.string.trip_stale), color = C.Error, style = T.Supporting)
            TripDetails(current, stale)
            Spacer(Modifier.height(24.dp)); IdentityButton(R.string.trip_return, onClick = ::back)
        }
        TripPage.Messages -> IdentityPage(R.string.trip_messages, ::back) {
            IdentityNoticeView(error, null)
            if (stale) Text(stringResource(R.string.trip_stale), color = C.Error, style = T.Supporting)
            messages.forEach { msg ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = if (msg.mine) Arrangement.End else Arrangement.Start) {
                    Surface(color = if (msg.mine) C.Pale else C.Surface, shape = RoundedCornerShape(12.dp)) { Text(msg.body, Modifier.padding(12.dp), style = T.Supporting) }
                }
            }
            OutlinedTextField(draft, { if (it.length <= 2000) { draft = it; messageKey = newKey() } }, label = { Text(stringResource(R.string.trip_message_hint)) }, modifier = Modifier.fillMaxWidth(), enabled = !busy && !stale)
            Spacer(Modifier.height(12.dp)); IdentityButton(R.string.trip_send_message, !busy && !stale && current.canContact && draft.isNotBlank()) {
                act {
                    val latest = repo.trip(id)
                    if (latest.epoch != current.epoch || latest.driverId != current.driverId || !latest.canContact) {
                        refresh(); throw IdentityException(IdentityError.Invalid)
                    }
                    repo.sendMessage(latest, draft.trim(), messageKey); draft = ""; messageKey = newKey(); refresh()
                }
            }
        }
        TripPage.Support -> IdentityPage(R.string.trip_support, ::back) {
            IdentityNoticeView(error, null)
            if (supportSent) Text(stringResource(R.string.trip_support_received), color = C.Success, style = T.Emphasis)
            else {
                OutlinedTextField(supportDraft, { if (it.length <= 1000) { supportDraft = it; supportKey = newKey() } }, label = { Text(stringResource(R.string.trip_support_hint)) }, modifier = Modifier.fillMaxWidth().height(180.dp), enabled = !busy)
                Spacer(Modifier.height(16.dp)); IdentityButton(R.string.trip_send_message, !busy && supportDraft.trim().length >= 5) {
                    act { repo.tripSupport(id, supportDraft.trim(), supportKey); supportDraft = ""; supportSent = true }
                }
            }
        }
    }
    if (shareDialog) share?.let { link -> AlertDialog(onDismissRequest = { shareDialog = false }, title = { Text(stringResource(R.string.trip_share)) },
        text = { Text(stringResource(R.string.trip_share_notice)) }, confirmButton = { TextButton(enabled = !stale && !busy && current.canContact, onClick = {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link.url), context.getString(R.string.trip_share)))
        }) { Text(stringResource(R.string.trip_share)) } }, dismissButton = { TextButton(enabled = !busy, onClick = { act { repo.revokeTripShare(id, link.id); share = null; shareDialog = false; shareKey = newKey() } }) { Text(stringResource(R.string.trip_revoke)) } }) }
    if (cancel) AlertDialog(onDismissRequest = { cancel = false }, title = { Text(stringResource(R.string.trip_cancel)) },
        text = { OutlinedTextField(reason, { if (it.length <= 2000) { reason = it; cancelKey = newKey() } }, label = { Text(stringResource(R.string.trip_cancel_reason)) }, enabled = !busy) },
        confirmButton = { TextButton(enabled = !busy && !stale && current.canCancel && reason.trim().length >= 5, onClick = { act { repo.cancelTrip(current, reason.trim(), cancelKey); cancel = false; refresh() } }) { Text(stringResource(R.string.trip_cancel)) } },
        dismissButton = { TextButton(onClick = { cancel = false }) { Text(stringResource(R.string.close)) } })
}

@Composable
internal fun RidePanel(ride: ActiveTrip, stale: Boolean, busy: Boolean, error: IdentityError?, hasIncident: Boolean,
    onBack: () -> Unit, onSafety: () -> Unit, onSos: () -> Unit, onMessages: () -> Unit, onCall: () -> Unit, onShare: () -> Unit,
    onCancel: () -> Unit, onIncident: () -> Unit, onRefresh: () -> Unit, liveMap: Boolean = true, driverPhoto: ImageBitmap? = null) {
    val underway = ride.status == "in_progress"
    val active = ride.canContact && !stale
    val assigned = active && ride.driver != null
    Surface(color = C.White, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth()) {
                LiveRideMap(ride.pickup, ride.destination, ride.route, enabled = liveMap, mapHeight = if (underway) 410.dp else 350.dp)
                Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = C.Navy, shape = RoundedCornerShape(if (underway) 16.dp else 24.dp), modifier = if (underway) Modifier.weight(1f).padding(end = 8.dp) else Modifier) {
                        Column(Modifier.padding(12.dp)) {
                            Text(stringResource(if (underway) R.string.trip_arriving_at else statusLabel(ride.status)).uppercase(), color = C.White, style = T.Tag)
                            if (underway) {
                                Text(ride.destination.address, color = C.White, style = T.Title, maxLines = 1)
                                if (!stale && ride.etaSeconds != null) Text(stringResource(R.string.trip_minutes, (ride.etaSeconds + 59) / 60), color = C.White, style = T.Supporting)
                            }
                        }
                    }
                    Surface(onClick = onSafety, color = C.White, shape = CircleShape, modifier = Modifier.size(48.dp)) { Box(contentAlignment = Alignment.Center) { Icon(I.Shield, stringResource(R.string.trip_safety), tint = C.Blue) } }
                }
                if (ride.quoteDistance > 0 && !stale) Surface(color = C.Navy, shape = RoundedCornerShape(24.dp), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (underway) 75.dp else 30.dp)) {
                    Text(stringResource(R.string.trip_route_estimate, (ride.quoteDuration + 59) / 60, ride.quoteDistance / 1000.0), Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = C.White, style = T.Tag)
                }
                if (underway && active) Button(onClick = onSos, colors = ButtonDefaults.buttonColors(containerColor = C.Error), shape = RoundedCornerShape(30.dp), modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)) { Text("SOS") }
            }
            Column(Modifier.fillMaxWidth().background(C.White, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(44.dp, 4.dp).background(C.Line, RoundedCornerShape(3.dp)))
                Text(if (assigned && !underway && ride.status == "accepted") stringResource(R.string.trip_driver_on_way, ride.driver!!) else stringResource(statusLabel(ride.status)), style = T.Title, color = C.Ink)
                Text(if (underway) ride.destination.address else ride.pickup.address, color = C.Muted, style = T.Supporting)
                if (stale) Text(stringResource(R.string.trip_stale), color = C.Error, style = T.Supporting)
                IdentityNoticeView(error, null)
                if (underway && ride.product == "share") Surface(color = C.Surface, shape = RoundedCornerShape(12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(I.Person, null, tint = C.Blue)
                        Text(if (!stale && ride.coRiderCount == 0) stringResource(R.string.trip_no_co_riders) else if (!stale && ride.coRiderCount != null) androidx.compose.ui.res.pluralStringResource(R.plurals.trip_co_rider_count, ride.coRiderCount, ride.coRiderCount) else stringResource(R.string.trip_share_rules), style = T.Supporting, color = C.Ink)
                    }
                }
                if (assigned) {
                    if (!underway) HorizontalDivider(color = C.Line)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(56.dp).background(C.Pale, CircleShape), contentAlignment = Alignment.Center) {
                            if (driverPhoto != null && ride.driverHasPhoto && !stale) Image(driverPhoto, contentDescription = null, modifier = Modifier.matchParentSize().clip(CircleShape), contentScale = ContentScale.Crop)
                            else Icon(I.Person, null, tint = C.Blue)
                        }
                        Column(Modifier.weight(1f).then(if (underway) Modifier.clickable(onClickLabel = stringResource(R.string.trip_messages), onClick = onMessages) else Modifier)) {
                            Text(ride.driver!!, style = T.Emphasis, color = C.Ink)
                            Text(if (underway) listOfNotNull(ride.plate, ride.vehicle).joinToString(" · ") else ride.vehicle.orEmpty(), style = T.Supporting, color = C.Muted)
                        }
                        if (underway) Surface(onClick = onShare, enabled = !busy, color = C.Pale, shape = RoundedCornerShape(12.dp)) {
                            Text(stringResource(R.string.trip_share), Modifier.padding(horizontal = 12.dp, vertical = 16.dp), style = T.Tag, color = C.Blue)
                        } else Column(horizontalAlignment = Alignment.End) { Text(ride.plate ?: stringResource(R.string.trip_unavailable), style = T.Emphasis, color = C.Ink); if (ride.etaSeconds != null) Text(stringResource(R.string.trip_minutes, (ride.etaSeconds + 59) / 60), style = T.Supporting, color = C.Blue) }
                    }
                    if (!underway) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(onClick = onMessages, color = C.Surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) { Text(stringResource(R.string.trip_message_driver), Modifier.padding(16.dp), style = T.Supporting) }
                            Surface(onClick = onCall, enabled = ride.phone != null, color = C.Pale, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(56.dp, 48.dp)) { Box(contentAlignment = Alignment.Center) { Icon(I.Phone, stringResource(R.string.trip_call), tint = C.Blue) } }
                        }
                        ride.pickupCode?.let { code -> Surface(color = C.Navy, shape = RoundedCornerShape(16.dp)) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) { Text(stringResource(R.string.trip_pickup_code), color = C.White, style = T.Supporting); Text(stringResource(R.string.trip_code_instruction), color = C.White, style = T.Supporting) }
                                Text(code.toList().joinToString(" "), color = C.White, style = T.Title.copy(fontSize = 26.sp))
                            }
                        }; Text(stringResource(R.string.trip_check_plate), style = T.Supporting, color = C.Muted) }
                    }
                } else if (ride.status in contactTripStatuses) Text(stringResource(R.string.trip_unavailable), color = C.Muted, style = T.Supporting)
                if (underway || !assigned) Surface(onClick = onSafety, color = C.White, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, C.Line)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Icon(I.Shield, null, tint = C.Blue); Text(stringResource(R.string.trip_safety), Modifier.weight(1f), style = T.Emphasis); Icon(I.Chevron, null) }
                }
                if (hasIncident) TextButton(onClick = onIncident) { Text(stringResource(R.string.trip_incident)) }
                IdentityButton(if (ride.status in activeTripStatuses) R.string.trip_track else R.string.home, !busy, if (ride.status in activeTripStatuses) onRefresh else onBack)
                if (ride.canCancel) TextButton(onClick = onCancel, enabled = !stale && !busy, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.trip_cancel), color = C.Error) }
                if (ride.status in activeTripStatuses) TextButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.home)) }
            }
        }
    }
}

@Composable private fun TripDetails(ride: ActiveTrip, stale: Boolean) {
    if (!stale) ride.driver?.let { Text(it, style = T.Emphasis, color = C.Ink) }
    if (!stale) ride.plate?.let { Text(it, style = T.Supporting) }
    Text(ride.pickup.address + " → " + ride.destination.address, style = T.Supporting, color = C.Muted)
}

@Composable private fun SafetyHero(title: Int, body: Int, emergency: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(94.dp).background(if (emergency) Color(0xFFFDEEEB) else C.Pale, CircleShape), contentAlignment = Alignment.Center) {
            Icon(if (emergency) I.Phone else I.Shield, null, tint = if (emergency) C.Error else C.Blue, modifier = Modifier.size(44.dp))
        }
        Spacer(Modifier.height(18.dp)); Text(stringResource(title), style = T.Title, color = C.Ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp)); Text(stringResource(body), style = T.Supporting, color = C.Muted, textAlign = TextAlign.Center)
    }
}

@Composable private fun SafetyRow(title: Int, body: Int, emergency: Boolean, enabled: Boolean, click: () -> Unit) {
    Surface(onClick = click, enabled = enabled, color = if (emergency) Color(0xFFFDEEEB) else C.Surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (emergency) I.Phone else I.Shield, null, tint = if (emergency) C.Error else C.Blue)
            Column(Modifier.weight(1f)) { Text(stringResource(title), style = T.Emphasis, color = if (emergency) C.Error else C.Ink); Spacer(Modifier.height(6.dp)); Text(stringResource(body), style = T.Supporting, color = C.Muted) }
            Icon(I.Chevron, null, tint = C.Muted)
        }
    }
}
