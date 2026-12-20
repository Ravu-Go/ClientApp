package tz.co.ravu.rider.identity

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Instant
import tz.co.ravu.rider.booking.*
import java.util.concurrent.TimeUnit

/** Only constructed from EndpointPolicy in the running app. Tests use a local MockWebServer. */
class RiderApi(private val base: HttpUrl?, client: OkHttpClient = OkHttpClient()) {
    private val http = client.newBuilder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(15, TimeUnit.SECONDS).build()
    private val jsonMedia = "application/json".toMediaType()

    private fun request(method: String, path: String, token: String?, body: RequestBody?, query: Map<String, String> = emptyMap(), key: String? = null): Request {
        val url = base?.newBuilder()?.apply { path.split('/').forEach { addPathSegment(it) }; query.forEach { (name, value) -> addQueryParameter(name, value) } }?.build()
            ?: throw IdentityException(IdentityError.Unconfigured)
        return Request.Builder().url(url).header("Accept", "application/json")
            .header("User-Agent", "RavuRider/0.3.0").apply {
                token?.let { header("Authorization", "Bearer $it") }
                key?.let { header("Idempotency-Key", it) }
            }.method(method, body).build()
    }

    private fun failure(response: Response): IdentityException {
        val kind = when (response.code) {
            401 -> IdentityError.Unauthorized
            403 -> if (response.header("cf-mitigated") == "challenge") IdentityError.Unavailable else IdentityError.Forbidden
            422, 409 -> IdentityError.Invalid
            429 -> IdentityError.RateLimited
            else -> IdentityError.Unavailable
        }
        return IdentityException(kind, response.header("Retry-After")?.toLongOrNull()?.coerceIn(0, 3600) ?: 0)
    }

    private suspend fun send(method: String, path: String, token: String? = null, body: RequestBody? = null, query: Map<String, String> = emptyMap(), key: String? = null): JsonObject = withContext(Dispatchers.IO) {
        try {
            val payload = body ?: if (method == "POST" || method == "PATCH") "{}".toRequestBody(jsonMedia) else null
            http.newCall(request(method, path, token, payload, query, key)).execute().use { response ->
                if (!response.isSuccessful) throw failure(response)
                val content = response.body ?: throw IdentityException(IdentityError.BadResponse)
                if (content.contentType()?.subtype != "json" || content.source().request(1_048_577L)) throw IdentityException(IdentityError.BadResponse)
                try { Json.parseToJsonElement(content.string()).jsonObject } catch (_: IllegalArgumentException) {
                    throw IdentityException(IdentityError.BadResponse)
                }
            }
        } catch (_: IOException) { throw IdentityException(IdentityError.Network) }
    }
    private suspend fun post(path: String, data: JsonObject, token: String? = null) = send("POST", path, token, data.toString().toRequestBody(jsonMedia)).child("data")
    suspend fun challenge(phone: String, registration: Registration?): Challenge {
        val envelope = send("POST", "auth/phone/challenge", body = buildJsonObject {
            put("phone", phone); put("purpose", if (registration == null) "login" else "register")
            registration?.let { put("role", "rider"); put("name", it.name); put("locale", it.locale); it.email?.let { email -> put("email", email) } }
        }.toString().toRequestBody(jsonMedia))
        return readChallenge(envelope)
    }
    private fun readChallenge(envelope: JsonObject): Challenge {
        val data = envelope.child("data")
        val now = Instant.parse(envelope.child("meta").required("server_time"))
        val expires = Instant.parse(data.required("expires_at"))
        return Challenge(data.required("challenge_id"), (expires.epochSecond - now.epochSecond).coerceIn(0, 300))
    }
    suspend fun verify(id: String, code: String): JsonObject = post("auth/phone/verify", buildJsonObject {
        put("challenge_id", id); put("code", code); put("refreshable", true); put("device_name", "Ravu Rider Android")
    })
    suspend fun refresh(secret: String): JsonObject = post("auth/refresh", buildJsonObject { put("refresh_token", secret) })
    suspend fun logout(token: String) { post("auth/logout", buildJsonObject {}, token) }
    suspend fun profile(token: String): RiderProfile {
        val profile = readRider(send("GET", "me", token).child("data").child("user"))
        val notes = send("GET", "riders/me", token).child("data").string("accessibility_notes").orEmpty()
        return profile.copy(accessibilityNotes = notes)
    }
    suspend fun update(token: String, name: String, locale: String, marketing: Boolean, whatsapp: Boolean) {
        send("PATCH", "me", token, buildJsonObject {
            put("name", name); put("locale", locale); put("marketing_consent", marketing); put("whatsapp_opt_in", whatsapp)
        }.toString().toRequestBody(jsonMedia))
    }
    suspend fun updateAccessibility(token: String, notes: String) {
        send("PATCH", "riders/me", token, buildJsonObject { put("accessibility_notes", notes) }.toString().toRequestBody(jsonMedia))
    }
    suspend fun contactChallenge(token: String, channel: String, target: String, proofId: String?, proofCode: String?): Challenge {
        val envelope = send("POST", "me/contact-challenges", token, buildJsonObject {
            put("channel", channel); put("target", target)
            if (proofId != null && proofCode != null) { put("reauth_challenge_id", proofId); put("reauth_code", proofCode) }
        }.toString().toRequestBody(jsonMedia))
        return readChallenge(envelope)
    }
    suspend fun verifyContact(token: String, id: String, code: String): Boolean {
        val result = post("me/contact-challenges/verify", buildJsonObject { put("challenge_id", id); put("code", code) }, token)
        if (!result.flag("valid")) throw IdentityException(IdentityError.Invalid)
        return result.flag("sessions_revoked")
    }
    private suspend fun allPages(path: String, token: String, filters: Map<String, String> = emptyMap()): List<JsonObject> {
        val results = mutableListOf<JsonObject>()
        var page = 1
        var last: Int
        do {
            val response = send("GET", path, token, query = filters + mapOf("page" to page.toString(), "per_page" to "100"))
            val data = response["data"] as? JsonArray ?: throw IdentityException(IdentityError.BadResponse)
            results.addAll(data.map { it as? JsonObject ?: throw IdentityException(IdentityError.BadResponse) })
            val meta = response.child("meta")
            last = meta.integer("last_page")
            if (meta.integer("page") != page || last !in 1..100) throw IdentityException(IdentityError.BadResponse)
            page++
        } while (page <= last)
        return results
    }

