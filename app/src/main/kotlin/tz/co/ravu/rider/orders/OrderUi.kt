package tz.co.ravu.rider.orders

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tz.co.ravu.rider.R
import tz.co.ravu.rider.account.formatDate
import tz.co.ravu.rider.account.tzs
import tz.co.ravu.rider.booking.LiveRideMap
import tz.co.ravu.rider.booking.PlacePoint
import tz.co.ravu.rider.booking.PlaceRow
import tz.co.ravu.rider.booking.PointPicker
import tz.co.ravu.rider.booking.SavedPlace
import tz.co.ravu.rider.designsystem.RavuIcons
import tz.co.ravu.rider.ecosystem.Partner
import tz.co.ravu.rider.identity.*
import java.util.UUID
import tz.co.ravu.rider.designsystem.RavuColors as C
import tz.co.ravu.rider.designsystem.RavuType as T

private const val REFRESH_MS = 20_000L
/** While a driver is on the way, their place on the map should keep up. */
private const val DRIVER_REFRESH_MS = 8_000L

private class OrderOperation {
    var busy by mutableStateOf(false)
    var error by mutableStateOf<IdentityException?>(null)
}

@Composable
private fun rememberOrderOperation(sessionLost: () -> Unit): Pair<OrderOperation, (suspend () -> Unit) -> Unit> {
    val state = remember { OrderOperation() }
    val scope = rememberCoroutineScope()
    val run: (suspend () -> Unit) -> Unit = { action ->
        if (!state.busy) {
            state.busy = true; state.error = null
            scope.launch {
                try { action() } catch (e: IdentityException) { if (e.endsSession()) sessionLost() else state.error = e } finally { state.busy = false }
            }
        }
    }
    return state to run
}

private fun IdentityException.endsSession() = reason in setOf(IdentityError.SessionLost, IdentityError.Unauthorized, IdentityError.Storage)

/** What went wrong in the rider's language. The server's own message is English only. */
@StringRes
internal fun orderError(code: String?): Int? = when {
    code == null -> null
    code == "price_changed" -> R.string.order_error_price
    code == "business_unavailable" -> R.string.order_error_business
    code == "offering_not_at_branch" || code == "offering_unavailable" || code == "offering_unpriced" || code == "offering_not_in_business" -> R.string.order_error_item
    code == "invalid_branch" -> R.string.order_error_branch
    else -> null
}

@Composable private fun Body(text: String, modifier: Modifier = Modifier) = Text(text, style = T.Supporting, color = C.Muted, modifier = modifier)
@Composable private fun Heading(text: String) = Text(text, style = T.Title, color = C.Ink)
@Composable private fun Gap(size: Int = 16) = Spacer(Modifier.height(size.dp))

@Composable
private fun OrderNotice(state: OrderOperation) {
    val known = orderError(state.error?.code)
    if (known != null) Text(stringResource(known), style = T.Supporting, color = C.Error, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
    else IdentityNoticeView(state.error?.reason, null)
    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable
private fun Amount(label: String, value: String, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = if (strong) T.Emphasis else T.Supporting, color = if (strong) C.Ink else C.Muted, modifier = Modifier.weight(1f))
        Text(value, style = if (strong) T.Emphasis else T.Supporting, color = C.Ink)
    }
}

@Composable
private fun Choice(title: String, body: String, chosen: Boolean, enabled: Boolean, choose: () -> Unit) {
    Surface(color = if (chosen) C.Pale else C.White, shape = RoundedCornerShape(16.dp), border = BorderStroke(if (chosen) 2.dp else 1.dp, if (chosen) C.Blue else C.Line),
        modifier = Modifier.fillMaxWidth().selectable(selected = chosen, enabled = enabled, role = Role.RadioButton, onClick = choose)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title, style = T.Emphasis, color = C.Ink); Body(body) }
            RadioButton(selected = chosen, onClick = null, enabled = enabled)
        }
    }
    Gap(10)
}

private enum class OrderStep { Branch, Menu, Checkout }

