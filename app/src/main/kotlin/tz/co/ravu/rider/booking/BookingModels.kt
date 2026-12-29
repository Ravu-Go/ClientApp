package tz.co.ravu.rider.booking

import kotlinx.serialization.json.*
import tz.co.ravu.rider.identity.*
import java.time.Instant

data class OperatingArea(val id: String, val code: String, val english: String, val swahili: String) {
    fun name(language: String) = if (language == "sw") swahili else english
}

data class RideProduct(val code: String, val vehicle: String, val capacity: Int, val maxPassengers: Int,
                       val maxCoRiders: Int, val maxDetourSeconds: Int, val pickupDistanceMeters: Int, val id: String = "") {
    fun allows(passengers: Int) = passengers in 1..maxPassengers
}

data class PlacePoint(val address: String, val latitude: Double, val longitude: Double) {
    init {
        require(address.isNotBlank() && address.length <= 255)
        require(latitude.isFinite() && latitude in -90.0..90.0 && longitude.isFinite() && longitude in -180.0..180.0)
    }
}

data class SavedPlace(val id: String, val label: String, val point: PlacePoint)

data class VehicleFare(val id: String, val amount: Long, val distanceMeters: Int, val durationSeconds: Int,
                       val expiresAt: Instant, val simulated: Boolean, val productId: String? = null, val passengers: Int = 1, val geometry: List<PlacePoint> = emptyList())

data class BookingReceipt(val id: String, val status: String)

internal fun JsonObject.integer(key: String): Int =
    (get(key) as? JsonPrimitive)?.intOrNull ?: throw IdentityException(IdentityError.BadResponse)

internal fun JsonObject.number(key: String): Double =
    (get(key) as? JsonPrimitive)?.doubleOrNull ?: throw IdentityException(IdentityError.BadResponse)

internal fun readArea(json: JsonObject): OperatingArea? {
    if (!json.flag("active")) return null
    val code = json.required("code")
    if (!code.matches(Regex("[A-Za-z0-9_-]{1,50}"))) throw IdentityException(IdentityError.BadResponse)
    val names = json.child("name")
    return OperatingArea(json.required("id"), code, names.required("en"), names.required("sw"))
}

internal fun readProduct(json: JsonObject, area: OperatingArea): RideProduct? {
    if (!json.flag("active") || json.string("operating_area_id") != area.id) return null
    val code = json.required("code")
    val vehicle = json.required("vehicle_type")
    val capacity = json.integer("capacity")
    val max = json.integer("max_passengers_per_booking")
    val coRiders = json.integer("max_co_riders")
    val detour = json.integer("max_detour_seconds")
    val distance = json.integer("max_pickup_distance_meters")
    if (code !in setOf("share", "go", "xl") || vehicle !in setOf("car", "tuktuk", "motorcycle") ||
        capacity !in 1..20 || max !in 1..capacity || coRiders !in 0..19 || detour !in 0..7200 || distance !in 1..50000 ||
        code != "share" && (coRiders != 0 || detour != 0)) throw IdentityException(IdentityError.BadResponse)
    return RideProduct(code, vehicle, capacity, max, coRiders, detour, distance, json.required("id"))
}

internal fun readPlace(json: JsonObject, userId: String): SavedPlace {
    if (json.string("user_id") != userId) throw IdentityException(IdentityError.Forbidden)
    val id = json.required("id")
    if (!id.matches(Regex("[0-9]+"))) throw IdentityException(IdentityError.BadResponse)
    return try {
        SavedPlace(id, json.required("label"), PlacePoint(json.required("address"), json.number("latitude"), json.number("longitude")))
    } catch (_: IllegalArgumentException) { throw IdentityException(IdentityError.BadResponse) }
}

internal fun readFare(json: JsonObject, userId: String, pickup: PlacePoint, destination: PlacePoint): VehicleFare {
    if (json.string("user_id") != userId || json.string("currency") != "TZS" ||
        json.string("pickup_address") != pickup.address || json.string("destination_address") != destination.address ||
        kotlin.math.abs(json.number("pickup_latitude") - pickup.latitude) > 0.00001 ||
        kotlin.math.abs(json.number("pickup_longitude") - pickup.longitude) > 0.00001 ||
        kotlin.math.abs(json.number("destination_latitude") - destination.latitude) > 0.00001 ||
        kotlin.math.abs(json.number("destination_longitude") - destination.longitude) > 0.00001) throw IdentityException(IdentityError.BadResponse)
    val amount = (json["amount"] as? JsonPrimitive)?.longOrNull ?: throw IdentityException(IdentityError.BadResponse)
    val distance = json.integer("distance_meters")
    val duration = json.integer("duration_seconds")
    if (amount < 0 || distance < 0 || duration < 0) throw IdentityException(IdentityError.BadResponse)
    val geometry = (json["route_geometry"] as? JsonArray)?.map { point ->
        val coords = point as? JsonArray ?: throw IdentityException(IdentityError.BadResponse)
        if (coords.size != 2) throw IdentityException(IdentityError.BadResponse)
        try { PlacePoint("Route", coords[1].jsonPrimitive.double, coords[0].jsonPrimitive.double) }
        catch (_: IllegalArgumentException) { throw IdentityException(IdentityError.BadResponse) }
    }.orEmpty()
    return try { VehicleFare(json.required("id"), amount, distance, duration, Instant.parse(json.required("expires_at")), json.flag("simulated"),
        json.string("ride_product_id"), json.string("passenger_count")?.toIntOrNull() ?: 1, geometry) }
    catch (_: java.time.format.DateTimeParseException) { throw IdentityException(IdentityError.BadResponse) }
}
