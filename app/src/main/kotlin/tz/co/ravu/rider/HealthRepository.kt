package tz.co.ravu.rider

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

enum class ConnectionStatus { NotConfigured, Checking, Available, Unavailable }

class HealthRepository(private val baseUrl: HttpUrl?, client: OkHttpClient = OkHttpClient()) {
    private val healthClient = client.newBuilder()
        .followRedirects(false).followSslRedirects(false).callTimeout(8, TimeUnit.SECONDS).build()

    suspend fun check(): ConnectionStatus = withContext(Dispatchers.IO) {
        val url = baseUrl?.newBuilder()?.addPathSegment("health")?.build()
            ?: return@withContext ConnectionStatus.NotConfigured
        val request = Request.Builder().url(url).header("Accept", "application/json").get().build()
        try {
            healthClient.newCall(request).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body?.contentType()?.subtype != "json") {
                    return@use ConnectionStatus.Unavailable
                }
                val status = Json.parseToJsonElement(body.string()).jsonObject["status"]?.jsonPrimitive?.content
                if (status == "ok") ConnectionStatus.Available else ConnectionStatus.Unavailable
            }
        } catch (_: java.io.IOException) {
            ConnectionStatus.Unavailable
        } catch (_: IllegalArgumentException) {
            ConnectionStatus.Unavailable
        } catch (_: IllegalStateException) {
            ConnectionStatus.Unavailable
        }
    }
}
