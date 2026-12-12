package com.plexcinema.playback

import com.plexcinema.core.common.AppText
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import com.plexcinema.core.common.AppError

/**
 * Übersetzt Media3- und Plex-Fehler in verständliche Meldungen. Der erste Absatz sagt in normalen Worten, woran
 * es liegt; nach [DETAIL_SEPARATOR] folgt die genaue Angabe (HTTP-Status, Meldung des Plex-Servers, Media3-Code),
 * damit eine Ursache nachvollziehbar bleibt. Keine Stacktraces.
 */
object PlaybackErrorMapper {

    const val DETAIL_SEPARATOR = "\n\n"

    fun toUserMessage(error: PlaybackException): String {
        val http = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        val headline = http?.let(::httpStatusMessage) ?: when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                AppText.pick("Verbindung zum Plex Media Server unterbrochen. Bitte prüfe dein Netzwerk und versuche es erneut.", "Connection to the Plex Media Server was lost. Please check your network and try again.")

            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                AppText.pick("Der Plex Media Server hat den Stream nicht geliefert.", "The Plex Media Server did not deliver the stream.")

            PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ->
                AppText.pick("Unsichere Verbindung wurde blockiert. Bitte prüfe deine sichere Serververbindung in den Einstellungen.", "An insecure connection was blocked. Please check your secure server connection in the settings.")

            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                AppText.pick("Dieses Video- oder Audioformat wird auf diesem Gerät nicht direkt unterstützt.", "This video or audio format is not directly supported on this device.")

            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ->
                AppText.pick("Die Audioausgabe konnte nicht gestartet werden. Bitte prüfe die Tonspur oder dein Audio-Setup.", "Audio output could not be started. Please check the audio track or your audio setup.")

            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
                AppText.pick("Die Mediendatei konnte nicht gelesen werden.", "The media file could not be read.")

            else ->
                AppText.pick("Die Wiedergabe wurde unerwartet unterbrochen. Bitte versuche es erneut.", "Playback stopped unexpectedly. Please try again.")
        }
        return withDetail(headline, http?.let { "HTTP $it" } ?: error.errorCodeName)
    }

    fun toUserMessage(error: AppError): String {
        val headline = when (error) {
            is AppError.Auth ->
                AppText.pick("Plex hat die Anfrage nicht zugelassen oder du bist nicht angemeldet. Prüfe in den Einstellungen die Anmeldung und die Freigabe dieses Profils.", "Plex did not allow the request, or you are not signed in. Check the sign-in and this profile's access in the settings.")
            is AppError.CleartextBlocked ->
                AppText.pick("Unsichere Verbindung wurde blockiert. Plexflix nutzt für Streams ausschließlich verschlüsseltes HTTPS.", "An insecure connection was blocked. Plexflix only uses encrypted HTTPS for streams.")
            // An IOException (cause set) means no answer arrived; without a cause the server answered with an error status.
            is AppError.Network ->
                if (error.cause != null)
                    AppText.pick("Der Plex Media Server ist derzeit nicht erreichbar. Bitte prüfe Netzwerk und Serverstatus.", "The Plex Media Server is currently unreachable. Please check the network and server status.")
                else
                    AppText.pick("Der Plex Media Server hat die Anfrage mit einem Fehler beantwortet.", "The Plex Media Server answered the request with an error.")
            is AppError.NotFound ->
                AppText.pick("Dieser Titel ist auf dem Plex Media Server derzeit nicht verfügbar.", "This title is currently not available on the Plex Media Server.")
            is AppError.Unknown ->
                AppText.pick("Plex konnte die Wiedergabe nicht vorbereiten.", "Plex could not prepare playback.")
        }
        return withDetail(headline, error.message)
    }

    /** Plain-words reason for an HTTP status the server sent for the stream; null for statuses without a specific meaning. */
    internal fun httpStatusMessage(status: Int): String? = when {
        status == 401 || status == 403 ->
            AppText.pick("Plex hat den Zugriff auf den Stream abgelehnt. Melde dich erneut an oder prüfe die Freigabe dieses Profils.", "Plex refused access to the stream. Sign in again or check this profile's access.")
        status == 404 ->
            AppText.pick("Der Stream wurde auf dem Plex Media Server nicht gefunden. Die Datei oder die Übertragungssitzung gibt es nicht mehr.", "The stream was not found on the Plex Media Server. The file or the transcode session no longer exists.")
        status == 503 ->
            AppText.pick("Der Plex Media Server ist überlastet oder kann den Stream gerade nicht umwandeln. Versuche es später erneut.", "The Plex Media Server is overloaded or cannot convert the stream right now. Try again later.")
        status >= 500 ->
            AppText.pick("Der Plex Media Server meldet einen internen Fehler beim Bereitstellen des Streams.", "The Plex Media Server reports an internal error while providing the stream.")
        else -> null
    }

    private fun withDetail(headline: String, detail: String): String =
        if (detail.isBlank()) headline else headline + DETAIL_SEPARATOR + detail
}