    suspend fun areas(token: String) = allPages("operating-areas", token).mapNotNull(::readArea)

    suspend fun products(token: String, area: OperatingArea) =
        allPages("ride-products", token, mapOf("area_code" to area.code)).mapNotNull { readProduct(it, area) }

    suspend fun savedPlaces(token: String, userId: String) =
        allPages("saved-places", token).map { readPlace(it, userId) }

    suspend fun savePlace(token: String, userId: String, label: String, point: PlacePoint, key: String): SavedPlace {
        val body = buildJsonObject { put("label", label); put("address", point.address); put("latitude", point.latitude); put("longitude", point.longitude) }
        val response = send("POST", "saved-places", token, body.toString().toRequestBody(jsonMedia), key = key)
        return readPlace(response.child("data"), userId)
    }

    suspend fun deletePlace(token: String, id: String) {
        if (!id.matches(Regex("[0-9]+"))) throw IdentityException(IdentityError.Invalid)
        if (!send("DELETE", "saved-places/$id", token).child("data").flag("deleted")) throw IdentityException(IdentityError.BadResponse)
    }

    suspend fun vehicleFare(token: String, userId: String, area: OperatingArea, product: RideProduct,
                            pickup: PlacePoint, destination: PlacePoint, key: String, passengers: Int = 1): VehicleFare {
        val body = buildJsonObject {
            put("pickup_address", pickup.address); put("pickup_latitude", pickup.latitude); put("pickup_longitude", pickup.longitude)
            put("destination_address", destination.address); put("destination_latitude", destination.latitude); put("destination_longitude", destination.longitude)
            put("area_code", area.code); put("vehicle_type", product.vehicle)
            put("ride_product_id", product.id.toLong()); put("passenger_count", passengers)
        }
        return readFare(send("POST", "fare-quotes", token, body.toString().toRequestBody(jsonMedia), key = key).child("data"),
            userId, pickup, destination).also {
            if (it.productId != product.id || it.passengers != passengers) throw IdentityException(IdentityError.BadResponse)
        }
    }

    suspend fun book(token: String, userId: String, fare: VehicleFare, scheduled: Instant?): BookingReceipt {
        val body = buildJsonObject {
            put("fare_quote_id", fare.id.toLong())
            scheduled?.let { put("scheduled_at", it.toString()) }
        }
        val result = send("POST", "rides", token, body.toString().toRequestBody(jsonMedia), key = "ride-quote-" + fare.id).child("data")
        if (result.string("rider_id") != userId || result.string("fare_quote_id") != fare.id ||
            result.string("fare_amount")?.toLongOrNull() != fare.amount || result.string("currency") != "TZS")
            throw IdentityException(IdentityError.BadResponse)
        val status = result.required("status")
        if (status !in setOf("scheduled", "searching", "accepted")) throw IdentityException(IdentityError.BadResponse)
        return BookingReceipt(result.required("id"), status)
    }

    suspend fun uploadPhoto(token: String, bytes: ByteArray, mime: String) {
        if (bytes.size > 5 * 1024 * 1024 || mime !in setOf("image/jpeg", "image/png", "image/webp")) throw IdentityException(IdentityError.Invalid)
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("file", "avatar", bytes.toRequestBody(mime.toMediaType())).build()
        send("POST", "me/photo", token, body)
    }
    suspend fun removePhoto(token: String) { send("DELETE", "me/photo", token) }
    suspend fun photo(token: String, id: String): ByteArray = withContext(Dispatchers.IO) {
        if (!id.matches(Regex("[0-9]+"))) throw IdentityException(IdentityError.BadResponse)
        try {
            http.newCall(request("GET", "users/$id/photo", token, null).newBuilder().header("Accept", "image/*").build()).execute().use { response ->
                if (!response.isSuccessful) throw failure(response)
                val body = response.body ?: throw IdentityException(IdentityError.BadResponse)
                if (body.contentType()?.type != "image" || body.source().request(5L * 1024 * 1024 + 1)) throw IdentityException(IdentityError.BadResponse)
                body.bytes()
            }
        } catch (_: IOException) { throw IdentityException(IdentityError.Network) }
    }
}