@Composable
internal fun OrderFlow(partner: Partner, repo: IdentityRepository, sessionLost: () -> Unit, close: () -> Unit) {
    val shop = partner.shopId ?: return
    val (op, run) = rememberOrderOperation(sessionLost)
    val locale = LocalConfiguration.current.locales[0].language
    var branches by remember { mutableStateOf<List<Branch>?>(null) }
    var branch by remember { mutableStateOf<Branch?>(null) }
    var menu by remember { mutableStateOf<List<MenuItem>?>(null) }
    var basket by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var step by remember { mutableStateOf(OrderStep.Branch) }
    var quote by remember { mutableStateOf<BasketQuote?>(null) }
    var delivery by remember { mutableStateOf(true) }
    var pin by remember { mutableStateOf<PlacePoint?>(null) }
    var directions by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var places by remember { mutableStateOf<List<SavedPlace>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }
    var placed by rememberSaveable { mutableStateOf<String?>(null) }

    fun open(choice: Branch) = run {
        menu = repo.menu(shop, choice.id, locale)
        if (branch?.id != choice.id) { basket = emptyMap(); quote = null }
        branch = choice; step = OrderStep.Menu
    }
    fun load() = run {
        val found = repo.branches(shop)
        branches = found
        found.singleOrNull()?.let { only -> menu = repo.menu(shop, only.id, locale); branch = only; step = OrderStep.Menu }
    }
    suspend fun price(at: Branch) {
        val offer = bestOffer(menu.orEmpty(), basket)
        val to = pin.takeIf { delivery }
        quote = try { repo.quoteBasket(shop, at.id, basket, offer, to, locale) } catch (e: IdentityException) {
            // A benefit can have its own conditions, such as a minimum spend. The order itself is still fine without it.
            if (offer != null && e.code?.startsWith("offer_") == true) repo.quoteBasket(shop, at.id, basket, null, to, locale) else throw e
        }
    }
    /** The fee belongs to the old place, so it goes before the new one is asked for. */
    fun reprice() { quote = quote?.copy(delivery = null); branch?.let { at -> run { price(at) } } }
    fun back() {
        if (op.busy) return
        op.error = null
        when {
            step == OrderStep.Checkout -> { step = OrderStep.Menu; quote = null }
            step == OrderStep.Menu && (branches?.size ?: 0) > 1 -> step = OrderStep.Branch
            else -> close()
        }
    }

    placed?.let { reference -> OrderPage(reference, repo, sessionLost, close); return }
    LaunchedEffect(Unit) { load() }
    BackHandler { back() }
    val shown = quote
    val at = branch
    val draft = if (at == null) null else OrderDraft(shop, at.id, basket, shown?.offerId, pin.takeIf { delivery }, directions, notes)
    // One key for one exact order, so a retry after a lost reply returns that order instead of placing a second one.
    val key = remember(draft, shown?.total, shown?.delivery) { UUID.randomUUID().toString() }

    IdentityPage(if (step == OrderStep.Checkout) R.string.order_checkout else R.string.order_start, { back() }) {
        Heading(partner.name)
        if (at != null && step != OrderStep.Branch) Body(at.label)
        OrderNotice(op); Gap(12)
        when (step) {
            OrderStep.Branch -> {
                val found = branches
                if (found == null) { if (!op.busy) IdentityButton(R.string.retry) { load() } }
                else if (found.isEmpty()) Body(stringResource(R.string.order_error_business))
                else {
                    Body(stringResource(R.string.order_choose_branch)); Gap(12)
                    found.forEach { choice -> PlaceRow(choice.label, choice.address.orEmpty(), !op.busy) { open(choice) }; Gap(10) }
                }
            }
            OrderStep.Menu -> MenuContent(menu.orEmpty(), basket, !op.busy, { id, by -> basket = changeQuantity(basket, id, by) }) {
                run { price(requireNotNull(at)); places = try { repo.savedPlaces() } catch (e: IdentityException) { if (e.endsSession()) throw e else emptyList() }; step = OrderStep.Checkout }
            }
            OrderStep.Checkout -> if (shown != null && draft != null) CheckoutContent(shown, delivery, pin, directions, notes, !op.busy,
                { delivery = it; if (it && pin != null) reprice() }, { picking = true }, { directions = it }, { notes = it }, { reprice() }) {
                run {
                    try { placed = repo.placeOrder(draft, shown.total, shown.delivery?.fee, key).reference }
                    catch (e: IdentityException) { if (e.code == "price_changed") price(requireNotNull(at)); throw e }
                }
            }
        }
    }
    if (picking) PointPicker(places, { pin = it; picking = false; reprice() }, { picking = false })
}

