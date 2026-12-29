package tz.co.ravu.rider.identity

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import java.time.Clock
import java.time.Instant
import tz.co.ravu.rider.booking.*

/** All token exchanges and authenticated actions share one lock, preventing refresh races. */
class IdentityRepository(private val api: RiderApi, private val storage: SessionStorage, private val clock: Clock = Clock.systemUTC()) {
    private val lock = Mutex()
    private suspend fun <T> locked(action: suspend () -> T): T = withContext(Dispatchers.IO) {
        lock.withLock { action() }
    }
    suspend fun challenge(phone: String, registration: Registration? = null) = api.challenge(phone, registration)

    private fun sessionFrom(data: JsonObject, expectedId: String? = null): RiderSession {
        try {
            val profile = readRider(data.child("user"))
            if (!profile.phoneVerified || data.flag("mfa_enrollment_required") || expectedId != null && profile.id != expectedId) throw IdentityException(IdentityError.Forbidden)
            val issued = RiderSession(data.required("token"), data.required("refresh_token"), Instant.parse(data.required("expires_at")),
                Instant.parse(data.required("refresh_expires_at")), profile.id)
            if (issued.refreshExpiry <= clock.instant()) throw IdentityException(IdentityError.SessionLost)
            return issued
        } catch (error: IdentityException) { throw error }
        catch (_: RuntimeException) { throw IdentityException(IdentityError.BadResponse) }
    }

    private suspend fun persist(data: JsonObject, expectedId: String? = null): RiderSession {
        try {
            val session = sessionFrom(data, expectedId)
            storage.save(session)
            return session
        } catch (error: IdentityException) {
            // A wrong-role or unpersistable issued session must never be retained.
            data.string("token")?.let { token -> runCatching { api.logout(token) } }
            storage.clear()
            throw error
        }
    }

    suspend fun verify(id: String, code: String): RiderProfile = locked {
        val session = persist(api.verify(id, code))
        loadProfile(session)
    }

    private suspend fun current(): RiderSession {
        val session = storage.read() ?: throw IdentityException(IdentityError.SessionLost)
        if (!session.refreshExpiry.isAfter(clock.instant())) {
            storage.clear()
            throw IdentityException(IdentityError.SessionLost)
        }
        if (session.accessExpiry.isAfter(clock.instant().plusSeconds(30))) return session
        return try {
            persist(api.refresh(session.refresh), session.userId)
        } catch (error: IdentityException) {
            // An ambiguous refresh may have consumed the one-time credential. Require sign-in instead of retrying it.
            if (error.reason == IdentityError.RateLimited) throw error
            storage.clear()
            throw IdentityException(IdentityError.SessionLost)
        }
    }

    private suspend fun loadProfile(session: RiderSession): RiderProfile {
        try {
            return api.profile(session.access).also {
                if (!it.phoneVerified || it.id != session.userId) throw IdentityException(IdentityError.Forbidden)
            }
        } catch (error: IdentityException) {
            if (error.reason in setOf(IdentityError.Unauthorized, IdentityError.Forbidden)) {
                storage.clear()
                throw IdentityException(IdentityError.SessionLost)
            }
            throw error
        }
    }

    suspend fun needsRefresh(): Boolean = locked {
        val session = storage.read() ?: return@locked true
        !session.accessExpiry.isAfter(clock.instant().plusSeconds(30))
    }

    suspend fun restore(): RiderProfile? = locked {
        if (storage.read() == null) return@locked null
        loadProfile(current())
    }

    private suspend fun <T> authorized(action: suspend (RiderSession) -> T): T = locked {
        val session = current()
        try {
            action(session)
        } catch (error: IdentityException) {
            if (error.reason in setOf(IdentityError.Unauthorized, IdentityError.Forbidden)) {
                storage.clear()
                throw IdentityException(IdentityError.SessionLost)
            }
            throw error
        }
    }

    suspend fun update(name: String, locale: String, marketing: Boolean, whatsapp: Boolean): RiderProfile = authorized { session ->
        api.update(session.access, name, locale, marketing, whatsapp)
        loadProfile(session)
    }

    suspend fun updateAccessibility(notes: String): RiderProfile = authorized { session ->
        api.updateAccessibility(session.access, notes)
        loadProfile(session)
    }

