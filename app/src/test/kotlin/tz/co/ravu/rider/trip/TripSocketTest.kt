package tz.co.ravu.rider.trip

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import tz.co.ravu.rider.identity.RiderApi

class TripSocketTest {
    @Test fun authenticatesPrivateChannelAndInvalidatesOnlySubscribedEvents() = runBlocking {
        MockWebServer().use { server ->
            val channel = "private-session.12.user.42"
            server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send("""{"event":"pusher:connection_established","data":"{\"socket_id\":\"123.456\"}"}""")
                }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val data = Json.parseToJsonElement(text).jsonObject["data"]!!.jsonObject
                    assertEquals(channel, data["channel"]!!.jsonPrimitive.content)
                    assertEquals("test-auth", data["auth"]!!.jsonPrimitive.content)
                    webSocket.send("""{"event":"pusher_internal:subscription_succeeded","channel":"$channel","data":"{}"}""")
                    webSocket.send("""{"event":"ride.accepted","channel":"private-session.99.user.99","data":"{}"}""")
                    webSocket.send("""{"event":"ride.pool.changed","channel":"$channel","data":"{}"}""")
                }
            }))
            val client = TripSocket()
            val events = withTimeout(10000) { client.events(server.url("/app/test"), setOf(channel)) { socket, name ->
                assertEquals("123.456", socket); assertEquals(channel, name); "test-auth"
            }.take(2).toList() }
            assertEquals(listOf(SocketSignal.Connected, SocketSignal.Invalidate), events)
        }
    }

    @Test fun publicConfigRejectsAnotherHostAndAuthUsesBearerApi() = runBlocking {
        fun config(host: String) = Json.parseToJsonElement("""{"available":true,"key":"public-key","host":"$host","port":443}""").jsonObject
        assertNull(readTripSocketConfig(config("example.com")))
        assertEquals("staging-api.ravultd.com", readTripSocketConfig(config("staging-api.ravultd.com"))!!.url.host)
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"auth":"valid-signature"}"""))
            val api = RiderApi(server.url("/api/v1/"))
            assertEquals("valid-signature", api.socketAuth("12|secret", "123.456", "private-session.12.user.42"))
            val request = server.takeRequest()
            assertEquals("/api/v1/broadcasting/auth", request.path)
            assertEquals("Bearer 12|secret", request.getHeader("Authorization"))
            assertEquals("private-session.12.user.42", Json.parseToJsonElement(request.body.readUtf8()).jsonObject["channel_name"]!!.jsonPrimitive.content)
        }
    }
}
