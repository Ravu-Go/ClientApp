package tz.co.ravu.rider.trip

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import tz.co.ravu.rider.identity.*
import java.util.concurrent.TimeUnit

internal data class TripSocketConfig(val key: String, val host: String, val port: Int) {
    val url: HttpUrl get() = "https://$host:$port/".toHttpUrl().newBuilder().addPathSegment("app").addPathSegment(key)
        .addQueryParameter("protocol", "7").addQueryParameter("client", "ravu-android").addQueryParameter("version", "1.0").build()
}
internal data class SocketIdentity(val userId: String, val tokenId: String) {
    fun channels(ride: ActiveTrip): Set<String> = buildSet {
        add("private-session.$tokenId.user.$userId")
        if (ride.canContact) add("private-session.$tokenId.ride.${ride.id}.${ride.epoch}")
    }
}
internal fun readTripSocketConfig(value: JsonObject?): TripSocketConfig? {
    if (value?.flag("available") != true) return null
    val key = value.string("key") ?: return null
    val host = value.string("host") ?: return null
    val port = value.string("port")?.toIntOrNull() ?: return null
    // The access token is sent only to the existing configured API by RiderApi.
    if (host != "staging-api.ravultd.com" || port != 443 || !key.matches(Regex("[A-Za-z0-9_-]{1,128}"))) return null
    return TripSocketConfig(key, host, port)
}

internal enum class SocketSignal { Connected, Invalidate, Disconnected }

/** Pusher protocol signals only invalidate data. No message body or coordinates are trusted from the socket. */
internal class TripSocket(private val client: OkHttpClient = OkHttpClient.Builder().followRedirects(false)
    .followSslRedirects(false).pingInterval(25, TimeUnit.SECONDS).build()) {
    fun events(url: HttpUrl, channels: Set<String>, authorize: suspend (String, String) -> String) = callbackFlow {
        val subscribed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val producer = this
        val socket = client.newWebSocket(Request.Builder().url(url).header("Origin", "${url.scheme}://${url.host}:${url.port}").build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.length > 65536) return
                val envelope = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                val event = envelope.string("event") ?: return
                val channel = envelope.string("channel")
                when (event) {
                    "pusher:connection_established" -> {
                        val data = runCatching { Json.parseToJsonElement(envelope.required("data")).jsonObject }.getOrNull() ?: return
                        val socketId = data.string("socket_id")?.takeIf { it.matches(Regex("[0-9]+\\.[0-9]+")) } ?: return
                        producer.launch {
                            try {
                                for (name in channels) {
                                    val auth = authorize(socketId, name)
                                    val body = buildJsonObject { put("event", "pusher:subscribe"); putJsonObject("data") { put("channel", name); put("auth", auth) } }
                                    if (!webSocket.send(body.toString())) { close(); break }
                                }
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { close() }
                        }
                    }
                    "pusher_internal:subscription_succeeded" -> if (channel != null && channel in channels) {
                        subscribed.add(channel); if (subscribed.containsAll(channels)) trySend(SocketSignal.Connected)
                    }
                    "pusher:ping" -> webSocket.send("{\"event\":\"pusher:pong\",\"data\":{}}")
                    "pusher:error", "pusher_internal:subscription_error" -> close()
                    else -> if (channel != null && channel in subscribed && (event.startsWith("ride.") || event.startsWith("incident.") || event == "driver.position.updated")) trySend(SocketSignal.Invalidate)
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { close() }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { close() }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); close() }
        })
        val deadline = launch { delay(12000); if (!subscribed.containsAll(channels)) close() }
        awaitClose { deadline.cancel(); socket.cancel() }
    }
}
