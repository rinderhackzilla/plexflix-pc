package com.plexcinema.data.network

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.SecretRedactor
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

class CleartextBlockedException(val host: String) :
    IOException(AppText.pick("Unverschlüsselter HTTP-Verkehr zu '$host' durch LAN-Policy blockiert (ADR-005).", "Unencrypted HTTP traffic to '$host' blocked by the LAN policy (ADR-005)."))

/**
 * Setzt die Cleartext-Policy auf App-Ebene durch (ADR-005), da network_security_config.xml
 * keine CIDR-Bereiche unterstützt: HTTP ist nur für private Netze (RFC 1918 / Link-Local / Loopback)
 * oder explizit vom Nutzer bestätigte Hosts zulässig.
 */
class NetworkPolicyInterceptor(
    private val confirmedHttpHostsProvider: () -> Set<String> = { emptySet() }
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        if (!url.isHttps) {
            val host = url.host
            if (!isAllowedCleartextHost(host, confirmedHttpHostsProvider())) {
                throw CleartextBlockedException(host)
            }
        }
        return chain.proceed(request)
    }

    companion object {
        fun isAllowedCleartextHost(host: String, confirmedHosts: Set<String> = emptySet()): Boolean {
            if (host in confirmedHosts) return true
            if (host.equals("localhost", ignoreCase = true) || host.endsWith(".local", ignoreCase = true)) {
                return true
            }
            return isPrivateLiteralIp(host)
        }

        private fun isPrivateLiteralIp(host: String): Boolean {
            val ipv4Regex = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")
            val match = ipv4Regex.matchEntire(host) ?: return host == "::1"
            val octets = match.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (octets.size != 4 || octets.any { it !in 0..255 }) return false
            val addr = InetAddress.getByAddress(octets.map { it.toByte() }.toByteArray())
            return addr.isSiteLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress
        }
    }
}

/**
 * Ein gemeinsamer OkHttp-Client für API, Media3 (OkHttpDataSource) und Coil (ADR-005 / ADR-010).
 */
@Singleton
class HttpClientFactory @Inject constructor(
    private val logger: AppLogger
) {
    fun create(confirmedHttpHostsProvider: () -> Set<String> = { emptySet() }): OkHttpClient {
        val logging = HttpLoggingInterceptor { msg ->
            logger.d("HTTP", SecretRedactor.redactUrlOrText(msg))
        }.apply {
            level = HttpLoggingInterceptor.Level.BASIC
            redactHeader("X-Plex-Token")
            redactHeader("X-Api-Key")
            redactHeader("Cookie")
            redactHeader("Set-Cookie")
            redactHeader("Authorization")
        }

        return OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .addInterceptor(NetworkPolicyInterceptor(confirmedHttpHostsProvider))
            .addInterceptor(logging)
            // Again per hop: a redirect must not leave the home network unencrypted.
            .addNetworkInterceptor(NetworkPolicyInterceptor(confirmedHttpHostsProvider))
            .build()
    }
}
