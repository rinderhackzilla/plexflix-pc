package com.plexcinema.domain.usecase

import java.text.DateFormat
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** TMDB birthday („1995-05-04“) in the app language; anything else stays as delivered. */
object BirthdayText {
    fun format(iso: String, locale: Locale): String {
        // java.text, not java.time: minSdk 25.
        val utc = TimeZone.getTimeZone("UTC")
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = utc; isLenient = false }
        val position = ParsePosition(0)
        val date = parser.parse(iso, position)?.takeIf { position.index == iso.length } ?: return iso
        return DateFormat.getDateInstance(DateFormat.LONG, locale).apply { timeZone = utc }.format(date)
    }
}
