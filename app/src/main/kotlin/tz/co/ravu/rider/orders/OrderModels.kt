package tz.co.ravu.rider.orders

import kotlinx.serialization.json.*
import tz.co.ravu.rider.booking.PlacePoint
import tz.co.ravu.rider.booking.integer
import tz.co.ravu.rider.booking.number
import tz.co.ravu.rider.identity.*
import tz.co.ravu.rider.trip.checkedId
import java.time.Instant
import java.time.OffsetDateTime

internal data class Branch(val id: String, val label: String, val address: String?)
internal data class Benefit(val offerId: String, val title: String, val saving: Long)
internal data class MenuItem(val id: String, val name: String, val category: String?, val price: Long, val benefit: Benefit? = null)
internal data class OrderLine(val name: String, val quantity: Int, val total: Long)
/** Whether a RAVU driver can bring it to the pin, and for how much. Without one, the business arranges the delivery itself. */
internal data class DeliveryQuote(val fee: Long?)
internal data class BasketQuote(val offerId: String?, val offerTitle: String?, val lines: List<OrderLine>, val gross: Long, val discount: Long, val total: Long, val delivery: DeliveryQuote? = null)
internal data class OrderDriver(val name: String, val phone: String?, val vehicle: String)
/** A RAVU driver's trip with an order. The driver and their position are present only while they work on it. */
internal data class OrderDelivery(val status: String, val driver: OrderDriver?, val position: PlacePoint?, val dropoff: PlacePoint, val cash: Long)
internal data class OrderSummary(val reference: String, val business: String, val status: String, val total: Long, val createdAt: Instant)
internal data class PartnerOrder(
    val reference: String, val business: String, val branch: String?, val status: String, val delivery: Boolean, val address: String?,
    val code: String?, val confirmedAt: Instant?, val lines: List<OrderLine>, val discount: Long, val total: Long, val createdAt: Instant,
    val fee: Long? = null, val driver: OrderDelivery? = null,
)

/** What the member is about to send. The app never sends prices, only the total it was shown. */
internal data class OrderDraft(val shopId: String, val branchId: String, val items: Map<String, Int>, val offerId: String?, val pin: PlacePoint?, val directions: String, val notes: String) {
    val delivery get() = pin != null
    /** The API keeps one written address of at most 500 characters; the directions are what a driver reads first. */
    val address get() = pin?.let { listOf(directions.trim(), it.address).filter(String::isNotBlank).joinToString(" · ").take(500) }
}

internal const val MAX_LINES = 30
internal const val MAX_QUANTITY = 99
internal const val MIN_DIRECTIONS = 5
/** Driver trip states in which the client still expects the order. */
internal val comingDeliveryStatuses = setOf("searching", "accepted", "at_shop", "out", "at_client")
internal val finishedOrderStatuses = setOf("completed", "rejected", "cancelled", "failed")

private fun bad(): Nothing = throw IdentityException(IdentityError.BadResponse)
private fun JsonObject.money(key: String): Long = string(key)?.toLongOrNull()?.takeIf { it >= 0 } ?: bad()
/** Benefit titles come in both languages. */
private fun JsonObject.localized(key: String, locale: String): String = child(key).let { it.string(locale) ?: it.required("en") }
private fun JsonObject.rows(key: String): List<JsonObject> = (get(key) as? JsonArray ?: bad()).map { it as? JsonObject ?: bad() }
/** Order times end in "+00:00". Instant.parse only accepts "Z" on older Android versions, and tests on a newer JDK cannot show that. */
private fun JsonObject.moment(key: String): Instant? = string(key)?.let { value -> runCatching { OffsetDateTime.parse(value).toInstant() }.getOrElse { bad() } }
private fun JsonObject.time(key: String): Instant = moment(key) ?: bad()
internal fun checkedReference(value: String): String = value.takeIf { it.matches(Regex("[A-Z]{3}-[A-Z0-9]{8}")) } ?: bad()

/** Branches come primary first. */
internal fun readBranches(shop: JsonObject, shopId: String): List<Branch> {
    if (shop.string("id") != shopId) bad()
    return shop.rows("locations").map { Branch(checkedId(it.required("id")), it.required("label"), it.string("address")) }
}

/** Services and products without a price cannot go in a basket, so they are left out. */
internal fun readMenu(data: JsonObject, shopId: String, branchId: String, locale: String): List<MenuItem> {
    if (data.child("business").string("id") != shopId || data.child("location").string("id") != branchId) bad()
    return data.rows("offerings").filter { it.string("kind") == "product" && it.string("price_tzs") != null }.map { row ->
        val benefit = (row["member_benefit"] as? JsonObject)?.let { Benefit(checkedId(it.required("offer_id")), it.localized("title", locale), it.money("saving_tzs")) }
        MenuItem(checkedId(row.required("id")), row.required("name"), row.string("category"), row.money("price_tzs"), benefit)
    }
}

private fun readLines(data: JsonObject) = data.rows("items").map { OrderLine(it.required("name"), it.integer("quantity"), it.money("total_tzs")) }

