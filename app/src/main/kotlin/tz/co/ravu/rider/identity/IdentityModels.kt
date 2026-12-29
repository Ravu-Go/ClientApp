package tz.co.ravu.rider.identity

import kotlinx.serialization.json.*
import java.time.Instant

enum class IdentityError { Network, Unconfigured, Invalid, Unauthorized, Forbidden, RateLimited, Unavailable, BadResponse, SessionLost, Storage }

class IdentityException(val reason: IdentityError, val retryAfter: Long = 0, val code: String? = null) : Exception(reason.name)

fun normalizePhone(input: String): String? {
    val value = input.trim().replace(Regex("[ ()-]"), "")
    val national = when {
        value.startsWith("+255") -> value.removePrefix("+255")
        value.startsWith("255") -> value.removePrefix("255")
        value.startsWith("0") -> value.drop(1)
        else -> value
    }
    return if (Regex("[67][0-9]{8}").matches(national)) "+255$national" else null
}

data class Registration(val name: String, val locale: String, val email: String? = null)
data class Challenge(val id: String, val seconds: Long)
data class RiderProfile(
    val id: String, val name: String, val phone: String, val email: String?,
    val phoneVerified: Boolean, val emailVerified: Boolean, val locale: String,
    val marketingConsent: Boolean, val whatsappOptIn: Boolean, val hasPhoto: Boolean,
    val accessibilityNotes: String = "",
)

class RiderSession(
    val access: String, val refresh: String, val accessExpiry: Instant, val refreshExpiry: Instant,
    val userId: String,
) {
    override fun toString() = "RiderSession(redacted)"
    fun encode(): String = buildJsonObject {
        put("access", access); put("refresh", refresh)
        put("accessExpiry", accessExpiry.toString()); put("refreshExpiry", refreshExpiry.toString())
        put("userId", userId)
    }.toString()

    companion object {
        fun decode(value: String): RiderSession {
            val obj = Json.parseToJsonElement(value).jsonObject
            return RiderSession(obj.required("access"), obj.required("refresh"), Instant.parse(obj.required("accessExpiry")),
                Instant.parse(obj.required("refreshExpiry")), obj.required("userId"))
        }
    }
}

internal fun JsonObject.string(name: String): String? = (get(name) as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.required(name: String): String = string(name)?.takeIf { it.isNotBlank() }
    ?: throw IdentityException(IdentityError.BadResponse)
internal fun JsonObject.flag(name: String): Boolean = (get(name) as? JsonPrimitive)?.booleanOrNull ?: false
internal fun JsonObject.child(name: String): JsonObject = get(name) as? JsonObject ?: throw IdentityException(IdentityError.BadResponse)

internal fun readRider(user: JsonObject): RiderProfile {
    if (user.string("role") != "rider" || user.string("status") != "active") throw IdentityException(IdentityError.Forbidden)
    val id = user.required("id")
    if (!id.matches(Regex("[0-9]+"))) throw IdentityException(IdentityError.BadResponse)
    return RiderProfile(id, user.required("name"), user.required("phone"), user.string("email"),
        user.string("phone_verified_at") != null, user.string("email_verified_at") != null,
        user.required("locale").takeIf { it in listOf("en", "sw") } ?: "en",
        user.flag("marketing_consent"), user.flag("whatsapp_opt_in"), user.string("photo_url") != null)
}
