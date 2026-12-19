package tz.co.ravu.rider.identity

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Only constructed from EndpointPolicy in the running app. Tests use a local MockWebServer. */
class RiderApi(private val base: HttpUrl?, client: OkHttpClient = OkHttpClient()) {
    private val http = client.newBuilder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(15, TimeUnit.SECONDS).build()
    private val jsonMedia = "application/json".toMediaType()

    private fun request(method: String, path: String, token: String?, body: RequestBody?): Request {
        val url = base?.newBuilder()?.apply { path.split('/').forEach { addPathSegment(it) } }?.build()
            ?: throw IdentityException(IdentityError.Unconfigured)
        return Request.Builder().url(url).header("Accept", "application/json")
            .header("User-Agent", "RavuRider/0.2.0").apply {
                token?.let { header("Authorization", "Bearer $it") }
            }.method(method, body).build()
    }

    private fun failure(response: Response): IdentityException {
        val kind = when (response.code) {
            401 -> IdentityError.Unauthorized
            403 -> if (response.header("cf-mitigated") == "challenge") IdentityError.Unavailable else IdentityError.Forbidden
            422, 409 -> IdentityError.Invalid
            429 -> IdentityError.RateLimited
            else -> IdentityError.Unavailable
        }
        return IdentityException(kind, response.header("Retry-After")?.toLongOrNull()?.coerceIn(0, 3600) ?: 0)
    }

    private suspend fun send(method: String, path: String, token: String? = null, body: RequestBody? = null): JsonObject = withContext(Dispatchers.IO) {
        try {
            val payload = body ?: if (method == "POST" || method == "PATCH") "{}".toRequestBody(jsonMedia) else null
            http.newCall(request(method, path, token, payload)).execute().use { response ->
                if (!response.isSuccessful) throw failure(response)
                val content = response.body ?: throw IdentityException(IdentityError.BadResponse)
                if (content.contentType()?.subtype != "json" || content.source().request(1_048_577L)) throw IdentityException(IdentityError.BadResponse)
                try { Json.parseToJsonElement(content.string()).jsonObject } catch (_: IllegalArgumentException) {
                    throw IdentityException(IdentityError.BadResponse)
                }
            }
        } catch (_: IOException) { throw IdentityException(IdentityError.Network) }
    }
    private suspend fun post(path: String, data: JsonObject, token: String? = null) = send("POST", path, token, data.toString().toRequestBody(jsonMedia)).child("data")
    suspend fun challenge(phone: String, registration: Registration?): Challenge {
        val envelope = send("POST", "auth/phone/challenge", body = buildJsonObject {
            put("phone", phone); put("purpose", if (registration == null) "login" else "register")
            registration?.let { put("role", "rider"); put("name", it.name); put("locale", it.locale); it.email?.let { email -> put("email", email) } }
        }.toString().toRequestBody(jsonMedia))
        return readChallenge(envelope)
    }
    private fun readChallenge(envelope: JsonObject): Challenge {
        val data = envelope.child("data")
        val now = Instant.parse(envelope.child("meta").required("server_time"))
        val expires = Instant.parse(data.required("expires_at"))
        return Challenge(data.required("challenge_id"), (expires.epochSecond - now.epochSecond).coerceIn(0, 300))
    }
    suspend fun verify(id: String, code: String): JsonObject = post("auth/phone/verify", buildJsonObject {
        put("challenge_id", id); put("code", code); put("refreshable", true); put("device_name", "Ravu Rider Android")
    })
    suspend fun refresh(secret: String): JsonObject = post("auth/refresh", buildJsonObject { put("refresh_token", secret) })
    suspend fun logout(token: String) { post("auth/logout", buildJsonObject {}, token) }
    suspend fun profile(token: String): RiderProfile {
        val profile = readRider(send("GET", "me", token).child("data").child("user"))
        val notes = send("GET", "riders/me", token).child("data").string("accessibility_notes").orEmpty()
        return profile.copy(accessibilityNotes = notes)
    }
    suspend fun update(token: String, name: String, locale: String, marketing: Boolean, whatsapp: Boolean) {
        send("PATCH", "me", token, buildJsonObject {
            put("name", name); put("locale", locale); put("marketing_consent", marketing); put("whatsapp_opt_in", whatsapp)
        }.toString().toRequestBody(jsonMedia))
    }
    suspend fun updateAccessibility(token: String, notes: String) {
        send("PATCH", "riders/me", token, buildJsonObject { put("accessibility_notes", notes) }.toString().toRequestBody(jsonMedia))
    }
    suspend fun contactChallenge(token: String, channel: String, target: String, proofId: String?, proofCode: String?): Challenge {
        val envelope = send("POST", "me/contact-challenges", token, buildJsonObject {
            put("channel", channel); put("target", target)
            if (proofId != null && proofCode != null) { put("reauth_challenge_id", proofId); put("reauth_code", proofCode) }
        }.toString().toRequestBody(jsonMedia))
        return readChallenge(envelope)
    }
    suspend fun verifyContact(token: String, id: String, code: String): Boolean {
        val result = post("me/contact-challenges/verify", buildJsonObject { put("challenge_id", id); put("code", code) }, token)
        if (!result.flag("valid")) throw IdentityException(IdentityError.Invalid)
        return result.flag("sessions_revoked")
    }
    suspend fun uploadPhoto(token: String, bytes: ByteArray, mime: String) {
        if (bytes.size > 5 * 1024 * 1024 || mime !in setOf("image/jpeg", "image/png", "image/webp")) throw IdentityException(IdentityError.Invalid)
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("file", "avatar", bytes.toRequestBody(mime.toMediaType())).build()
        send("POST", "me/photo", token, body)
    }
    suspend fun removePhoto(token: String) { send("DELETE", "me/photo", token) }
    suspend fun photo(token: String, id: String): ByteArray = withContext(Dispatchers.IO) {
        if (!id.matches(Regex("[0-9]+"))) throw IdentityException(IdentityError.BadResponse)
        try {
            http.newCall(request("GET", "users/$id/photo", token, null).newBuilder().header("Accept", "image/*").build()).execute().use { response ->
                if (!response.isSuccessful) throw failure(response)
                val body = response.body ?: throw IdentityException(IdentityError.BadResponse)
                if (body.contentType()?.type != "image" || body.source().request(5L * 1024 * 1024 + 1)) throw IdentityException(IdentityError.BadResponse)
                body.bytes()
            }
        } catch (_: IOException) { throw IdentityException(IdentityError.Network) }
    }
}
