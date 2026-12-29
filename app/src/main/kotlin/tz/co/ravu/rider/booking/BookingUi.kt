package tz.co.ravu.rider.booking

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.location.Geocoder
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import tz.co.ravu.rider.MotionSurface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tz.co.ravu.rider.R
import tz.co.ravu.rider.designsystem.RavuColors as C
import tz.co.ravu.rider.designsystem.RavuType as T
import tz.co.ravu.rider.designsystem.RavuIcons
import tz.co.ravu.rider.identity.*
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private enum class PlannerPage { Destination, Products, Review, Schedule, SavedPlaces }
private val darZone = ZoneId.of("Africa/Dar_es_Salaam")

@Composable
internal fun BookingFlow(entry: Int, repo: IdentityRepository, onSessionLost: () -> Unit, close: () -> Unit, openTrip: (String) -> Unit = {}) {
    val initial = when (entry) {
        R.string.schedule -> PlannerPage.Schedule
        R.string.home_place, R.string.work, R.string.see_all, R.string.profile_saved_locations -> PlannerPage.SavedPlaces
        else -> PlannerPage.Destination
    }
    var page by remember { mutableStateOf(initial) }
    var areas by remember { mutableStateOf<List<OperatingArea>>(emptyList()) }
    var area by remember { mutableStateOf<OperatingArea?>(null) }
    var places by remember { mutableStateOf<List<SavedPlace>>(emptyList()) }
    var products by remember { mutableStateOf<List<RideProduct>>(emptyList()) }
    var pickup by remember { mutableStateOf<PlacePoint?>(null) }
    var destination by remember { mutableStateOf<PlacePoint?>(null) }
    var passengers by remember { mutableIntStateOf(1) }
    var scheduled by remember { mutableStateOf<Instant?>(null) }
    var product by remember { mutableStateOf<RideProduct?>(null) }
    var fare by remember { mutableStateOf<VehicleFare?>(null) }
    var previews by remember { mutableStateOf<Map<String, VehicleFare>>(emptyMap()) }
    var receipt by remember { mutableStateOf<BookingReceipt?>(null) }
    LaunchedEffect(receipt?.id) { receipt?.let { openTrip(it.id) } }
    var bookingAttempted by remember { mutableStateOf(false) }
    var quoteKey by remember { mutableStateOf(UUID.randomUUID().toString()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<IdentityError?>(null) }
    var pointTarget by remember { mutableStateOf<String?>(null) }
    var selectedSaved by remember { mutableStateOf<PlacePoint?>(null) }
    var saveLabel by remember { mutableStateOf("") }
    var placeKey by remember { mutableStateOf(UUID.randomUUID().toString()) }
    var pendingDelete by remember { mutableStateOf<SavedPlace?>(null) }
    val scope = rememberCoroutineScope()
    val language = LocalConfiguration.current.locales[0].language
    fun request(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try { action() }
            catch (failure: IdentityException) {
                if (failure.reason in setOf(IdentityError.SessionLost, IdentityError.Unauthorized, IdentityError.Storage)) onSessionLost()
                else error = failure.reason
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { error = IdentityError.BadResponse }
            finally { busy = false }
        }
    }
    fun load() = request {
        areas = repo.operatingAreas()
        if (area !in areas) area = areas.singleOrNull()
        places = repo.savedPlaces()
    }
    LaunchedEffect(Unit) { load() }
    fun back() {
        if (busy || bookingAttempted && receipt == null) return
        error = null
        when (page) {
            PlannerPage.Review -> page = PlannerPage.Products
            PlannerPage.Products -> page = PlannerPage.Destination
            PlannerPage.Schedule -> if (initial == PlannerPage.Schedule) close() else page = PlannerPage.Destination
            else -> close()
        }
    }
    fun selectPoint(point: PlacePoint, target: String) {
        when (target) {
            "pickup" -> pickup = point
            "destination" -> destination = point
            else -> { selectedSaved = point; placeKey = UUID.randomUUID().toString() }
        }
        fare = null
        quoteKey = UUID.randomUUID().toString()
        pointTarget = null
    }
    BackHandler(onBack = ::back)
    val title = when (page) {
        PlannerPage.Destination -> R.string.booking_plan
        PlannerPage.Products -> R.string.booking_choose
        PlannerPage.Review -> R.string.booking_review
        PlannerPage.Schedule -> R.string.schedule
        PlannerPage.SavedPlaces -> R.string.profile_saved_locations
    }
    IdentityPage(title, ::back) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        IdentityNoticeView(error, null)
        when (page) {
            PlannerPage.Destination -> DestinationContent(pickup, destination, passengers, scheduled, areas, area, places, language, busy,
                { pointTarget = "pickup" }, { pointTarget = "destination" },
                { passengers = it; fare = null; quoteKey = UUID.randomUUID().toString() },
                { page = PlannerPage.Schedule }, { load() },
                { option -> area = option; products = emptyList(); fare = null; quoteKey = UUID.randomUUID().toString() },
                { saved -> destination = saved.point; quoteKey = UUID.randomUUID().toString(); fare = null },
                {
                    request {
                        products = repo.rideProducts(requireNotNull(area))
                        product = products.firstOrNull { it.code == "share" && it.allows(passengers) }
                            ?: products.firstOrNull { it.allows(passengers) }
                        fare = null
                        previews = emptyMap()
                        quoteKey = UUID.randomUUID().toString()
                        page = PlannerPage.Products
                        for (option in products.filter { it.allows(passengers) }) {
                            try {
                                val preview = repo.vehicleFare(requireNotNull(area), option, requireNotNull(pickup), requireNotNull(destination), UUID.randomUUID().toString(), passengers)
                                previews = previews + (option.id to preview)
                            } catch (failure: IdentityException) {
                                if (failure.reason !in setOf(IdentityError.Unavailable, IdentityError.Invalid)) throw failure
                            }
                        }
                    }
                })
            PlannerPage.Products -> RideChoicesContent(pickup, destination, products, product, passengers, busy,
                { product = it; fare = null; quoteKey = UUID.randomUUID().toString() },
                { request {
                    val selected = requireNotNull(product)
                    fare = previews[selected.id]?.takeIf { it.expiresAt > Instant.now() }
                        ?: repo.vehicleFare(requireNotNull(area), selected, requireNotNull(pickup), requireNotNull(destination), quoteKey, passengers)
                    page = PlannerPage.Review
                } }, liveMap = true, previews = previews)
            PlannerPage.Review -> {
                if (fare != null && product != null && pickup != null && destination != null) {
                    if (receipt != null) {
                        Text(stringResource(if (receipt?.status == "scheduled") R.string.booking_scheduled else R.string.booking_searching), style = T.Title)
                        Text(stringResource(R.string.booking_reference, receipt!!.id), style = T.Supporting)
                        IdentityButton(R.string.home, onClick = close)
                    } else ReviewFare(requireNotNull(product), requireNotNull(pickup), requireNotNull(destination), requireNotNull(fare), passengers, scheduled,
                        busy = busy, attempted = bookingAttempted, confirm = {
                            bookingAttempted = true
                            request {
                                try { receipt = repo.book(requireNotNull(fare), scheduled) }
                                catch (failure: IdentityException) {
                                    if (failure.reason == IdentityError.Invalid) bookingAttempted = false
                                    throw failure
                                }
                            }
                        }, liveMap = true)
                    if (!bookingAttempted && receipt == null) TextButton(onClick = { quoteKey = UUID.randomUUID().toString(); page = PlannerPage.Products }, enabled = !busy) { Text(stringResource(R.string.booking_new_estimate)) }
                }
            }
            PlannerPage.Schedule -> ScheduleForm(scheduled) { scheduled = it; page = PlannerPage.Destination }
            PlannerPage.SavedPlaces -> {
                Text(stringResource(R.string.booking_saved_heading), style = T.Title)
                Text(stringResource(R.string.booking_saved_note), style = T.Supporting.copy(fontSize = 14.sp), color = C.Muted)
                Spacer(Modifier.height(16.dp))
                places.forEach { saved ->
                    Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, C.Line), color = C.White, modifier = Modifier.padding(vertical = 5.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(saved.label, style = T.Label)
                            Text(saved.point.address, style = T.Supporting, color = C.Muted)
                            Row {
                                TextButton(enabled = !busy, onClick = { pickup = saved.point; page = PlannerPage.Destination }) { Text(stringResource(R.string.booking_use_pickup)) }
                                TextButton(enabled = !busy, onClick = { pendingDelete = saved }) { Text(stringResource(R.string.booking_remove_place), color = C.Error) }
                            }
                        }
                    }
                }
                if (places.isEmpty() && !busy) Text(stringResource(R.string.booking_no_places), style = T.Supporting, color = C.Muted)
                Spacer(Modifier.height(18.dp))
                FigmaField(R.string.booking_place_label, saveLabel, { if (it.length <= 80) { saveLabel = it; placeKey = UUID.randomUUID().toString() } }, !busy)
                Spacer(Modifier.height(16.dp))
                PlaceRow(stringResource(R.string.booking_choose_location), selectedSaved?.address ?: stringResource(R.string.booking_tap_select), !busy) { pointTarget = "saved" }
                Spacer(Modifier.height(18.dp))
                IdentityButton(R.string.booking_save_place, !busy && selectedSaved != null && saveLabel.isNotBlank()) {
                    request {
                        repo.savePlace(saveLabel.trim(), requireNotNull(selectedSaved), placeKey)
                        saveLabel = ""; selectedSaved = null; placeKey = UUID.randomUUID().toString()
                        places = repo.savedPlaces()
                    }
                }
            }
        }
    }
    pointTarget?.let { target -> PointPicker(places, { selectPoint(it, target) }, { pointTarget = null }) }
    pendingDelete?.let { saved ->
        AlertDialog(onDismissRequest = { pendingDelete = null }, title = { Text(stringResource(R.string.booking_remove_place)) }, text = { Text(saved.label) },
            confirmButton = { TextButton(onClick = { pendingDelete = null; request { repo.deletePlace(saved.id); places = repo.savedPlaces() } }, enabled = !busy) { Text(stringResource(R.string.profile_confirm)) } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.profile_cancel)) } })
    }
}

