package tz.co.ravu.rider.ecosystem

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import tz.co.ravu.rider.identity.IdentityException

class EcosystemModelsTest {
    private fun json(value:String)=Json.parseToJsonElement(value).jsonObject
    @Test fun memberPassRequiresCorrectOwnerAndOffer(){
        val pass=json("""{"code":"RVU-test","user_id":2,"partner_offer_id":3,"expires_at":"2027-01-01T10:00:00Z","used_at":null}""")
        assertEquals("RVU-test",readPass(pass,"2","3").code)
        assertThrows(IdentityException::class.java){readPass(pass,"1","3")}
        assertThrows(IdentityException::class.java){readPass(pass,"2","4")}
    }
    @Test fun onlyCompleteCurrentQuoteCanBeAccepted(){
        val now=Instant.parse("2026-12-01T10:00:00Z")
        val request=ServiceRequest("1","2","quoted",2,"Service",6000,"Complete terms",now.plusSeconds(60),now.plusSeconds(120))
        assertTrue(request.canDecide(now))
        assertFalse(request.copy(expires=now).canDecide(now))
        assertFalse(request.copy(terms=null).canDecide(now))
        assertFalse(request.copy(status="awaiting_quote").canDecide(now))
    }
    @Test fun foreignServiceAndRedemptionRecordsAreRejected(){
        val foreign=json("""{"user_id":2,"currency":"TZS"}""")
        assertThrows(IdentityException::class.java){readRequest(foreign,"3")}
        assertThrows(IdentityException::class.java){readRedemption(foreign,"3")}
    }
    @Test fun referralCreditAndEligibilityAreServerDriven(){
        val result=readReferrals(json("""{"code":"INVITE","rewards_enabled":false,"confirmed_credit_tzs":0,"referrals":[{"id":2,"status":"attributed"}]}"""))
        assertFalse(result.enabled)
        assertEquals(0L,result.credit)
        assertEquals("attributed",result.rows.single().status)
    }
}
