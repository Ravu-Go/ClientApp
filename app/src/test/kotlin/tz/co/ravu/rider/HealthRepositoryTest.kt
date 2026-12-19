package tz.co.ravu.rider

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthRepositoryTest {
    @Test fun confirmsOnlyRealOkJson() = runBlocking {
        MockWebServer().use { server ->
            val repository = HealthRepository(server.url("/api/v1/"))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"status":"ok"}"""))
            assertEquals(ConnectionStatus.Available, repository.check())
            assertEquals("/api/v1/health", server.takeRequest().path)
            server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody("<html>challenge</html>"))
            assertEquals(ConnectionStatus.Unavailable, repository.check())
        }
    }

    @Test fun rejectsRedirectsAndUnconfiguredEnvironment() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://api.ravultd.com/"))
            assertEquals(ConnectionStatus.Unavailable, HealthRepository(server.url("/api/v1/")).check())
            assertEquals(1, server.requestCount)
            assertEquals(ConnectionStatus.NotConfigured, HealthRepository(null).check())
        }
    }
}
