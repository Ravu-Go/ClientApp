package tz.co.ravu.rider.booking

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import tz.co.ravu.rider.identity.RiderApi
import tz.co.ravu.rider.identity.IdentityException
import tz.co.ravu.rider.identity.IdentityError
import java.util.concurrent.TimeUnit

class BookingContractTest {
    private val area = OperatingArea("3", "dar", "Dar es Salaam", "Dar es Salaam")
    private val pickup = PlacePoint("Example pickup", -6.81, 39.24)
    private val destination = PlacePoint("Example destination", -6.79, 39.28)
    private fun objectOf(text: String) = Json.parseToJsonElement(text).jsonObject
    private fun response(data: String, meta: String = "{}") = MockResponse().setHeader("Content-Type", "application/json")
        .setBody("{\"data\":" + data + ",\"meta\":" + meta + "}")
    private val productJson = """{"id":7,"code":"share","vehicle_type":"car","operating_area_id":3,"capacity":4,"max_passengers_per_booking":2,"max_co_riders":2,"max_detour_seconds":480,"max_pickup_distance_meters":1000,"active":true}"""
    private val savedJson = """{"id":8,"user_id":42,"label":"Example","address":"Example pickup","latitude":-6.81,"longitude":39.24}"""
    private val fareJson = """{"id":15,"ride_product_id":7,"passenger_count":1,"user_id":42,"pickup_address":"Example pickup","destination_address":"Example destination","pickup_latitude":-6.81,"pickup_longitude":39.24,"destination_latitude":-6.79,"destination_longitude":39.28,"amount":4500,"currency":"TZS","distance_meters":4500,"duration_seconds":600,"expires_at":"2026-12-19T10:05:00Z","simulated":true}"""

    @Test fun catalogueReadsOnlyActiveAreaProductsAndEnforcesServerSeatLimit() {
        val product = requireNotNull(readProduct(objectOf(productJson), area))
        assertTrue(product.allows(2))
        assertFalse(product.allows(3))
        assertEquals(480, product.maxDetourSeconds)
        assertNull(readProduct(objectOf(productJson.replace("true", "false")), area))
        assertNull(readProduct(objectOf(productJson.replace("area_id\":3", "area_id\":9")), area))
        try {
            readProduct(objectOf(productJson.replace("share", "go")), area)
            fail("Private ride permitted pooling")
        } catch (e: IdentityException) { assertEquals(IdentityError.BadResponse, e.reason) }
    }

    @Test fun coordinatesAndPrivatePlaceOwnershipAreValidated() {
        assertThrows(IllegalArgumentException::class.java) { PlacePoint("Example", Double.NaN, 40.0) }
        assertThrows(IllegalArgumentException::class.java) { PlacePoint("Example", 91.0, 40.0) }
        assertThrows(IdentityException::class.java) { readPlace(objectOf(savedJson), "99") }
        assertEquals(pickup, readPlace(objectOf(savedJson), "42").point)
    }

    @Test fun readsAuthenticatedPaginatedCatalogueAndSkipsUnconfiguredProducts() = runBlocking {
        MockWebServer().use { server ->
            val api = RiderApi(server.url("/api/v1/"))
            server.enqueue(response("""[{"id":3,"code":"dar","name":{"en":"Dar es Salaam","sw":"Dar es Salaam"},"active":true}]""", """{"page":1,"last_page":2}"""))
            server.enqueue(response("""[{"id":6,"code":"ignored","name":{"en":"Unavailable","sw":"Haipatikani"},"active":false}]""", """{"page":2,"last_page":2}"""))
            assertEquals(listOf(area), api.areas("test-access"))
            val first = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            val second = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertEquals("Bearer test-access", first.getHeader("Authorization"))
            assertTrue(first.path.orEmpty().contains("page=1"))
            assertTrue(second.path.orEmpty().contains("page=2"))
            server.enqueue(response("[" + productJson + "]", """{"page":1,"last_page":1}"""))
            val products = api.products("test-access", area)
            assertEquals(1, products.size)
            assertTrue(requireNotNull(server.takeRequest(5, TimeUnit.SECONDS)).path.orEmpty().contains("area_code=dar"))
        }
    }

    @Test fun placeAndFareWritesUseStableKeysAndExactServerContract() = runBlocking {
        MockWebServer().use { server ->
            val api = RiderApi(server.url("/api/v1/"))
            server.enqueue(response(savedJson))
            val saved = api.savePlace("test-access", "42", "Example", pickup, "place-attempt-001")
            assertEquals("8", saved.id)
            val save = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertEquals("place-attempt-001", save.getHeader("Idempotency-Key"))
            assertEquals("POST", save.method)
            assertEquals("/api/v1/saved-places", save.path)
            assertEquals("Example pickup", Json.parseToJsonElement(save.body.readUtf8()).jsonObject["address"]?.jsonPrimitive?.content)
            val product = requireNotNull(readProduct(objectOf(productJson), area))
            repeat(2) { server.enqueue(response(fareJson)) }
            val first = api.vehicleFare("test-access", "42", area, product, pickup, destination, "quote-attempt-001")
            val second = api.vehicleFare("test-access", "42", area, product, pickup, destination, "quote-attempt-001")
            assertEquals(first, second)
            assertTrue(first.simulated)
            assertEquals(4500L, first.amount)
            val initial = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            val retry = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertEquals("quote-attempt-001", initial.getHeader("Idempotency-Key"))
            assertEquals(initial.getHeader("Idempotency-Key"), retry.getHeader("Idempotency-Key"))
            val body = initial.body.readUtf8()
            assertEquals(body, retry.body.readUtf8())
            val decoded = objectOf(body)
            assertEquals("car", decoded["vehicle_type"]?.jsonPrimitive?.content)
            assertEquals(7, decoded["ride_product_id"]?.jsonPrimitive?.int)
            server.enqueue(response("""{"deleted":true}"""))
            api.deletePlace("test-access", saved.id)
            assertEquals("DELETE", requireNotNull(server.takeRequest(5, TimeUnit.SECONDS)).method)
        }
    }

    @Test fun rejectsSpoofedQuoteAndUnsupportedCurrency() {
        assertThrows(IdentityException::class.java) { readFare(objectOf(fareJson.replace("TZS", "USD")), "42", pickup, destination) }
        assertThrows(IdentityException::class.java) { readFare(objectOf(fareJson.replace("42", "99")), "42", pickup, destination) }
        assertThrows(IdentityException::class.java) { readFare(objectOf(fareJson), "42", destination, pickup) }
    }
}