@Composable
internal fun DestinationContent(pickup: PlacePoint?, destination: PlacePoint?, passengers: Int, scheduled: Instant?,
                                areas: List<OperatingArea>, selectedArea: OperatingArea?, places: List<SavedPlace>,
                                language: String, busy: Boolean, selectPickup: () -> Unit, selectDestination: () -> Unit,
                                seats: (Int) -> Unit, schedule: () -> Unit, retry: () -> Unit, selectArea: (OperatingArea) -> Unit,
                                selectSaved: (SavedPlace) -> Unit, confirm: () -> Unit) {
    DestinationFields(pickup, destination, passengers, scheduled, !busy, selectPickup, selectDestination, seats, schedule)
    Spacer(Modifier.height(20.dp))
    Text(stringResource(R.string.booking_area), style = T.Label)
    if (areas.isEmpty() && !busy) {
        Text(stringResource(R.string.booking_no_areas), color = C.Muted, style = T.Supporting)
        TextButton(onClick = retry) { Text(stringResource(R.string.retry)) }
    }
    areas.forEach { option ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = option == selectedArea, onClick = { selectArea(option) }, enabled = !busy)
            Text(option.name(language), style = T.Supporting, color = C.Ink)
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.booking_suggested), style = T.Emphasis)
    if (places.isEmpty()) Text(stringResource(R.string.booking_no_places), style = T.Supporting, color = C.Muted)
    places.forEach { saved -> PlaceRow(saved.label, saved.point.address, !busy) { selectSaved(saved) } }
    Spacer(Modifier.height(18.dp))
    val separate = pickup != null && destination != null && (pickup.latitude != destination.latitude || pickup.longitude != destination.longitude)
    IdentityButton(R.string.booking_confirm_destination, !busy && separate && selectedArea != null, onClick = confirm)
}

