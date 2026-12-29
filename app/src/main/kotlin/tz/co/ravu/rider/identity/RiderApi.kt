package tz.co.ravu.rider.identity

import tz.co.ravu.rider.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Instant
import tz.co.ravu.rider.booking.*
import tz.co.ravu.rider.trip.*
import tz.co.ravu.rider.account.*
import tz.co.ravu.rider.ecosystem.*
import tz.co.ravu.rider.orders.*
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
            .header("User-Agent", "RavuRider/${BuildConfig.VERSION_NAME}").apply {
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
        return IdentityException(kind, response.header("Retry-After")?.toLongOrNull()?.coerceIn(0, 3600) ?: 0, errorCode(response))
    }

    /** The server's stable error name, when it sent one. Its message is English only, so screens word their own. */
    private fun errorCode(response: Response): String? = try {
        (Json.parseToJsonElement(response.peekBody(16_384).string()) as? JsonObject)?.string("error")?.takeIf { it.matches(Regex("[a-z_]{1,60}")) }
    } catch (_: IllegalArgumentException) { null } catch (_: IOException) { null }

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
    internal suspend fun socketAuth(token: String, socketId: String, channel: String): String {
        if (!socketId.matches(Regex("[0-9]+\\.[0-9]+")) || !channel.startsWith("private-session.")) throw IdentityException(IdentityError.Invalid)
        val body = buildJsonObject { put("socket_id", socketId); put("channel_name", channel) }.toString().toRequestBody(jsonMedia)
        return send("POST", "broadcasting/auth", token, body).required("auth")
    }

    internal suspend fun partners(token:String,search:String) = allPages("partners",token,if(search.isBlank())emptyMap() else mapOf("search" to search)).map(::readPartner)
    internal suspend fun offers(token:String,locale:String) = allPages("offers",token).map { readOffer(it,locale) }
    internal suspend fun redemptions(token:String,user:String)=allPages("redemptions",token).map { readRedemption(it,user) }
    internal suspend fun memberPass(token:String,user:String,offer:String,key:String):MemberPass {
        val result=try { send("POST","offers/${checkedId(offer)}/passes",token,key=key).child("data") }
        catch(e:IdentityException) { if(e.reason==IdentityError.Forbidden) throw IdentityException(IdentityError.Invalid); throw e }
        return readPass(result,user,offer)
    }
    /** A business that stopped taking orders is refused, not a sign that this rider's session ended. */
    private suspend fun <T> fromBusiness(call: suspend () -> T): T = try { call() } catch (e: IdentityException) {
        if (e.reason == IdentityError.Forbidden) throw IdentityException(IdentityError.Invalid, code = e.code ?: "business_unavailable") else throw e
    }
    internal suspend fun branches(token: String, shop: String) = fromBusiness { readBranches(send("GET", "shops/${checkedId(shop)}", token).child("data"), shop) }
    internal suspend fun menu(token: String, shop: String, branch: String, locale: String) = fromBusiness {
        readMenu(send("GET", "member/businesses/${checkedId(shop)}/offerings", token, query = mapOf("location_id" to checkedId(branch))).child("data"), shop, branch, locale)
    }
    internal suspend fun quoteBasket(token: String, shop: String, branch: String, items: Map<String, Int>, offer: String?, pin: PlacePoint?, locale: String) = fromBusiness {
        readBasketQuote(send("POST", "member/orders/quote", token, quoteBody(shop, branch, items, offer, pin).toString().toRequestBody(jsonMedia)).child("data"), locale)
    }
    internal suspend fun placeOrder(token: String, draft: OrderDraft, expectedTotal: Long, expectedFee: Long?, key: String) = fromBusiness {
        readOrder(send("POST", "member/orders", token, orderBody(draft, expectedTotal, expectedFee).toString().toRequestBody(jsonMedia), key = key).child("data"))
    }
    internal suspend fun orders(token: String) = allPages("member/orders", token).mapNotNull(::readOrderSummary)
    internal suspend fun order(token: String, reference: String): PartnerOrder {
        val order = readOrder(send("GET", "member/orders/${checkedReference(reference)}", token).child("data"))
        if (order.reference != reference) throw IdentityException(IdentityError.BadResponse)
        return order
    }
    internal suspend fun serviceCategories(token:String):List<String> =
        (send("GET","service-categories",token)["data"] as? JsonArray ?: throw IdentityException(IdentityError.BadResponse)).map { it.jsonPrimitive.content }
    internal suspend fun providers(token:String,category:String) = allPages("service-providers",token,mapOf("category" to category)).map(::readProvider)
    internal suspend fun serviceRequests(token:String,user:String)=allPages("service-requests",token).map { readRequest(it,user) }
    internal suspend fun serviceRequest(token:String,user:String,id:String)=readRequest(send("GET","service-requests/${checkedId(id)}",token).child("data").child("request"),user)
    internal suspend fun requestService(token:String,user:String,provider:String,description:String,location:String,key:String):ServiceRequest {
        val data=buildJsonObject { put("service_provider_id",checkedId(provider).toLong());put("description",description);put("location",location);put("share_contact_consent",true) }
        return readRequest(send("POST","service-requests",token,data.toString().toRequestBody(jsonMedia),key=key).child("data"),user)
    }
    internal suspend fun decideService(token:String,user:String,request:ServiceRequest,action:String,key:String):ServiceRequest {
        val data=buildJsonObject { put("action",action);put("version",request.version);if(action=="accept")put("accepted_terms",true) }
        return readRequest(send("POST","service-requests/${checkedId(request.id)}/decision",token,data.toString().toRequestBody(jsonMedia),key=key).child("data"),user)
    }
    internal suspend fun referrals(token:String)=readReferrals(send("GET","referrals",token).child("data"))
    internal suspend fun attributeReferral(token:String,code:String,key:String) {
        send("POST","referrals/attribution",token,buildJsonObject { put("code",code) }.toString().toRequestBody(jsonMedia),key=key).child("data")
    }

    internal suspend fun receipt(token: String, id: String) = readReceipt(send("GET", "rides/${checkedId(id)}/receipt", token).child("data"), id)
    internal suspend fun rateRide(token: String, user: String, id: String, rating: Int, note: String) {
        val body = buildJsonObject { put("rating", rating); if (note.isNotBlank()) put("comment", note) }.toString().toRequestBody(jsonMedia)
        val result = send("POST", "rides/${checkedId(id)}/ratings", token, body, key = "rating-$id").child("data")
        if (result.string("ride_id") != id || result.string("user_id") != user || result.integer("rating") != rating) throw IdentityException(IdentityError.BadResponse)
    }
    internal suspend fun history(token: String, user: String) = allPages("rides", token).map { readSummary(it, user) }
    internal suspend fun notifications(token: String, user: String, locale: String) = allPages("notifications", token).map { readNotice(it, user, locale) }
    internal suspend fun readNotification(token: String, user: String, id: String, locale: String) = readNotice(send("PUT", "notifications/${checkedId(id)}/read", token, "{}".toRequestBody(jsonMedia)).child("data"), user, locale)
    internal suspend fun readAllNotifications(token: String) { send("PUT", "notifications/read-all", token, "{}".toRequestBody(jsonMedia)).child("data").integer("updated") }
    internal suspend fun preferences(token: String) = readPreferences(send("GET", "me/notification-preferences", token).child("data"))
    internal suspend fun savePreference(token: String, key: String, value: Boolean): Map<String, Boolean> {
        if (key !in preferenceKeys) throw IdentityException(IdentityError.Invalid)
        return readPreferences(send("PATCH", "me/notification-preferences", token, buildJsonObject { put(key, value) }.toString().toRequestBody(jsonMedia)).child("data"))
    }
    internal suspend fun supportCases(token: String, user: String) = allPages("support-tickets", token).map { readCase(it, user) }
    internal suspend fun supportCase(token: String, user: String, id: String) = readCaseDetail(send("GET", "support-tickets/${checkedId(id)}", token).child("data"), user, id)
    internal suspend fun submitSupport(token: String, user: String, category: String, subject: String, message: String, rideId: String?, key: String): SupportCase {
        val body = buildJsonObject { put("category", category); put("subject", subject); put("body", message); rideId?.let { put("ride_id", checkedId(it).toLong()) } }.toString().toRequestBody(jsonMedia)
        return readCase(send("POST", "support-tickets", token, body, key = key).child("data"), user)
    }
    internal suspend fun replySupport(token: String, user: String, id: String, message: String, key: String) {
        val result = send("POST", "support-tickets/${checkedId(id)}/messages", token, buildJsonObject { put("body", message) }.toString().toRequestBody(jsonMedia), key = key).child("data")
        if (result.string("support_ticket_id") != id || result.string("user_id") != user || result.flag("internal")) throw IdentityException(IdentityError.BadResponse)
    }
    internal suspend fun closureProof(token: String, user: String): ClosureProof {
        val data = send("GET", "me", token).child("data").child("user")
        if (readRider(data).id != user) throw IdentityException(IdentityError.Forbidden)
        return ClosureProof(challenge(data.required("phone"), null), data.integer("version"))
    }
    internal suspend fun closeAccount(token: String, user: String, proof: ClosureProof, code: String, reason: String) {
        val body = buildJsonObject { put("challenge_id", proof.challenge.id); put("code", code); put("version", proof.version); put("reason", reason) }.toString().toRequestBody(jsonMedia)
        val result = send("DELETE", "me", token, body).child("data")
        if (result.string("id") != user || result.string("status") != "closed" || !result.flag("sessions_revoked")) throw IdentityException(IdentityError.BadResponse)
    }

    internal suspend fun trips(token: String, user: String): List<TripSummary> {
        val active = activeTripStatuses.flatMap { status -> allPages("rides", token, mapOf("status" to status)) }
            .map { readSummary(it, user) }.filter { it.status in activeTripStatuses }.distinctBy { it.id }
        val openIncidents = allPages("incidents", token).filter { it.string("user_id") == user && it.string("status") != "resolved" }
        val safetyRides = openIncidents.map { checkedId(it.required("ride_id")) }.distinct().filter { ride -> active.none { it.id == ride } }
        return active + safetyRides.map { ride -> trip(token, user, ride).let { TripSummary(it.id, it.status, it.destination.address) } }
    }

    internal suspend fun trip(token: String, user: String, id: String) =
        readActiveTrip(send("GET", "rides/${checkedId(id)}", token).child("data"), user, id)

    internal suspend fun cancelTrip(token: String, user: String, trip: ActiveTrip, reason: String, key: String) {
        val body = buildJsonObject { put("reason", reason); put("version", trip.version) }.toString().toRequestBody(jsonMedia)
        val result = send("POST", "rides/${checkedId(trip.id)}/cancel", token, body, key = key).child("data")
        if (result.string("id") != trip.id || result.string("rider_id") != user || result.string("status") != "cancelled") throw IdentityException(IdentityError.BadResponse)
    }

    internal suspend fun messages(token: String, user: String, trip: ActiveTrip): List<TripMessage> =
        allPages("rides/${checkedId(trip.id)}/messages", token).map {
            if (it.string("ride_id") != trip.id || it.integer("channel_epoch") != trip.epoch || it.string("sender_id") !in setOf(user, trip.driverId))
                throw IdentityException(IdentityError.Forbidden)
            TripMessage(checkedId(it.required("id")), it.string("sender_id") == user, it.required("body"))
        }

    internal suspend fun sendMessage(token: String, user: String, trip: ActiveTrip, message: String, key: String) {
        val body = buildJsonObject { put("body", message) }.toString().toRequestBody(jsonMedia)
        val result = send("POST", "rides/${checkedId(trip.id)}/messages", token, body, key = key).child("data")
        if (result.string("ride_id") != trip.id || result.string("sender_id") != user || result.integer("channel_epoch") != trip.epoch) throw IdentityException(IdentityError.BadResponse)
    }

    internal suspend fun shareTrip(token: String, user: String, trip: ActiveTrip, key: String): TripShare {
        val data = send("POST", "rides/${checkedId(trip.id)}/shares", token, key = key).child("data")
        val share = data.child("share")
        val url = data.required("share_url").toHttpUrlOrNull() ?: throw IdentityException(IdentityError.BadResponse)
        if (share.string("ride_id") != trip.id || share.string("user_id") != user || share.integer("channel_epoch") != trip.epoch ||
            !url.isHttps || url.host != base?.host || url.port != base?.port || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            url.query != null || url.fragment != null || !url.encodedPath.matches(Regex("/api/v1/shared-trips/[A-Za-z0-9]{64}"))) throw IdentityException(IdentityError.BadResponse)
        return TripShare(checkedId(share.required("id")), url.toString(), share.required("expires_at"))
    }

    internal suspend fun revokeTripShare(token: String, id: String, share: String) {
        if (!send("DELETE", "rides/${checkedId(id)}/shares/${checkedId(share)}", token).child("data").flag("revoked")) throw IdentityException(IdentityError.BadResponse)
    }

    internal suspend fun incidents(token: String, user: String, ride: String): List<TripIncident> =
        allPages("incidents", token).filter { it.string("ride_id") == ride }.map { readIncident(it, user, ride) }

    internal suspend fun sos(token: String, user: String, ride: String, key: String): TripIncident =
        readIncident(send("POST", "rides/${checkedId(ride)}/sos", token, key = key).child("data"), user, ride)

    internal suspend fun tripSupport(token: String, user: String, ride: String, message: String, key: String) {
        val body = buildJsonObject { put("subject", "Trip support"); put("category", "ride_dispute"); put("body", message); put("ride_id", checkedId(ride).toLong()) }.toString().toRequestBody(jsonMedia)
        val data = send("POST", "support-tickets", token, body, key = key).child("data")
        if (data.string("user_id") != user || data.string("ride_id") != ride) throw IdentityException(IdentityError.BadResponse)
    }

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