@Composable
internal fun ColumnScope.MenuContent(menu: List<MenuItem>, basket: Map<String, Int>, enabled: Boolean, change: (String, Int) -> Unit, review: () -> Unit) {
    if (menu.isEmpty()) { Body(stringResource(R.string.order_empty_menu)); return }
    menu.groupBy { it.category.orEmpty() }.forEach { (category, items) ->
        if (category.isNotBlank()) { Text(category.replace('_', ' ').replaceFirstChar { it.uppercase() }, style = T.Label, color = C.Muted); Gap(8) }
        items.forEach { item -> MenuRow(item, basket[item.id] ?: 0, enabled) { change(item.id, it) }; Gap(10) }
        Gap(8)
    }
    val subtotal = menu.sumOf { it.price * (basket[it.id] ?: 0) }
    Amount(stringResource(R.string.order_subtotal), tzs(subtotal), true); Gap(8)
    IdentityButton(R.string.order_review, enabled && basket.isNotEmpty(), review)
    Gap()
}

@Composable
private fun MenuRow(item: MenuItem, quantity: Int, enabled: Boolean, change: (Int) -> Unit) {
    val add = stringResource(R.string.order_add, item.name)
    val remove = stringResource(R.string.order_remove, item.name)
    Surface(color = C.White, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, if (quantity > 0) C.Blue else C.Line), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(item.name, style = T.Emphasis, color = C.Ink)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Body(tzs(item.price))
                    item.benefit?.let { Text(stringResource(R.string.order_member_saving, tzs(it.saving)), style = T.Tag, color = C.Success) }
                }
                if (quantity > 0) {
                    OutlinedButton(onClick = { change(-1) }, enabled = enabled, contentPadding = PaddingValues(6.dp), modifier = Modifier.size(48.dp).semantics { contentDescription = remove }) { Text("−") }
                    Text(quantity.toString(), style = T.Emphasis, color = C.Ink)
                }
                OutlinedButton(onClick = { change(1) }, enabled = enabled && quantity < MAX_QUANTITY, contentPadding = PaddingValues(6.dp), modifier = Modifier.size(48.dp).semantics { contentDescription = add }) { Text("+") }
            }
        }
    }
}

@Composable
internal fun ColumnScope.CheckoutContent(quote: BasketQuote, delivery: Boolean, pin: PlacePoint?, directions: String, notes: String, enabled: Boolean,
                                         setDelivery: (Boolean) -> Unit, pickPin: () -> Unit, setDirections: (String) -> Unit, setNotes: (String) -> Unit, askFee: () -> Unit, place: () -> Unit) {
    Choice(stringResource(R.string.order_delivery), stringResource(R.string.order_delivery_help), delivery, enabled) { setDelivery(true) }
    Choice(stringResource(R.string.order_collection), stringResource(R.string.order_collection_help), !delivery, enabled) { setDelivery(false) }
    if (delivery) {
        PlaceRow(stringResource(R.string.order_pin), pin?.address ?: stringResource(R.string.order_pin_choose), enabled, pickPin); Gap(12)
        OutlinedTextField(directions, { if (it.length <= 200) setDirections(it) }, label = { Text(stringResource(R.string.order_directions)) }, supportingText = { Text(stringResource(R.string.order_directions_help)) },
            enabled = enabled, modifier = Modifier.fillMaxWidth()); Gap(8)
    }
    OutlinedTextField(notes, { if (it.length <= 1000) setNotes(it) }, label = { Text(stringResource(R.string.order_notes)) }, enabled = enabled, modifier = Modifier.fillMaxWidth()); Gap()
    quote.lines.forEach { Amount("${it.quantity} × ${it.name}", tzs(it.total)) }
    if (quote.discount > 0) Amount(quote.offerTitle ?: stringResource(R.string.order_saving), stringResource(R.string.order_saved, tzs(quote.discount)))
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = C.Line)
    val fee = quote.delivery?.fee.takeIf { delivery }
    Amount(stringResource(R.string.order_total), tzs(quote.total), fee == null)
    if (fee != null) { Amount(stringResource(R.string.order_fee), tzs(fee)); Amount(stringResource(R.string.order_cash), tzs(quote.total + fee), true) }
    Body(stringResource(when {
        !delivery -> R.string.order_pay_collection
        pin == null -> R.string.order_fee_pin
        quote.delivery == null -> R.string.order_fee_checking
        fee == null -> R.string.order_pay_delivery
        else -> R.string.order_pay_driver
    })); Gap()
    if (delivery && pin != null && quote.delivery == null) { IdentityButton(R.string.order_fee_ask, enabled, askFee); Gap(8) }
    IdentityButton(R.string.order_place, enabled && (!delivery || (pin != null && quote.delivery != null && directions.trim().length >= MIN_DIRECTIONS)), place)
    Gap()
}

