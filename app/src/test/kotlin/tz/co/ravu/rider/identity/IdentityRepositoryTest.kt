package tz.co.ravu.rider.identity

import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

private class MemoryStorage(var value: RiderSession? = null) : SessionStorage {
    override fun read() = value
    override fun save(session: RiderSession) { value = session }
    override fun clear() { value = null }
}

class IdentityRepositoryTest {
    private val now = Instant.parse("2026-12-19T10:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val user = """{"id":42,"name":"Test rider","phone":"+255712345678","email":null,"phone_verified_at":"2026-12-19T10:00:00Z","email_verified_at":null,"role":"rider","status":"active","locale":"sw","marketing_consent":false,"whatsapp_opt_in":false,"photo_url":null}"""
    private fun json(data: String, status: Int = 200) = MockResponse().setResponseCode(status)
        .setHeader("Content-Type", "application/json").setBody("""{"data":$data,"meta":{"server_time":"2026-12-19T10:00:00Z"}}""")
    private fun session(role: String = "rider"): String {
        val account = Json.parseToJsonElement(user).jsonObject.toMutableMap()
        account["role"] = JsonPrimitive(role)
        return """{"user":${JsonObject(account)},"token":"fixture-access","refresh_token":"fixture-refresh","expires_at":"2026-12-19T10:15:00Z","refresh_expires_at":"2027-01-18T10:00:00Z","mfa_enrollment_required":false}"""
    }
    private fun MockWebServer.profile() {
        enqueue(json("""{"user":$user}"""))
        enqueue(json("""{"accessibility_notes":"Fictional note"}"""))
    }
    private fun oldSession(expired: Boolean = false) = RiderSession("old-access", "old-refresh",
        now.plusSeconds(if (expired) -1 else 900), now.plusSeconds(86400), "42")
    private fun repo(server: MockWebServer, store: MemoryStorage) = IdentityRepository(RiderApi(server.url("/api/v1/")), store, clock)

    @Test fun normalizesTanzanianNumbersAndRejectsUnsupported() {
        listOf("0712 345 678", "+255712345678", "712345678", "255712345678", "712-345-678")
            .forEach { assertEquals("+255712345678", normalizePhone(it)) }
        listOf("+254712345678", "0123", "123456789", "07123456789", "abc712345678")
            .forEach { assertNull(normalizePhone(it)) }
    }

    @Test fun registrationAndOtpReturnOnlyAnActivelyVerifiedRiderProfile() = runBlocking {
        MockWebServer().use { server ->
            val store = MemoryStorage()
            val repo = repo(server, store)
            server.enqueue(json("""{"challenge_id":"fixture-id","expires_at":"2026-12-19T10:05:00Z","delivery_status":"queued"}""", 202))
            val challenge = repo.challenge("+255712345678", Registration("Test rider", "sw"))
            assertEquals(300L, challenge.seconds)
            val request = server.takeRequest()
            val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
            assertEquals("/api/v1/auth/phone/challenge", request.path)
            assertEquals("register", body["purpose"]?.jsonPrimitive?.content)
            assertEquals("rider", body["role"]?.jsonPrimitive?.content)
            assertFalse(body.containsKey("email"))
            assertNull(store.value)
            server.enqueue(json(session()))
            server.profile()
            val profile = repo.verify(challenge.id, "123456")
            assertEquals("Test rider", profile.name)
            assertEquals("Fictional note", profile.accessibilityNotes)
            val verifyBody = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            assertTrue(verifyBody["refreshable"]!!.jsonPrimitive.boolean)
            assertEquals("Bearer fixture-access", server.takeRequest().getHeader("Authorization"))
            assertEquals("Bearer fixture-access", server.takeRequest().getHeader("Authorization"))
            assertEquals("fixture-refresh", store.value?.refresh)
        }
    }

    @Test fun nonRiderTokenIsRevokedAndNeverStored() = runBlocking {
        MockWebServer().use { server ->
            val store = MemoryStorage()
            val repo = repo(server, store)
            server.enqueue(json(session("driver")))
            server.enqueue(json("""{"logged_out":true}"""))
            try { repo.verify("fixture-id", "123456"); fail("Accepted a driver") }
            catch (e: IdentityException) { assertEquals(IdentityError.Forbidden, e.reason) }
            assertNull(store.value)
            server.takeRequest()
            assertEquals("/api/v1/auth/logout", server.takeRequest().path)
        }
    }

    @Test fun concurrentRestoreRotatesAnExpiredSessionOnlyOnce() = runBlocking {
        MockWebServer().use { server ->
            val store = MemoryStorage(oldSession(expired = true))
            val repo = repo(server, store)
            server.enqueue(json(session()))
            server.profile(); server.profile()
            val first = async { repo.restore() }
            val second = async { repo.restore() }
            assertEquals("42", first.await()?.id)
            assertEquals("42", second.await()?.id)
            val paths = List(5) { server.takeRequest().path }
            assertEquals(1, paths.count { it == "/api/v1/auth/refresh" })
            assertEquals("fixture-refresh", store.value?.refresh)
        }
    }

    @Test fun ambiguousRefreshClearsPairWithoutReplayingCredential() = runBlocking {
        MockWebServer().use { server ->
            val store = MemoryStorage(oldSession(expired = true))
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
            try { repo(server, store).restore(); fail("Kept ambiguous session") }
            catch (e: IdentityException) { assertEquals(IdentityError.SessionLost, e.reason) }
            assertNull(store.value)
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun verifiedContactChangeClearsAllLocalSessionCredentials() = runBlocking {
        MockWebServer().use { server ->
            val store = MemoryStorage(oldSession())
            val repo = repo(server, store)
            server.enqueue(json("""{"challenge_id":"target-id","expires_at":"2026-12-19T10:05:00Z"}""", 202))
            repo.contactChallenge("email","test@example.test","current-id","123456")
            val data = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            assertEquals("current-id", data["reauth_challenge_id"]?.jsonPrimitive?.content)
            assertEquals("test@example.test", data["target"]?.jsonPrimitive?.content)
            server.enqueue(json("""{"valid":true,"contact_changed":true,"sessions_revoked":true}"""))
            assertNull(repo.verifyContact("target-id","654321"))
            assertNull(store.value)
        }
    }

    @Test fun logoutAlwaysClearsLocallyEvenIfRevocationFails() = runBlocking {
        MockWebServer().use { server ->
            val store = MemoryStorage(oldSession())
            server.enqueue(MockResponse().setResponseCode(503))
            assertFalse(repo(server, store).signOut())
            assertNull(store.value)
            assertEquals("/api/v1/auth/logout", server.takeRequest().path)
        }
    }

    @Test fun challengeRateLimitAndHtmlChallengeNeverLookLikeIdentitySuccess() = runBlocking {
        MockWebServer().use { server ->
            val api = RiderApi(server.url("/api/v1/"))
            server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "45"))
            try { api.challenge("+255712345678", null); fail() }
            catch (e: IdentityException) { assertEquals(IdentityError.RateLimited, e.reason); assertEquals(45L, e.retryAfter) }
            server.enqueue(MockResponse().setResponseCode(403).setHeader("cf-mitigated", "challenge"))
            try { api.challenge("+255712345678", null); fail() }
            catch (e: IdentityException) { assertEquals(IdentityError.Unavailable, e.reason) }
        }
    }
}
