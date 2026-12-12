package com.plexcinema.core.common

/**
 * DETAIL-006: bilingual texts for the layers without Android resources (domain, data, integrations, playback,
 * ViewModels). Compose screens take their texts from `values/` and `values-de/` strings; text built outside of
 * Compose (error messages, labels computed in the domain) picks its language here.
 *
 * `MainActivity` sets [english] whenever the app language changes. A text keeps the language it was built in,
 * so a message created before a switch stays in the old language until it is built again.
 */
object AppText {
    @Volatile
    var english: Boolean = false

    /** The German or English text for the current app language. */
    fun pick(de: String, en: String): String = if (english) en else de
}