@StringRes
internal fun orderStatus(status: String): Int = when (status) {
    "pending" -> R.string.order_status_pending
    "accepted" -> R.string.order_status_accepted
    "preparing" -> R.string.order_status_preparing
    "ready_for_collection" -> R.string.order_status_ready
    "out_for_delivery" -> R.string.order_status_out
    "completed" -> R.string.order_status_completed
    "rejected" -> R.string.order_status_rejected
    "cancelled" -> R.string.order_status_cancelled
    "failed" -> R.string.order_status_failed
    else -> R.string.order_status_other
}

/** A driver's progress says more than the order's own status while they are on it. */
@StringRes
private fun progress(order: PartnerOrder): Int = when (order.driver?.status) {
    "searching" -> R.string.order_driver_searching
    "accepted" -> R.string.order_driver_accepted
    "at_shop" -> R.string.order_driver_at_shop
    "at_client" -> R.string.order_driver_at_client
    "returning" -> R.string.order_driver_returning
    else -> orderStatus(order.status)
}

@Composable
internal fun OrderPage(reference: String, repo: IdentityRepository, sessionLost: () -> Unit, close: () -> Unit) {
    var order by remember(reference) { mutableStateOf<PartnerOrder?>(null) }
    var error by remember(reference) { mutableStateOf<IdentityError?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    BackHandler { close() }
    LaunchedEffect(reference, attempt, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (order?.status !in finishedOrderStatuses) {
                try { order = repo.order(reference); error = null } catch (e: IdentityException) {
                    if (e.endsSession()) { sessionLost(); return@repeatOnLifecycle }
                    error = e.reason
                }
                delay(if (order?.driver?.driver != null) DRIVER_REFRESH_MS else REFRESH_MS)
            }
        }
    }
    IdentityPage(R.string.order_title, close) {
        IdentityNoticeView(error, null)
        val current = order
        if (current != null) OrderContent(current)
        else if (error != null) IdentityButton(R.string.retry) { error = null; attempt++ }
        else LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
internal fun ColumnScope.OrderContent(order: PartnerOrder, liveMap: Boolean = true) {
    val locale = LocalConfiguration.current.locales[0]
    Heading(order.business)
    Body(listOfNotNull(order.reference, order.branch, formatDate(order.createdAt, locale)).joinToString(" · ")); Gap(12)
    Surface(color = C.Pale, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(if (order.status == "completed") RavuIcons.Check else RavuIcons.Clock, null, tint = C.Blue)
            Text(stringResource(progress(order)), style = T.Emphasis, color = C.Ink)
        }
    }
    Gap(12)
    if (order.code != null) {
        Surface(color = C.Navy, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.order_code), style = T.Label, color = C.White)
                Text(order.code, style = T.Title.copy(fontSize = 44.sp, lineHeight = 52.sp, letterSpacing = 8.sp), color = C.White)
                Text(stringResource(R.string.order_code_help), style = T.Supporting, color = C.White, textAlign = TextAlign.Center)
            }
        }
        Gap()
    } else if (order.delivery && order.status !in finishedOrderStatuses && order.driver?.status != "returning") { Body(stringResource(R.string.order_code_later)); Gap() }
    order.driver?.let { trip ->
        trip.driver?.let { DriverRow(it); Gap(12) }
        if (trip.status == "out" && trip.position != null) { LiveRideMap(null, trip.dropoff, emptyList(), enabled = liveMap, driver = trip.position); Body(stringResource(R.string.order_driver_map)); Gap(12) }
        if (trip.status in comingDeliveryStatuses) { Amount(stringResource(R.string.order_cash), tzs(trip.cash), true); Body(stringResource(R.string.order_pay_driver)); Gap() }
    }
    order.confirmedAt?.let { Body(stringResource(R.string.order_confirmed, formatDate(it, locale))); Gap() }
    Text(stringResource(if (order.delivery) R.string.order_delivery else R.string.order_collection), style = T.Label, color = C.Ink)
    if (order.delivery) order.address?.let { Body(it) }
    Gap(12)
    order.lines.forEach { Amount("${it.quantity} × ${it.name}", tzs(it.total)) }
    if (order.discount > 0) Amount(stringResource(R.string.order_saving), stringResource(R.string.order_saved, tzs(order.discount)))
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = C.Line)
    Amount(stringResource(R.string.order_total), tzs(order.total), true)
    order.fee?.let { Amount(stringResource(R.string.order_fee), tzs(it)) }
    Gap()
}

