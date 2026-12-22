package tz.co.ravu.rider.account

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import tz.co.ravu.rider.identity.IdentityException

class AccountModelsTest {
    private val receipt = Json.parseToJsonElement("""{"ride_id":9,"fare_amount":6000,"currency":"TZS","commission_amount":0,"driver_amount":6000,"payment_method":"cash_direct_to_driver","fare_collected_at":null,"ended_at":"2026-12-01T10:00:00Z","estimated_distance_meters":4000,"estimated_duration_seconds":900,"trip_duration_seconds":840,"driver_name":"Example driver"}""").jsonObject
    @Test fun cashIsDueUntilConfirmed() {
        assertFalse(readReceipt(receipt,"9").paid)
        assertTrue(readReceipt(JsonObject(receipt + ("fare_collected_at" to JsonPrimitive("2026-12-01T10:01:00Z"))),"9").paid)
    }
    @Test fun mismatchedReceiptIsRejected() {
        assertThrows(IdentityException::class.java) { readReceipt(receipt,"8") }
    }
    @Test fun anotherAccountsRecordsAreRejected() {
        val foreign = buildJsonObject { put("user_id", "8") }
        assertThrows(IdentityException::class.java) { readCase(foreign,"9") }
        assertThrows(IdentityException::class.java) { readNotice(foreign,"9","en") }
    }
}