@Composable
internal fun RideChoicesContent(pickup: PlacePoint?, destination: PlacePoint?, products: List<RideProduct>, selected: RideProduct?,
                                passengers: Int, busy: Boolean, choose: (RideProduct) -> Unit, estimate: () -> Unit, liveMap: Boolean = false,
                                previews: Map<String, VehicleFare> = emptyMap(), clock: () -> Instant = Instant::now) {
    var now by remember { mutableStateOf(clock()) }
    LaunchedEffect(previews) { while (true) { now = clock(); delay(1000) } }
    val available = previews.filterValues { it.expiresAt > now }
    val route = selected?.id?.let(available::get)
    LiveRideMap(pickup, destination, route?.geometry.orEmpty(), enabled = liveMap, mapHeight = 280.dp)
    route?.let {
        Surface(color = C.Navy, shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(top = 4.dp)) {
            Text(stringResource(R.string.booking_distance_time, it.distanceMeters / 1000.0, it.durationSeconds / 60), color = C.White,
                style = T.Tag, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }
    Spacer(Modifier.height(12.dp))
    ProductCards(products, selected, passengers, busy, choose, available)
    val action = when (selected?.code) {
        "share" -> R.string.booking_continue_share
        "go" -> R.string.booking_continue_go
        "xl" -> R.string.booking_continue_xl
        else -> R.string.booking_estimate
    }
    IdentityButton(action, !busy && selected?.allows(passengers) == true, onClick = estimate)
}

@Composable
internal fun DestinationFields(pickup: PlacePoint?, destination: PlacePoint?, passengers: Int, scheduled: Instant?, enabled: Boolean,
                               selectPickup: () -> Unit, selectDestination: () -> Unit, seats: (Int) -> Unit, schedule: () -> Unit) {
    Surface(color = C.Surface, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            PlaceRow(stringResource(R.string.booking_pickup), pickup?.address ?: stringResource(R.string.booking_tap_select), enabled, selectPickup)
            Spacer(Modifier.height(8.dp))
            PlaceRow(stringResource(R.string.booking_where_to), destination?.address ?: stringResource(R.string.booking_tap_select), enabled, selectDestination)
        }
    }
    Spacer(Modifier.height(18.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.booking_passengers, passengers), style = T.Label.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { seats(passengers - 1) }, enabled = enabled && passengers > 1, contentPadding = PaddingValues(6.dp), modifier = Modifier.widthIn(min = 48.dp)) { Text("−") }
        OutlinedButton(onClick = { seats(passengers + 1) }, enabled = enabled && passengers < 20, contentPadding = PaddingValues(6.dp), modifier = Modifier.widthIn(min = 48.dp)) { Text("+") }
    }
    TextButton(onClick = schedule, enabled = enabled) {
        Icon(RavuIcons.Clock, null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(7.dp))
        Text(if (scheduled == null) stringResource(R.string.schedule) else displaySchedule(scheduled), color = C.Blue)
    }
}