    suspend fun contactChallenge(channel: String, target: String, proofId: String?, proofCode: String?) = authorized {
        api.contactChallenge(it.access, channel, target, proofId, proofCode)
    }

    /** A changed contact revokes this token family at the API, so return to sign-in. */
    suspend fun verifyContact(id: String, code: String): RiderProfile? = authorized { session ->
        if (api.verifyContact(session.access, id, code)) {
            storage.clear()
            null
        } else loadProfile(session)
    }

    suspend fun operatingAreas() = authorized { api.areas(it.access) }
    suspend fun rideProducts(area: OperatingArea) = authorized { api.products(it.access, area) }
    suspend fun savedPlaces() = authorized { api.savedPlaces(it.access, it.userId) }
    suspend fun savePlace(label: String, point: PlacePoint, key: String) = authorized { api.savePlace(it.access, it.userId, label, point, key) }
    suspend fun deletePlace(id: String) = authorized { api.deletePlace(it.access, id) }
    suspend fun vehicleFare(area: OperatingArea, product: RideProduct, pickup: PlacePoint, destination: PlacePoint, key: String, passengers: Int = 1) =
        authorized { api.vehicleFare(it.access, it.userId, area, product, pickup, destination, key, passengers) }
    suspend fun book(fare: VehicleFare, scheduled: Instant?) = authorized { api.book(it.access, it.userId, fare, scheduled) }

    internal suspend fun socketIdentity(): tz.co.ravu.rider.trip.SocketIdentity = locked {
        val session = current()
        tz.co.ravu.rider.trip.SocketIdentity(session.userId, tz.co.ravu.rider.trip.checkedId(session.access.substringBefore('|')))
    }
    internal suspend fun socketAuth(identity: tz.co.ravu.rider.trip.SocketIdentity, socketId: String, channel: String): String = locked {
        val session = current()
        if (session.userId != identity.userId || session.access.substringBefore('|') != identity.tokenId) throw IdentityException(IdentityError.Invalid)
        api.socketAuth(session.access, socketId, channel)
    }
    internal suspend fun driverPhoto(id: String): ByteArray? = locked {
        val session = current()
        try { api.photo(session.access, id) }
        catch (e: IdentityException) {
            if (e.reason == IdentityError.Unauthorized) { storage.clear(); throw IdentityException(IdentityError.SessionLost) }
            if (e.reason in setOf(IdentityError.Forbidden, IdentityError.Unavailable, IdentityError.Network)) null else throw e
        }
    }

    internal suspend fun partners(search:String)=authorized { api.partners(it.access,search) }
    internal suspend fun offers(locale:String)=authorized { api.offers(it.access,locale) }
    internal suspend fun redemptions()=authorized { api.redemptions(it.access,it.userId) }
    internal suspend fun memberPass(offer:String,key:String)=authorized { api.memberPass(it.access,it.userId,offer,key) }
    internal suspend fun branches(shop: String) = authorized { api.branches(it.access, shop) }
    internal suspend fun menu(shop: String, branch: String, locale: String) = authorized { api.menu(it.access, shop, branch, locale) }
    internal suspend fun quoteBasket(shop: String, branch: String, items: Map<String, Int>, offer: String?, pin: tz.co.ravu.rider.booking.PlacePoint?, locale: String) = authorized { api.quoteBasket(it.access, shop, branch, items, offer, pin, locale) }
    internal suspend fun placeOrder(draft: tz.co.ravu.rider.orders.OrderDraft, expectedTotal: Long, expectedFee: Long?, key: String) = authorized { api.placeOrder(it.access, draft, expectedTotal, expectedFee, key) }
    internal suspend fun orders() = authorized { api.orders(it.access) }
    internal suspend fun order(reference: String) = authorized { api.order(it.access, reference) }
    internal suspend fun serviceCategories()=authorized { api.serviceCategories(it.access) }
    internal suspend fun providers(category:String)=authorized { api.providers(it.access,category) }
    internal suspend fun serviceRequests()=authorized { api.serviceRequests(it.access,it.userId) }
    internal suspend fun serviceRequest(id:String)=authorized { api.serviceRequest(it.access,it.userId,id) }
    internal suspend fun requestService(provider:String,description:String,location:String,key:String)=authorized { api.requestService(it.access,it.userId,provider,description,location,key) }
    internal suspend fun decideService(request:tz.co.ravu.rider.ecosystem.ServiceRequest,action:String,key:String)=authorized { api.decideService(it.access,it.userId,request,action,key) }
    internal suspend fun referrals()=authorized { api.referrals(it.access) }
    internal suspend fun attributeReferral(code:String,key:String)=authorized { api.attributeReferral(it.access,code,key) }

