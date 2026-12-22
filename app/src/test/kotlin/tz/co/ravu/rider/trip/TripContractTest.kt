package tz.co.ravu.rider.trip

import kotlinx.serialization.json.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import tz.co.ravu.rider.identity.IdentityException
import tz.co.ravu.rider.identity.RiderApi

class TripContractTest {
    private fun parse(value: String) = Json.parseToJsonElement(value).jsonObject
    private val fixture = """{"ride":{"id":9,"rider_id":42,"driver_id":7,"status":"accepted","version":4,"channel_epoch":2,"pickup_code":"2741","quote":{"pickup_address":"Pickup","pickup_latitude":-6.77,"pickup_longitude":39.23,"destination_address":"Destination","destination_latitude":-6.81,"destination_longitude":39.28,"distance_meters":9918,"duration_seconds":561,"route_geometry":[[39.23,-6.77],[39.28,-6.81]],"product_rules":{"code":"share"}}},"participants":{"driver":{"id":7,"name":"Example driver","phone":"+255700000001"}},"vehicle":{"vehicle_plate":"TEST 123","vehicle_make":"Example","vehicle_model":"Car"},"navigation":{"status":"available","position_stale":false,"simulated":false,"eta_seconds":90,"distance_meters":500}}"""

    @Test fun pickupAndEtaAreVisibleOnlyInAuthorisedState() {
        val trip = readActiveTrip(parse(fixture), "42", "9")
        assertEquals("2741", trip.pickupCode); assertEquals(90, trip.etaSeconds); assertEquals("Example driver", trip.driver)
        assertTrue(trip.canContact); assertEquals(2, trip.route.size)
        assertNull(readActiveTrip(parse(fixture.replace("accepted", "in_progress")), "42", "9").pickupCode)
        val cancelled = readActiveTrip(parse(fixture.replace("accepted", "cancelled")), "42", "9")
        assertFalse(cancelled.canContact); assertNull(cancelled.driver); assertNull(cancelled.pickupCode)
        assertNull(readActiveTrip(parse(fixture.replace("position_stale\":false", "position_stale\":true")), "42", "9").etaSeconds)
        assertNull(readActiveTrip(parse(fixture.replace("simulated\":false", "simulated\":true")), "42", "9").etaSeconds)
        assertThrows(IdentityException::class.java) { readActiveTrip(parse(fixture), "99", "9") }
        assertThrows(IdentityException::class.java) { readActiveTrip(parse(fixture), "42", "10") }
    }

    @Test fun cancelAndSOSUseVersionAndIdempotencyWithoutDriverTransition() = runBlocking {
        MockWebServer().use { server ->
            val api = RiderApi(server.url("/api/v1/"))
            val ride = readActiveTrip(parse(fixture), "42", "9")
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"data":{"id":9,"rider_id":42,"status":"cancelled"}}"""))
            api.cancelTrip("test-token", "42", ride, "Change of plans", "cancel-key")
            val cancel = server.takeRequest()
            assertEquals("/api/v1/rides/9/cancel", cancel.path)
            assertEquals("cancel-key", cancel.getHeader("Idempotency-Key"))
            assertEquals(4, parse(cancel.body.readUtf8())["version"]!!.jsonPrimitive.int)
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"data":{"id":1,"ride_id":9,"user_id":42,"status":"received"}}"""))
            assertEquals("received", api.sos("test-token", "42", "9", "sos-key").status)
            assertEquals("sos-key", server.takeRequest().getHeader("Idempotency-Key"))
        }
    }
}