internal fun readBasketQuote(data: JsonObject, locale: String): BasketQuote {
    if (data.string("currency") != "TZS") bad()
    val offer = data["offer"] as? JsonObject
    return BasketQuote(offer?.let { checkedId(it.required("id")) }, offer?.localized("title", locale), readLines(data), data.money("gross_tzs"), data.money("discount_tzs"), data.money("total_tzs"),
        (data["delivery"] as? JsonObject)?.let { DeliveryQuote(if (it.flag("available") == true) it.money("fee_tzs") else null) })
}

private fun JsonObject.point(label: String) = PlacePoint(label, number("latitude"), number("longitude"))

private fun readDelivery(data: JsonObject): OrderDelivery {
    val driver = (data["driver"] as? JsonObject)?.let { row ->
        val model = listOfNotNull(row.string("vehicle_make"), row.string("vehicle_model")).joinToString(" ")
        OrderDriver(row.required("name"), row.string("phone"), listOfNotNull(model.ifBlank { null }, row.string("vehicle_plate")).joinToString(", "))
    }
    return OrderDelivery(data.required("status"), driver, (data["position"] as? JsonObject)?.point("driver"), data.child("dropoff").point("dropoff"), data.money("cash_to_collect_tzs"))
}

/** Null for a service booking, which this app does not list yet. */
internal fun readOrderSummary(row: JsonObject): OrderSummary? {
    if (row.string("type") != "product_order") return null
    return OrderSummary(checkedReference(row.required("reference")), row.required("business"), row.required("status"), row.money("total_tzs"), row.time("created_at"))
}

internal fun readOrder(data: JsonObject): PartnerOrder {
    if (data.string("type") != "product_order" || data.string("currency") != "TZS") bad()
    val code = data.string("delivery_code")
    if (code != null && !code.matches(Regex("[0-9]{4}"))) bad()
    return PartnerOrder(checkedReference(data.required("reference")), data.child("business").required("name"), (data["location"] as? JsonObject)?.string("label"),
        data.required("status"), data.string("fulfilment") == "delivery", data.string("delivery_address"), code, data.moment("delivery_confirmed_at"),
        readLines(data), data.money("discount_tzs"), data.money("total_tzs"), data.time("created_at"),
        data["delivery_fee_tzs"]?.takeUnless { it is JsonNull }?.let { data.money("delivery_fee_tzs") }, (data["delivery"] as? JsonObject)?.let(::readDelivery))
}

/** An order takes one benefit, so offer the one that saves most on this basket. The server decides whether it applies. */
internal fun bestOffer(menu: List<MenuItem>, basket: Map<String, Int>): String? = menu
    .filter { it.benefit != null && (basket[it.id] ?: 0) > 0 }
    .groupBy { requireNotNull(it.benefit).offerId }
    .maxByOrNull { (_, items) -> items.sumOf { requireNotNull(it.benefit).saving * basket.getValue(it.id) } }?.key

internal fun changeQuantity(basket: Map<String, Int>, id: String, by: Int): Map<String, Int> {
    val next = ((basket[id] ?: 0) + by).coerceIn(0, MAX_QUANTITY)
    return when {
        next == 0 -> basket - id
        id !in basket && basket.size >= MAX_LINES -> basket
        else -> basket + (id to next)
    }
}

internal fun basketBody(shopId: String, branchId: String, items: Map<String, Int>, offerId: String?): JsonObject = buildJsonObject {
    put("shop_id", checkedId(shopId).toLong()); put("location_id", checkedId(branchId).toLong())
    offerId?.let { put("offer_id", checkedId(it).toLong()) }
    putJsonArray("items") { items.forEach { (id, quantity) -> addJsonObject { put("offering_id", checkedId(id).toLong()); put("quantity", quantity) } } }
}

/** With the pin, the server also answers what a driver charges to bring it there. */
internal fun quoteBody(shopId: String, branchId: String, items: Map<String, Int>, offerId: String?, pin: PlacePoint?): JsonObject = buildJsonObject {
    basketBody(shopId, branchId, items, offerId).forEach { (name, value) -> put(name, value) }
    pin?.let { put("fulfilment", "delivery"); put("delivery_latitude", it.latitude); put("delivery_longitude", it.longitude) }
}

internal fun orderBody(draft: OrderDraft, expectedTotal: Long, expectedFee: Long?): JsonObject = buildJsonObject {
    basketBody(draft.shopId, draft.branchId, draft.items, draft.offerId).forEach { (name, value) -> put(name, value) }
    put("fulfilment", if (draft.delivery) "delivery" else "collection")
    draft.pin?.let { put("delivery_address", draft.address); put("delivery_latitude", it.latitude); put("delivery_longitude", it.longitude); put("expected_delivery_fee_tzs", expectedFee) }
    if (draft.notes.isNotBlank()) put("notes", draft.notes.trim())
    put("expected_total_tzs", expectedTotal)
}
