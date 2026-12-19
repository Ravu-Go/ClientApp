package tz.co.ravu.rider

import org.junit.Assert.*
import org.junit.Test

class EndpointPolicyTest {
    @Test fun stagingUsesVerifiedHttpsOrigin() {
        assertNotNull(EndpointPolicy.baseUrl("staging", "https://staging-api.ravultd.com/api/v1/"))
        listOf("", "http://staging-api.ravultd.com/api/v1/", "https://api.ravultd.com/api/v1/",
            "https://staging-api.ravultd.com.example.org/api/v1/", "https://user:pass@staging-api.ravultd.com/api/v1/",
            "https://staging-api.ravultd.com:444/api/v1/", "https://staging-api.ravultd.com/api/v1/?token=x"
        ).forEach { assertNull(EndpointPolicy.baseUrl("staging", it)) }
    }

    @Test fun emulatorIsDevOnlyAndProdIsUnavailable() {
        assertNotNull(EndpointPolicy.baseUrl("dev", "http://10.0.2.2:8000/api/v1/"))
        assertNull(EndpointPolicy.baseUrl("staging", "http://10.0.2.2:8000/api/v1/"))
        assertNull(EndpointPolicy.baseUrl("prod", "https://staging-api.ravultd.com/api/v1/"))
    }
}
