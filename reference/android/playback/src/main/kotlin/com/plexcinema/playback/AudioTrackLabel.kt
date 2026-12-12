package com.plexcinema.playback

import java.util.Locale

/**
 * Anzeige einer Tonspur im Player-Panel.
 *
 * Plex- und Container-Titel wiederholen oft Sprache und Technik („English (EAC3 5.1)“, „Englisch“),
 * die schon in [AudioTrackOption.languageLabel] und [AudioTrackOption.displayDetails] stehen.
 * Hier bleibt vom Zusatz nur, was neue Information trägt (z. B. „Kommentar“, „Audiodeskription“).
 *
 * Reine Anzeige: [AudioTrackOption.displayTitle] bleibt unverändert, weil die Spurwahl darüber
 * wiederhergestellt wird.
 */
object AudioTrackLabel {

    private val technicalTokens = setOf(
        "e", "aac", "ac3", "ac-3", "eac3", "e-ac3", "e-ac-3", "dts", "dts-hd", "hd", "ma", "x", "truehd", "atmos",
        "dolby", "digital", "plus", "dd", "dd+", "ddp", "flac", "opus", "mp3", "pcm", "lpcm", "vorbis",
        "mono", "stereo", "surround", "kbps", "kbit/s", "channel", "channels", "ch", "audio", "track", "spur",
        "default", "standard", "original"
    )

    private val channelPattern = Regex("""^\d(\.\d)?(ch)?$""", RegexOption.IGNORE_CASE)
    private val numberPattern = Regex("""^\d+$""")

    /** Titelzeile: Sprache, dahinter nur ein Zusatz mit eigener Bedeutung. */
    fun title(option: AudioTrackOption): String {
        val extra = meaningfulExtra(option.extraLabel, option.languageLabel, option.languageCode)
        return if (extra == null) option.languageLabel else "${option.languageLabel} · $extra"
    }

    internal fun meaningfulExtra(extra: String?, languageLabel: String, languageCode: String?): String? {
        if (extra.isNullOrBlank()) return null
        val languageNames = languageNames(languageLabel, languageCode)
        val words = extra
            .replace(Regex("""\([^)]*\)"""), " ")
            .split(Regex("""[\s·,/|\-–—]+"""))
            .map { it.trim().trim('(', ')', '[', ']') }
            .filter { it.isNotEmpty() }
            .filterNot { word ->
                val w = word.lowercase(Locale.ROOT)
                w in technicalTokens || w in languageNames || channelPattern.matches(w) || numberPattern.matches(w)
            }
        return words.joinToString(" ").takeIf { it.isNotBlank() }
    }

    private fun languageNames(languageLabel: String, languageCode: String?): Set<String> {
        val names = mutableSetOf(languageLabel.lowercase(Locale.ROOT))
        val code = languageCode?.takeIf { it.isNotBlank() } ?: return names
        val locale = Locale.forLanguageTag(code)
        listOf(Locale.ENGLISH, Locale.GERMAN, locale).forEach { display ->
            locale.getDisplayLanguage(display).takeIf { it.isNotBlank() }?.let { names += it.lowercase(Locale.ROOT) }
        }
        names += code.lowercase(Locale.ROOT)
        locale.isO3Language.takeIf { it.isNotBlank() }?.let { names += it.lowercase(Locale.ROOT) }
        return names
    }
}
