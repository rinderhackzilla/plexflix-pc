package com.plexcinema.domain.artwork

import java.net.URI
import java.net.URLDecoder

/**
 * Stable identity of one artwork source, independent of host, requested size and credentials.
 * The second identity level is the pixel fingerprint in [ArtworkSample].
 */
@JvmInline
value class ArtworkIdentity(val sourceKey: String) {
    companion object {
        private val SIZE_AND_AUTH_PARAMS = setOf(
            "width", "height", "minsize", "upscale", "quality", "format", "x-plex-token", "token", "size", "w", "h",
        )
        private val TMDB_SIZE = Regex("^/t/p/[^/]+/")

        /**
         * - Plex transcoder (`/photo/:/transcode?url=...`): server + decoded inner path.
         * - TMDB: file path without the size segment.
         * - Anything else: path plus remaining query parameters, without size or token parameters.
         */
        fun fromUrl(url: String, serverId: String? = null): ArtworkIdentity {
            val uri = runCatching { URI(url.trim()) }.getOrNull()
                ?: return ArtworkIdentity("raw:" + url.substringBefore('?'))
            val path = uri.rawPath.orEmpty()
            val params = uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.map { p ->
                val name = decode(p.substringBefore('='))
                name to decode(p.substringAfter('=', ""))
            }
            val inner = params.firstOrNull { it.first == "url" }?.second
            if (path.endsWith("/photo/:/transcode") && !inner.isNullOrBlank()) {
                return ArtworkIdentity("plex:${serverId.orEmpty()}:${inner.substringBefore('?')}")
            }
            if (uri.host.orEmpty().endsWith("tmdb.org")) {
                return ArtworkIdentity("tmdb:" + path.replace(TMDB_SIZE, "/"))
            }
            val kept = params.filter { it.first.lowercase() !in SIZE_AND_AUTH_PARAMS }
                .sortedBy { it.first }
                .joinToString("&") { "${it.first}=${it.second}" }
            val prefix = if (serverId.isNullOrBlank()) "url:" else "plex:$serverId:"
            return ArtworkIdentity(prefix + path + if (kept.isEmpty()) "" else "?$kept")
        }

        private fun decode(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
    }
}
