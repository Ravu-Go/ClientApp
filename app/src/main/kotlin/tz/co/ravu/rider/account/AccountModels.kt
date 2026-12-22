package tz.co.ravu.rider.account

import kotlinx.serialization.json.*
import tz.co.ravu.rider.booking.*
import tz.co.ravu.rider.identity.*
import tz.co.ravu.rider.trip.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class RideReceipt(val rideId: String, val amount: Long, val paid: Boolean, val collectedAt: Instant?, val endedAt: Instant,
    val distance: Int, val estimateSeconds: Int, val durationSeconds: Int?, val driverName: String?)
internal data class AccountNotice(val id: String, val type: String, val title: String, val body: String, val read: Boolean, val createdAt: Instant, val rideId: String?)
internal data class SupportCase(val id: String, val subject: String, val category: String, val status: String, val createdAt: Instant)
internal data class CaseMessage(val body: String, val mine: Boolean, val createdAt: Instant)
internal data class CaseDetail(val ticket: SupportCase, val messages: List<CaseMessage>)
internal data class ClosureProof(val challenge: Challenge, val version: Int)
internal val preferenceKeys = listOf("trip_updates", "receipts", "reminders", "offers")

internal fun JsonObject.instant(key: String): Instant = try { Instant.parse(required(key)) } catch (_: RuntimeException) { throw IdentityException(IdentityError.BadResponse) }
internal fun JsonObject.amount(key: String): Long = string(key)?.toLongOrNull()?.takeIf { it >= 0 } ?: throw IdentityException(IdentityError.BadResponse)
internal fun readReceipt(data: JsonObject, id: String): RideReceipt {
    if (data.string("ride_id") != id || data.string("currency") != "TZS" || data.string("payment_method") != "cash_direct_to_driver" || data.amount("commission_amount") != 0L || data.amount("driver_amount") != data.amount("fare_amount")) throw IdentityException(IdentityError.BadResponse)
    val collected = data.string("fare_collected_at")?.let { data.instant("fare_collected_at") }
    return RideReceipt(id, data.amount("fare_amount"), collected != null, collected, data.instant("ended_at"),
        data.integer("estimated_distance_meters"), data.integer("estimated_duration_seconds"), data.string("trip_duration_seconds")?.toIntOrNull(), data.string("driver_name"))
}
internal fun readNotice(data: JsonObject, user: String, locale: String): AccountNotice {
    if (data.string("user_id") != user) throw IdentityException(IdentityError.Forbidden)
    fun localized(key: String): String = data.child(key).string(locale) ?: data.child(key).required("en")
    val ride = (data["data"] as? JsonObject)?.string("ride_id")?.takeIf { it.matches(Regex("[1-9][0-9]{0,18}")) }
    return AccountNotice(checkedId(data.required("id")), data.required("type"), localized("title"), localized("body"), data.string("read_at") != null, data.instant("created_at"), ride)
}
internal fun readCase(data: JsonObject, user: String): SupportCase {
    if (data.string("user_id") != user) throw IdentityException(IdentityError.Forbidden)
    return SupportCase(checkedId(data.required("id")), data.required("subject"), data.required("category"), data.required("status"), data.instant("created_at"))
}
internal fun readCaseDetail(data: JsonObject, user: String, id: String): CaseDetail {
    val ticket = readCase(data.child("ticket"), user)
    if (ticket.id != id) throw IdentityException(IdentityError.Forbidden)
    return CaseDetail(ticket, (data["messages"] as? JsonArray ?: throw IdentityException(IdentityError.BadResponse)).map {
        val entry = it.jsonObject
        if (entry.string("support_ticket_id") != id || entry.flag("internal")) throw IdentityException(IdentityError.Forbidden)
        CaseMessage(entry.required("body"), entry.string("user_id") == user, entry.instant("created_at"))
    })
}
internal fun readPreferences(data: JsonObject): Map<String, Boolean> = preferenceKeys.associateWith { key -> (data[key] as? JsonPrimitive)?.booleanOrNull ?: throw IdentityException(IdentityError.BadResponse) }
internal fun formatDate(time: Instant, locale: Locale): String = DateTimeFormatter.ofPattern("d MMM yyyy · h:mm a", locale).withZone(ZoneId.of("Africa/Dar_es_Salaam")).format(time)
internal fun tzs(amount: Long): String = "TZS " + String.format(Locale.US, "%,d", amount)
