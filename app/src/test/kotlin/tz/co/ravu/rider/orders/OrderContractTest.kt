package tz.co.ravu.rider.orders

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import tz.co.ravu.rider.booking.PlacePoint
import tz.co.ravu.rider.identity.*
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class OrderContractTest {
    private val now = Instant.parse("2026-12-29T10:00:00Z")
    private class Store(var value: RiderSession?) : SessionStorage {
        override fun read() = value
        override fun save(session: RiderSession) { value = session }
        override fun clear() { value = null }
    }
    private val store = Store(RiderSession("access", "refresh", now.plusSeconds(900), now.plusSeconds(86400), "42"))
    private fun repo(server: MockWebServer) = IdentityRepository(RiderApi(server.url("/api/v1/")), store, Clock.fixed(now, ZoneOffset.UTC))
    private fun json(data: String, status: Int = 200) = MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody("""{"data":$data}""")
    private fun refused(status: Int, code: String) = MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody("""{"message":"English only","error":"$code"}""")
    private fun obj(value: String) = Json.parseToJsonElement(value).jsonObject
    private fun order(status: String = "out_for_delivery", code: String = "\"4821\"") = """{"reference":"ORD-AB12CD34","type":"product_order","status":"$status","business":{"id":7,"name":"Example Cafe"},
        "location":{"id":3,"label":"Mikocheni"},"gross_tzs":12000,"discount_tzs":0,"total_tzs":12000,"currency":"TZS","created_at":"2026-12-29T10:00:00+00:00","fulfilment":"delivery",
        "delivery_address":"Gate 4","delivery_code":$code,"delivery_confirmed_at":null,"items":[{"offering_id":9,"name":"Pilau","quantity":2,"total_tzs":12000}]}"""
    private val draft = OrderDraft("7", "3", mapOf("9" to 2), null, PlacePoint("Mikocheni B", -6.76, 39.24), " Blue gate ", "")

    @Test fun orderSendsChoicesPinAndShownTotalButNeverPrices() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(json(order("pending", "null"), 201))
            assertEquals("ORD-AB12CD34", repo(server).placeOrder(draft, 12000, 3000, "order-key-1").reference)
            val request = server.takeRequest()
            assertEquals("/api/v1/member/orders", request.path)
            assertEquals("order-key-1", request.getHeader("Idempotency-Key"))
            assertEquals(obj("""{"shop_id":7,"location_id":3,"items":[{"offering_id":9,"quantity":2}],"fulfilment":"delivery","delivery_address":"Blue gate · Mikocheni B",
                "delivery_latitude":-6.76,"delivery_longitude":39.24,"expected_total_tzs":12000,"expected_delivery_fee_tzs":3000}"""), obj(request.body.readUtf8()))
        }
    }

    @Test fun collectionSendsNoAddressOrPin() {
        val body = orderBody(draft.copy(pin = null, notes = " No onions "), 12000, null)
        assertEquals("collection", body["fulfilment"]!!.jsonPrimitive.content)
        assertEquals("No onions", body["notes"]!!.jsonPrimitive.content)
        assertTrue(body.keys.none { "delivery_" in it })
    }

    @Test fun refusalKeepsTheServersReasonAndTheSession() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(refused(409, "price_changed"))
            server.enqueue(refused(403, "forbidden"))
            val changed = runCatching { repo(server).placeOrder(draft, 1, null, "order-key-2") }.exceptionOrNull() as IdentityException
            assertEquals("price_changed", changed.code)
            // A closed business must not sign the rider out, which is what a 403 means elsewhere.
            val closed = runCatching { repo(server).branches("7") }.exceptionOrNull() as IdentityException
            assertEquals(IdentityError.Invalid, closed.reason)
            assertNotNull(store.value)
        }
    }

    @Test fun codeIsReadOnlyInItsExactShape() {
        assertEquals("4821", readOrder(obj(order())).code)
        assertEquals(now, readOrder(obj(order())).createdAt)
        assertNull(readOrder(obj(order("preparing", "null"))).code)
        assertThrows(IdentityException::class.java) { readOrder(obj(order(code = "\"48\""))) }
    }

    @Test fun menuKeepsOnlyPricedProductsOfTheAskedBranch() {
        val data = obj("""{"business":{"id":7,"name":"x"},"location":{"id":3,"label":"y"},"offerings":[
            {"id":1,"kind":"product","name":"Pilau","category":"meals","price_tzs":6000,"member_benefit":{"offer_id":5,"title":{"en":"10% off","sw":"Punguzo 10%"},"saving_tzs":600}},
            {"id":2,"kind":"product","name":"No price","category":null,"price_tzs":null,"member_benefit":null},
            {"id":3,"kind":"service","name":"Catering","category":null,"price_tzs":9000,"member_benefit":null}]}""")
        val item = readMenu(data, "7", "3", "sw").single()
        assertEquals("Pilau", item.name)
        assertEquals(600L, item.benefit?.saving)
        assertEquals("Punguzo 10%", item.benefit?.title)
        assertThrows(IdentityException::class.java) { readMenu(data, "7", "4", "sw") }
    }

    @Test fun quoteReadsTheBenefitInTheRidersLanguage() {
        val quote = readBasketQuote(obj("""{"business":{"id":7,"name":"x"},"location":{"id":3,"label":"y"},"offer":{"id":5,"title":{"en":"10% off","sw":"Punguzo 10%"}},
            "items":[{"offering_id":1,"name":"Pilau","quantity":1,"unit_price_tzs":6000,"discount_tzs":600,"total_tzs":5400}],"gross_tzs":6000,"discount_tzs":600,"total_tzs":5400,"currency":"TZS"}"""), "sw")
        assertEquals("Punguzo 10%", quote.offerTitle)
        assertEquals(5400L, quote.total)
    }

    private fun quote(delivery: String) = readBasketQuote(obj("""{"offer":null,"items":[],"gross_tzs":6000,"discount_tzs":0,"total_tzs":6000,"currency":"TZS","delivery":$delivery}"""), "en")

    @Test fun quoteTellsAFeeFromNoDriverFromNotAsked() {
        assertEquals(DeliveryQuote(3000), quote("""{"available":true,"reason":null,"fee_tzs":3000,"vehicle_type":"motorcycle","distance_meters":2400,"duration_seconds":480}""").delivery)
        assertEquals(DeliveryQuote(null), quote("""{"available":false,"reason":"too_far","fee_tzs":null}""").delivery)
        assertNull(quote("null").delivery)
        val asked = quoteBody("7", "3", mapOf("9" to 2), null, draft.pin)
        assertEquals("delivery", asked["fulfilment"]!!.jsonPrimitive.content)
        assertEquals(basketBody("7", "3", mapOf("9" to 2), null), quoteBody("7", "3", mapOf("9" to 2), null, null))
        // The server records no fee when the member was shown none.
        assertEquals(JsonNull, orderBody(draft, 12000, null)["expected_delivery_fee_tzs"])
    }

    @Test fun orderFollowsItsDriver() {
        fun with(delivery: String) = readOrder(JsonObject(obj(order()) + obj("""{"delivery_fee_tzs":3000,"delivery":$delivery}""")))
        val out = with("""{"id":1,"status":"out","driver":{"name":"Juma Ally","phone":"+255700000002","vehicle_type":"motorcycle","vehicle_make":"Boxer","vehicle_model":"BM150","vehicle_plate":"MC123ABC"},
            "position":{"latitude":-6.77,"longitude":39.25,"accuracy_meters":12,"position_at":"2026-12-29T10:00:00Z"},"pickup":{"latitude":-6.8,"longitude":39.2},"dropoff":{"latitude":-6.76,"longitude":39.24},"cash_to_collect_tzs":15000}""")
        assertEquals(3000L, out.fee)
        assertEquals(OrderDriver("Juma Ally", "+255700000002", "Boxer BM150, MC123ABC"), out.driver?.driver)
        assertEquals(-6.77, out.driver!!.position!!.latitude, 0.0)
        assertEquals(15000L, out.driver.cash)
        val searching = with("""{"id":1,"status":"searching","driver":null,"position":null,"dropoff":{"latitude":-6.76,"longitude":39.24},"cash_to_collect_tzs":15000}""")
        assertNull(searching.driver?.driver)
        assertNull(with("null").driver)
        assertNull(readOrder(obj(order())).fee)
    }

    @Test fun mapKeepsTheDriverAndTheClientInView() {
        val home = PlacePoint("home", -6.76, 39.24)
        fun zoom(offset: Double) = tz.co.ravu.rider.booking.zoomToFit(home, PlacePoint("driver", -6.76 + offset, 39.24))
        assertEquals(15, zoom(0.0))
        assertEquals(14, zoom(0.01))
        assertEquals(12, zoom(0.05))
    }

    @Test fun basketRespectsTheServersLimitsAndPicksTheBestBenefit() {
        assertEquals(mapOf("1" to 1), changeQuantity(emptyMap(), "1", 1))
        assertEquals(emptyMap<String, Int>(), changeQuantity(mapOf("1" to 1), "1", -1))
        assertEquals(99, changeQuantity(mapOf("1" to 99), "1", 1)["1"])
        val full = (1..30).associate { "$it" to 1 }
        assertEquals(full, changeQuantity(full, "31", 1))
        val menu = listOf(MenuItem("1", "a", null, 1000, Benefit("5", "A", 100)), MenuItem("2", "b", null, 1000, Benefit("6", "B", 150)))
        assertEquals("6", bestOffer(menu, mapOf("1" to 1, "2" to 1)))
        assertEquals("5", bestOffer(menu, mapOf("1" to 2, "2" to 1)))
        assertNull(bestOffer(menu, emptyMap()))
    }

    @Test fun bookingsAreLeftOutOfTheOrderList() {
        assertNull(readOrderSummary(obj("""{"reference":"BKG-AB12CD34","type":"service_booking","status":"requested"}""")))
    }
}