@Composable
internal fun PlaceRow(label: String, address: String, enabled: Boolean, select: () -> Unit) {
    Surface(onClick = select, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 66.dp),
        color = C.White, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, C.Line)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(RavuIcons.Bookmark, null, tint = C.Blue, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = T.Tag.copy(fontSize = 12.sp), color = C.Muted)
                Text(address, style = T.Label.copy(fontSize = 14.sp, lineHeight = 18.sp), color = C.Ink)
            }
            Icon(RavuIcons.Chevron, null, tint = C.Muted)
        }
    }
}

@Composable
internal fun PointPicker(saved: List<SavedPlace>, select: (PlacePoint) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var lat by remember { mutableStateOf("") }
    var lon by remember { mutableStateOf("") }
    var manual by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<PlacePoint>>(emptyList()) }
    var locationError by remember { mutableStateOf(false) }
    var locationCandidate by remember { mutableStateOf<PlacePoint?>(null) }
    var locating by remember { mutableStateOf(false) }
    fun locate() {
        if(locating)return
        locating=true;locationError=false;locationCandidate=null
        scope.launch {
            try {
                val fresh=foregroundLocation(context)
                locationCandidate=fresh
                locationError=fresh==null
            } finally { locating=false }
        }
    }
    val locationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if(granted[Manifest.permission.ACCESS_COARSE_LOCATION]==true || granted[Manifest.permission.ACCESS_FINE_LOCATION]==true) locate()
        else locationError=true
    }
    val point = runCatching { PlacePoint(query.trim(), lat.toDouble(), lon.toDouble()) }.getOrNull()
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.booking_choose_location)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FigmaField(R.string.booking_address, query, { if (it.length <= 255) { query = it; attempted = false; results = emptyList() } }, !searching)
                if (manual) {
                    FigmaField(R.string.booking_latitude, lat, { lat = it.take(20) }, true)
                    FigmaField(R.string.booking_longitude, lon, { lon = it.take(20) }, true)
                } else {
                    OutlinedButton(onClick = {
                        searching = true
                        scope.launch {
                            try { results = withContext(Dispatchers.IO) {
                                @Suppress("DEPRECATION")
                                val addresses = if (Geocoder.isPresent()) Geocoder(context, Locale("en", "TZ")).getFromLocationName(query.trim(), 8).orEmpty() else emptyList()
                                addresses.filter { it.countryCode == "TZ" && it.hasLatitude() && it.hasLongitude() }
                                    .mapNotNull { address -> runCatching { PlacePoint(address.getAddressLine(0).take(255), address.latitude, address.longitude) }.getOrNull() }
                            } } catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { results = emptyList() }
                            finally { searching = false; attempted = true }
                        }
                    }, enabled = !searching && query.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.search)) }
                    if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (attempted && results.isEmpty()) Text(stringResource(R.string.booking_no_results), style = T.Supporting.copy(fontSize = 13.sp), color = C.Muted)
                    results.forEach { result -> PlaceRow(stringResource(R.string.booking_address), result.address, true) { select(result) } }
                }
                OutlinedButton(onClick={
                    val granted=listOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION).any{ContextCompat.checkSelfPermission(context,it)==PackageManager.PERMISSION_GRANTED}
                    if(granted)locate() else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))
                },enabled=!locating&&!searching,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.m7_current_location))}
                if(locating)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(locationError)Text(stringResource(R.string.m7_location_unavailable),style=T.Supporting,color=C.Muted)
                locationCandidate?.let{candidate->
                    Text(stringResource(R.string.m7_confirm_location),style=T.Supporting,color=C.Muted)
                    PlaceRow(stringResource(R.string.m7_current_location),candidate.address,true){select(candidate)}
                }
                LiveRideMap(locationCandidate?:saved.firstOrNull()?.point, null, emptyList(), onPick = { select(it) })
                TextButton(onClick = { manual = !manual }, enabled = !searching) { Text(stringResource(if (manual) R.string.booking_search_address else R.string.booking_enter_coordinates)) }
                saved.forEach { place -> PlaceRow(place.label, place.point.address, !searching) { select(place.point) } }
            }
        }, confirmButton = { if (manual) TextButton(onClick = { point?.let(select) }, enabled = point != null) { Text(stringResource(R.string.profile_confirm)) } },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.profile_cancel)) } })
}