    internal suspend fun receipt(id: String) = authorized { api.receipt(it.access, id) }
    internal suspend fun rateRide(id: String, rating: Int, note: String) = authorized { api.rateRide(it.access, it.userId, id, rating, note) }
    internal suspend fun history() = authorized { api.history(it.access, it.userId) }
    internal suspend fun notifications(locale: String) = authorized { api.notifications(it.access, it.userId, locale) }
    internal suspend fun readNotification(id: String, locale: String) = authorized { api.readNotification(it.access, it.userId, id, locale) }
    internal suspend fun readAllNotifications() = authorized { api.readAllNotifications(it.access) }
    internal suspend fun preferences() = authorized { api.preferences(it.access) }
    internal suspend fun savePreference(key: String, value: Boolean) = authorized { api.savePreference(it.access, key, value) }
    internal suspend fun supportCases() = authorized { api.supportCases(it.access, it.userId) }
    internal suspend fun supportCase(id: String) = authorized { api.supportCase(it.access, it.userId, id) }
    internal suspend fun submitSupport(category: String, subject: String, message: String, rideId: String?, key: String) = authorized { api.submitSupport(it.access, it.userId, category, subject, message, rideId, key) }
    internal suspend fun replySupport(id: String, message: String, key: String) = authorized { api.replySupport(it.access, it.userId, id, message, key) }
    internal suspend fun closureProof() = authorized { api.closureProof(it.access, it.userId) }
    internal suspend fun closeAccount(proof: tz.co.ravu.rider.account.ClosureProof, code: String, reason: String) = authorized {
        api.closeAccount(it.access, it.userId, proof, code, reason)
        storage.clear()
    }

    internal suspend fun trips() = authorized { api.trips(it.access, it.userId) }
    internal suspend fun trip(id: String) = authorized { api.trip(it.access, it.userId, id) }
    internal suspend fun cancelTrip(trip: tz.co.ravu.rider.trip.ActiveTrip, reason: String, key: String) = authorized { api.cancelTrip(it.access, it.userId, trip, reason, key) }
    internal suspend fun messages(trip: tz.co.ravu.rider.trip.ActiveTrip) = authorized { api.messages(it.access, it.userId, trip) }
    internal suspend fun sendMessage(trip: tz.co.ravu.rider.trip.ActiveTrip, message: String, key: String) = authorized { api.sendMessage(it.access, it.userId, trip, message, key) }
    internal suspend fun shareTrip(trip: tz.co.ravu.rider.trip.ActiveTrip, key: String) = authorized { api.shareTrip(it.access, it.userId, trip, key) }
    internal suspend fun revokeTripShare(id: String, share: String) = authorized { api.revokeTripShare(it.access, id, share) }
    internal suspend fun incidents(id: String) = authorized { api.incidents(it.access, it.userId, id) }
    internal suspend fun sos(id: String, key: String) = authorized { api.sos(it.access, it.userId, id, key) }
    internal suspend fun tripSupport(id: String, message: String, key: String) = authorized { api.tripSupport(it.access, it.userId, id, message, key) }

    suspend fun photo(id: String): ByteArray = authorized { session ->
        if (id != session.userId) throw IdentityException(IdentityError.Forbidden)
        api.photo(session.access, id)
    }

    suspend fun uploadPhoto(bytes: ByteArray, mime: String): RiderProfile = authorized { session ->
        api.uploadPhoto(session.access, bytes, mime)
        loadProfile(session)
    }

    suspend fun removePhoto(): RiderProfile = authorized { session ->
        api.removePhoto(session.access)
        loadProfile(session)
    }

    /** Clear locally even if the revocation request cannot be confirmed. */
    suspend fun signOut(): Boolean = locked {
        try {
            val session = current()
            api.logout(session.access)
            true
        } catch (_: IdentityException) {
            false
        } finally {
            storage.clear()
        }
    }
}
