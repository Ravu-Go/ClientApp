package tz.co.ravu.rider
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Fail closed for production, credentials, unexpected paths and insecure staging addresses. */
object EndpointPolicy {
    fun baseUrl(environment: String, configuredUrl: String): HttpUrl? {
        val url = configuredUrl.toHttpUrlOrNull() ?: return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty() ||
            url.query != null || url.fragment != null || url.encodedPath != "/api/v1/") return null
        return when (environment) {
            "staging" -> url.takeIf { it.isHttps && it.host == "staging-api.ravultd.com" && it.port == 443 }
            "dev" -> url.takeIf { it.host == "10.0.2.2" }
            else -> null
        }
    }
}