@Composable
private fun DriverRow(driver: OrderDriver) {
    val context = LocalContext.current
    Surface(color = C.White, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, C.Line), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) { Text(driver.name, style = T.Emphasis, color = C.Ink); if (driver.vehicle.isNotBlank()) Body(driver.vehicle) }
            driver.phone?.takeIf { it.matches(Regex("[+0-9]{7,16}")) }?.let { number ->
                Surface(color = C.Pale, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(56.dp, 48.dp), onClick = { try { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))) } catch (_: ActivityNotFoundException) { /* No dialler on this device. */ } }) {
                    Box(contentAlignment = Alignment.Center) { Icon(RavuIcons.Phone, stringResource(R.string.order_driver_call), tint = C.Blue) }
                }
            }
        }
    }
}

@Composable
internal fun OrdersFlow(repo: IdentityRepository, sessionLost: () -> Unit, close: () -> Unit) {
    val (op, run) = rememberOrderOperation(sessionLost)
    var orders by remember { mutableStateOf<List<OrderSummary>?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    fun load() = run { orders = repo.orders() }
    // Reload on the way back too: an order may have moved on while it was open.
    LaunchedEffect(selected) { if (selected == null) load() }
    selected?.let { reference -> OrderPage(reference, repo, sessionLost) { selected = null }; return }
    BackHandler { close() }
    IdentityPage(R.string.order_mine, close) {
        OrderNotice(op); Gap(12)
        val rows = orders
        if (rows == null) { if (!op.busy) IdentityButton(R.string.retry) { load() } }
        else OrdersContent(rows) { selected = it }
    }
}

@Composable
internal fun ColumnScope.OrdersContent(rows: List<OrderSummary>, open: (String) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    if (rows.isEmpty()) Body(stringResource(R.string.order_none))
    rows.forEach { row ->
        Surface(onClick = { open(row.reference) }, color = C.White, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, C.Line), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(row.business, style = T.Emphasis, color = C.Ink)
                    Text(stringResource(orderStatus(row.status)), style = T.Label, color = if (row.status in finishedOrderStatuses) C.Muted else C.Blue)
                    Body(tzs(row.total) + " · " + formatDate(row.createdAt, locale))
                }
                Icon(RavuIcons.Chevron, null, tint = C.Blue)
            }
        }
        Gap(10)
    }
}
