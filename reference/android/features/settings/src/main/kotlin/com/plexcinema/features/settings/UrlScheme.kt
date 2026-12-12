package com.plexcinema.features.settings

/** Protocol picked in the address forms; the address itself is shown and typed without it. */
internal enum class UrlScheme(val prefix: String) { HTTPS("https://"), HTTP("http://") }

/** Splits a stored URL into protocol and address; no protocol means https. */
internal fun splitScheme(url: String): Pair<UrlScheme, String> {
    val t = url.trim()
    return when {
        t.startsWith(UrlScheme.HTTP.prefix, ignoreCase = true) -> UrlScheme.HTTP to t.substring(UrlScheme.HTTP.prefix.length)
        t.startsWith(UrlScheme.HTTPS.prefix, ignoreCase = true) -> UrlScheme.HTTPS to t.substring(UrlScheme.HTTPS.prefix.length)
        else -> UrlScheme.HTTPS to t
    }
}

/** Joins protocol and address; a protocol typed into the address anyway wins. Blank address = blank URL. */
internal fun joinScheme(scheme: UrlScheme, address: String): String {
    val t = address.trim()
    if (t.isEmpty()) return ""
    val (typed, rest) = splitScheme(t)
    val explicit = t.startsWith("http://", true) || t.startsWith("https://", true)
    return (if (explicit) typed else scheme).prefix + rest.trimEnd('/')
}
