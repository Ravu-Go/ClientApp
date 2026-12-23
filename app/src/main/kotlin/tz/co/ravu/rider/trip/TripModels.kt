package tz.co.ravu.rider.trip

import kotlinx.serialization.json.*
import tz.co.ravu.rider.booking.*
import tz.co.ravu.rider.identity.*
import java.time.Instant

internal val activeTripStatuses = setOf("scheduled", "searching", "accepted", "arrived", "in_progress", "awaiting_fare")
internal val contactTripStatuses = setOf("accepted", "arrived", "in_progress")
internal data class TripSummary(val id: String, val status: String, val destination: String, val pickup: String = "", val product: String? = null,
    val amount: Long? = null, val time: Instant? = null, val distance: Int? = null)
internal data class ActiveTrip(val id: String, val status: String, val version: Int, val epoch: Int, val driverId: String?,
    val driver: String?, val phone: String?, val plate: String?, val vehicle: String?, val product: String?,
    val pickup: PlacePoint, val destination: PlacePoint, val route: List<PlacePoint>, val pickupCode: String?,
    val etaSeconds: Int?, val distanceMeters: Int?, val quoteDistance: Int, val quoteDuration: Int,
    val driverHasPhoto: Boolean = false, val coRiderCount: Int? = null, val realtime: TripSocketConfig? = null, val riderRating: Int? = null) {
    val canContact get() = driverId != null && status in contactTripStatuses
    val canCancel get() = status in setOf("scheduled", "searching", "accepted", "arrived")
}
internal data class TripMessage(val id: String, val mine: Boolean, val body: String)
internal data class TripShare(val id: String, val url: String, val expiresAt: String)
internal data class TripIncident(val id: String, val rideId: String, val status: String)

internal fun checkedId(value: String): String = value.takeIf { it.matches(Regex("[1-9][0-9]{0,18}")) }
    ?: throw IdentityException(IdentityError.BadResponse)

internal fun readSummary(json: JsonObject, user: String): TripSummary {
    if (json.string("rider_id") != user) throw IdentityException(IdentityError.Forbidden)
    val quote = json.child("quote")
    val time = listOf("scheduled_at", "ended_at", "created_at").firstNotNullOfOrNull { json.string(it)?.let { value -> runCatching { Instant.parse(value) }.getOrNull() } }
    return TripSummary(checkedId(json.required("id")), json.required("status"), quote.required("destination_address"), quote.required("pickup_address"),
        (quote["product_rules"] as? JsonObject)?.string("code"), json.string("fare_amount")?.toLongOrNull()?.takeIf { it >= 0 }, time, quote.string("distance_meters")?.toIntOrNull())
}

internal fun readActiveTrip(data: JsonObject, user: String, id: String): ActiveTrip {
    val ride = data.child("ride")
    val summary = readSummary(ride, user)
    if (summary.id != id || summary.status !in activeTripStatuses + setOf("completed", "cancelled", "expired"))
        throw IdentityException(IdentityError.BadResponse)
    val quote = ride.child("quote")
    fun point(prefix: String) = try {
        PlacePoint(quote.required(prefix + "_address"), quote.number(prefix + "_latitude"), quote.number(prefix + "_longitude"))
    } catch (_: IllegalArgumentException) { throw IdentityException(IdentityError.BadResponse) }
    val route = (quote["route_geometry"] as? JsonArray)?.map { element ->
        val p = element as? JsonArray ?: throw IdentityException(IdentityError.BadResponse)
        if (p.size != 2) throw IdentityException(IdentityError.BadResponse)
        try { PlacePoint("Route", p[1].jsonPrimitive.double, p[0].jsonPrimitive.double) }
        catch (_: IllegalArgumentException) { throw IdentityException(IdentityError.BadResponse) }
    }.orEmpty()
    val driverId = ride.string("driver_id")?.takeIf { summary.status in contactTripStatuses }
    val driver = ((data["participants"] as? JsonObject)?.get("driver") as? JsonObject)?.takeIf { driverId != null && it.string("id") == driverId }
    val car = (data["vehicle"] as? JsonObject)?.takeIf { driver != null }
    val nav = (data["navigation"] as? JsonObject)?.takeIf { summary.status in contactTripStatuses && it.string("status") == "available" && it["position_stale"]?.jsonPrimitive?.booleanOrNull == false && it["simulated"]?.jsonPrimitive?.booleanOrNull == false }
    val code = ride.string("pickup_code")?.takeIf { summary.status in setOf("accepted", "arrived") && it.matches(Regex("[0-9]{4}")) }
    return ActiveTrip(id, summary.status, ride.integer("version"), ride.integer("channel_epoch"), driverId, driver?.string("name"),
        driver?.string("phone"), car?.string("vehicle_plate"), listOfNotNull(car?.string("vehicle_make"), car?.string("vehicle_model")).joinToString(" ").takeIf { it.isNotBlank() },
        (quote["product_rules"] as? JsonObject)?.string("code"), point("pickup"), point("destination"), route, code,
        nav?.string("eta_seconds")?.toIntOrNull()?.takeIf { it >= 0 }, nav?.string("distance_meters")?.toIntOrNull()?.takeIf { it >= 0 },
        quote.integer("distance_meters"), quote.integer("duration_seconds"),
        driverId != null && data.flag("driver_has_photo"), data.string("co_rider_count")?.toIntOrNull()?.takeIf { driverId != null && it >= 0 },
        readTripSocketConfig(data["realtime"] as? JsonObject), data.string("rider_rating")?.toIntOrNull()?.takeIf { it in 1..5 })
}

internal fun readIncident(json: JsonObject, user: String, ride: String): TripIncident {
    if (json.string("ride_id") != ride || json.string("user_id") != user) throw IdentityException(IdentityError.Forbidden)
    return TripIncident(checkedId(json.required("id")), ride, json.required("status"))
}