@Composable
internal fun ProductCards(products: List<RideProduct>, chosen: RideProduct?, passengers: Int, busy: Boolean, choose: (RideProduct) -> Unit, previews: Map<String, VehicleFare> = emptyMap()) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(R.string.booking_choose), style = T.Title, color = C.Ink)
        Surface(color = C.Pale, shape = RoundedCornerShape(18.dp)) {
            Text(stringResource(R.string.booking_passengers, passengers), style = T.Tag, color = C.Blue, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
        }
    }
    Spacer(Modifier.height(10.dp))
    listOf("share", "go", "xl").forEach { code ->
        val product = products.singleOrNull { it.code == code }
        val enabled = product != null && product.allows(passengers) && !busy
        val name = when (code) { "share" -> "Ravu Share"; "go" -> "Ravu Go"; else -> "Ravu XL" }
        val selected = chosen?.code == code
        val background by animateColorAsState(if (selected) C.Pale else C.White, spring(stiffness = 600f), label = "ride selection")
        val outline by animateColorAsState(if (selected) C.Blue else C.Line, spring(stiffness = 600f), label = "ride outline")
        MotionSurface(onClick = { product?.let(choose) }, enabled = enabled,
            color = background, shape = RoundedCornerShape(22.dp),
            border = BorderStroke(if (selected) 2.dp else 1.dp, outline),
            modifier = Modifier.fillMaxWidth().heightIn(min = 86.dp)) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (product == null || product.vehicle == "car") {
                    Image(painterResource(R.drawable.ravu_vehicle), null, modifier = Modifier.width(70.dp).height(55.dp))
                } else {
                    Box(Modifier.width(70.dp).height(55.dp).background(C.Pale, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        Text(stringResource(if (product.vehicle == "motorcycle") R.string.booking_motorcycle else R.string.booking_tuktuk),
                            style = T.Tag.copy(fontSize = 10.sp), color = C.Blue)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(name, style = T.Label, color = C.Ink)
                    Text(if (product == null) stringResource(R.string.booking_unavailable) else stringResource(R.string.booking_max_passengers, product.maxPassengers), style = T.Supporting.copy(fontSize = 13.sp), color = C.Muted)
                    if (product?.code == "share") Text(stringResource(R.string.booking_pool_rules, product.maxCoRiders, product.maxDetourSeconds / 60), style = T.Supporting.copy(fontSize = 11.sp), color = C.Muted)
                    else if (product != null) Text(stringResource(R.string.booking_private_ride), style = T.Supporting.copy(fontSize = 12.sp), color = C.Muted)
                }
                Column(horizontalAlignment = Alignment.End) {
                    val preview = product?.id?.let(previews::get)
                    if (preview != null) {
                        Text("%,d".format(Locale.ROOT, preview.amount), style = T.Label, color = C.Ink)
                        Text("TZS", style = T.Supporting.copy(fontSize = 11.sp), color = C.Muted)
                    } else if (product != null) {
                        Text(stringResource(R.string.booking_price_pending), style = T.Supporting.copy(fontSize = 11.sp), color = C.Muted)
                    }
                    if (chosen?.code == code) RadioButton(selected = true, enabled = enabled, onClick = null)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
internal fun ReviewFare(product: RideProduct, pickup: PlacePoint, destination: PlacePoint, fare: VehicleFare, passengers: Int, scheduled: Instant?, clock: () -> Instant = Instant::now, busy: Boolean = false, attempted: Boolean = false, confirm: () -> Unit = {}, liveMap: Boolean = false) {
    var now by remember { mutableStateOf(clock()) }
    LaunchedEffect(fare.id) { while (true) { now = clock(); delay(1000) } }
    Text(stringResource(R.string.booking_vehicle_estimate), style = T.Title, color = C.Ink)
    Text("Ravu " + product.code.replaceFirstChar { it.uppercase() }, style = T.Supporting, color = C.Muted)
    if (liveMap) LiveRideMap(pickup, destination, fare.geometry)
    Spacer(Modifier.height(18.dp))
    PlaceRow(stringResource(R.string.booking_pickup), pickup.address, false, {})
    PlaceRow(stringResource(R.string.booking_where_to), destination.address, false, {})
    Spacer(Modifier.height(18.dp))
    Text(stringResource(R.string.booking_passengers, passengers), style = T.Supporting, color = C.Muted)
    scheduled?.let { Text(displaySchedule(it), style = T.Supporting) }
    Text(stringResource(R.string.wallet_payment_methods), style = T.Label, color = C.Ink)
    Text(stringResource(R.string.wallet_cash), style = T.Supporting)
    Spacer(Modifier.height(20.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(R.string.booking_vehicle_estimate), style = T.Label, modifier = Modifier.weight(1f))
        Text("TZS %,d".format(Locale.ROOT, fare.amount), style = T.Title, color = C.Navy)
    }
    Text(stringResource(R.string.booking_distance_time, fare.distanceMeters / 1000.0, fare.durationSeconds / 60), style = T.Supporting.copy(fontSize = 13.sp), color = C.Muted)
    Text(if (fare.expiresAt <= now) stringResource(R.string.booking_quote_expired) else stringResource(R.string.booking_quote_seconds, (fare.expiresAt.epochSecond - now.epochSecond).coerceAtLeast(0)), style = T.Supporting.copy(fontSize = 13.sp), color = C.Muted)
    if (fare.simulated) Text(stringResource(R.string.booking_simulated), style = T.Supporting.copy(fontSize = 13.sp), color = C.Muted)
    Spacer(Modifier.height(24.dp))
    Surface(color = C.Pale, shape = RoundedCornerShape(14.dp)) {
        Text(stringResource(R.string.booking_contract_pending), style = T.Supporting.copy(fontSize = 13.sp), modifier = Modifier.fillMaxWidth().padding(14.dp))
    }
    Spacer(Modifier.height(20.dp))
    IdentityButton(R.string.booking_confirm, enabled = !busy && fare.productId == product.id && fare.passengers == passengers && (attempted || fare.expiresAt > now), onClick = confirm)
}

private fun displaySchedule(instant: Instant) = instant.atZone(darZone).format(DateTimeFormatter.ofPattern("EEE, dd MMM HH:mm 'EAT'"))

@Composable
internal fun ScheduleForm(initial: Instant?, clock: () -> Instant = Instant::now, save: (Instant) -> Unit) {
    val context = LocalContext.current
    val start = initial?.atZone(darZone) ?: clock().atZone(darZone).plusHours(1)
    var date by remember { mutableStateOf(start.toLocalDate()) }
    var time by remember { mutableStateOf(start.toLocalTime().withSecond(0).withNano(0)) }
    val selected = ZonedDateTime.of(date, time, darZone).toInstant()
    val now = clock()
    Text(stringResource(R.string.booking_schedule_title), style = T.Title, color = C.Ink)
    Text(stringResource(R.string.booking_schedule_subtitle), style = T.Supporting, color = C.Muted)
    Spacer(Modifier.height(30.dp))
    val today = now.atZone(darZone).toLocalDate()
    val displayStart = if (date.isAfter(today.plusDays(4))) date else today
    val locale = LocalConfiguration.current.locales[0]
    Text(date.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)).uppercase(locale), style = T.Tag, color = C.Muted)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth().background(C.Surface, RoundedCornerShape(16.dp)).padding(5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(5) { offset ->
            val option = displayStart.plusDays(offset.toLong())
            val chosen = option == date
            Surface(onClick = { date = option }, enabled = !option.isAfter(today.plusDays(30)), color = if (chosen) C.Blue else C.Surface,
                shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).heightIn(min = 77.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(option.format(DateTimeFormatter.ofPattern("EEE", locale)), color = if (chosen) C.White else C.Muted, style = T.Tag.copy(fontSize = 11.sp))
                    Text(option.dayOfMonth.toString(), style = T.Title, color = if (chosen) C.White else C.Ink)
                }
            }
        }
    }
    TextButton(onClick = {
        DatePickerDialog(context, { _, y, m, d -> date = LocalDate.of(y, m + 1, d) }, date.year, date.monthValue - 1, date.dayOfMonth).apply {
            datePicker.minDate = System.currentTimeMillis()
            datePicker.maxDate = System.currentTimeMillis() + 30L * 24 * 60 * 60 * 1000
        }.show()
    }) { Text(stringResource(R.string.booking_choose_date)) }
    Spacer(Modifier.height(24.dp))
    Text(stringResource(R.string.booking_pickup_time), style = T.Label)
    OutlinedButton(onClick = {
        TimePickerDialog(context, { _, hour, minute -> time = LocalTime.of(hour, minute) }, time.hour, time.minute, true).show()
    }, modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)) { Text(time.format(DateTimeFormatter.ofPattern("HH:mm")), style = T.Heading) }
    Spacer(Modifier.height(20.dp))
    Surface(color = C.Pale, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(displaySchedule(selected), style = T.Label)
            Text(stringResource(R.string.booking_schedule_pending), style = T.Supporting.copy(fontSize = 13.sp), color = C.Muted)
        }
    }
    Spacer(Modifier.height(34.dp))
    IdentityButton(R.string.booking_save_time, selected.isAfter(now.plusSeconds(600)) && selected.isBefore(now.plusSeconds(30 * 24 * 3600L))) { save(selected) }
}
