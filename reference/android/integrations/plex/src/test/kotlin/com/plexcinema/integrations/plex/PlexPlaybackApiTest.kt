package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.PlaybackMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class PlexPlaybackApiTest {

    private val dispatchers = AppDispatchers(
        io = Dispatchers.IO,
        default = Dispatchers.Default,
        main = Dispatchers.Unconfined
    )

    private fun httpsClientAndServerCert(): Pair<OkHttpClient, HandshakeCertificates> {
        val cert = HeldCertificate.Builder()
            .commonName("localhost")
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val client = OkHttpClient.Builder()
            .sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        return client to serverCerts
    }

    @Test
    fun `fetchPlayableMediaPart, decision and timeline use HTTPS headers without leaking token in stream URL`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            // 1. Metadata response
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [
                          {
                            "ratingKey": "4242",
                            "title": "Sample H264 Film",
                            "duration": 6000000,
                            "viewOffset": 120000,
                            "Marker": [
                              {"id":"70396","type":"intro","startTimeOffset":990,"endTimeOffset":23364,"final":false},
                              {"id":"70396","type":"credits","startTimeOffset":5900000,"endTimeOffset":6100000,"final":true},
                              {"id":"bad","type":"intro","startTimeOffset":-1,"endTimeOffset":9}
                            ],
                            "Media": [
                              {
                                "container": "mkv",
                                "videoCodec": "h264",
                                "videoProfile": "high",
                                "videoResolution": "1080",
                                "audioCodec": "aac",
                                "audioChannels": 6,
                                "Part": [
                                  {
                                    "id": 9901,
                                    "key": "/library/parts/9901/1700000/file.mkv",
                                    "container": "mkv",
                                    "Stream": [{"streamType": 1, "codec": "h264", "colorTrc": "bt709"}]
                                  }
                                ]
                              }
                            ]
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            // 2. Decision response
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "directPlayDecisionCode": 1000,
                        "directPlayDecisionText": "Direct play always enabled",
                        "Metadata": [
                          {"Media": [{"Part": [{"key": "/library/parts/9901/1700000/file.mkv"}]}]}
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            // 3. Timeline response
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"size":0}}"""))
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexPlaybackApi(client, dispatchers, AppLogger())
            val baseUrl = "https://localhost:${server.port}"

            val partRes = api.fetchPlayableMediaPart(baseUrl, "4242", "plexflix-cid", "secret-pms-tok")
            assertTrue(partRes is AppResult.Success)
            val part = (partRes as AppResult.Success).data
            assertEquals(2, part.markers.size)
            assertEquals(com.plexcinema.domain.model.PlexMarkerType.INTRO, part.markers[0].type)
            assertEquals(990L, part.markers[0].startTimeOffsetMs)
            assertEquals(23_364L, part.markers[0].endTimeOffsetMs)
            assertEquals(com.plexcinema.domain.model.PlexMarkerType.CREDITS, part.markers[1].type)
            assertEquals(6_000_000L, part.markers[1].endTimeOffsetMs) // clamped to media duration
            assertEquals("h264", part.videoCodec)
            assertEquals("aac", part.audioCodec)
            assertEquals(120_000L, part.viewOffsetMs)
            assertFalse(part.hasHdr10)
            assertFalse(part.hasDolbyVision)

            val decRes = api.requestPlaybackDecision(baseUrl, "4242", "sess-1", "plexflix-cid", "secret-pms-tok")
            assertTrue(decRes is AppResult.Success)
            val dec = (decRes as AppResult.Success).data
            assertEquals(1000, dec.directPlayDecisionCode)

            val session = api.buildDirectPlaySession(baseUrl, "srv-1", "sess-1", "plexflix-cid", "secret-pms-tok", part, dec)
            assertEquals(PlaybackMode.DIRECT_PLAY, session.mode)
            assertEquals("$baseUrl/library/parts/9901/1700000/file.mkv", session.streamUrl)
            assertFalse(session.streamUrl.contains("secret-pms-tok"))
            assertEquals("secret-pms-tok", session.requestHeaders["X-Plex-Token"])
            assertEquals("sess-1", session.requestHeaders["X-Plex-Session-Identifier"])

            val tlRes = api.reportTimeline(baseUrl, "4242", "sess-1", "playing", 180_000L, 6_000_000L, "plexflix-cid", "secret-pms-tok")
            assertTrue(tlRes is AppResult.Success)

            val rMeta = server.takeRequest()
            val rDec = server.takeRequest()
            val rTl = server.takeRequest()
            assertEquals("/library/metadata/4242?includeMarkers=1&includeChapters=1", rMeta.path)
            assertTrue(rDec.path!!.startsWith("/video/:/transcode/universal/decision"))
            assertTrue(rDec.path!!.contains("directPlay=1"))
            assertTrue(rTl.path!!.startsWith("/:/timeline"))
            assertTrue(rTl.path!!.contains("state=playing"))
            assertTrue(rTl.path!!.contains("time=180000"))
            assertEquals("secret-pms-tok", rTl.getHeader("X-Plex-Token"))
            assertEquals("sess-1", rTl.getHeader("X-Plex-Session-Identifier"))
        }
    }

    @Test
    fun `rejects cleartext HTTP for playback endpoints`() = runBlocking {
        val (client, _) = httpsClientAndServerCert()
        val api = PlexPlaybackApi(client, dispatchers, AppLogger())
        val res = api.fetchPlayableMediaPart("http://192.168.250.69:32400", "4242", "cid", "tok")
        assertTrue(res is AppResult.Error && res.error is AppError.CleartextBlocked)
    }

    @Test
    fun `scrobble and fetchActiveServerSession parse direct play and transcode sessions accurately`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            // 1. Scrobble response
            server.enqueue(MockResponse().setResponseCode(200).setBody(""))
            // 2. Active session: Direct Play
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [
                          {
                            "ratingKey": "180815",
                            "title": "Other Mommy",
                            "Player": {"machineIdentifier": "plexflix-cid", "product": "Plexflix", "state": "playing"},
                            "Session": {"id": "abc", "location": "lan"},
                            "Media": [
                              {
                                "videoCodec": "h264",
                                "audioCodec": "eac3",
                                "audioChannels": 6,
                                "Part": [
                                  {
                                    "decision": "directplay",
                                    "Stream": [
                                      {"streamType": 1, "codec": "h264", "decision": "directplay", "selected": true},
                                      {"streamType": 2, "codec": "eac3", "decision": "directplay", "selected": true, "channels": 6}
                                    ]
                                  }
                                ]
                              }
                            ]
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            // 3. Active session: Direct Stream (Audio transcode)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [
                          {
                            "ratingKey": "16862",
                            "title": "#9",
                            "Player": {"machineIdentifier": "plexflix-cid", "product": "Plexflix", "state": "playing"},
                            "TranscodeSession": {
                              "videoDecision": "copy",
                              "audioDecision": "transcode",
                              "sourceVideoCodec": "h264",
                              "videoCodec": "h264",
                              "sourceAudioCodec": "dca",
                              "audioCodec": "eac3",
                              "audioChannels": 6
                            },
                            "Media": [{"Part": [{"decision": "transcode"}]}]
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexPlaybackApi(client, dispatchers, AppLogger())
            val baseUrl = "https://localhost:${server.port}"

            val scrobbleRes = api.scrobble(baseUrl, "180815", "plexflix-cid", "secret-tok")
            assertTrue(scrobbleRes is AppResult.Success)
            val rScrobble = server.takeRequest()
            assertTrue(rScrobble.path!!.startsWith("/:/scrobble"))
            assertTrue(rScrobble.path!!.contains("key=180815"))
            assertEquals("secret-tok", rScrobble.getHeader("X-Plex-Token"))

            val dpRes = api.fetchActiveServerSession(baseUrl, "180815", "plexflix-cid", "secret-tok")
            assertTrue(dpRes is AppResult.Success)
            val dp = (dpRes as AppResult.Success).data!!
            assertEquals(PlaybackMode.DIRECT_PLAY, dp.verifiedMode)
            assertFalse(dp.isTranscoding)
            assertEquals("h264", dp.videoCodec)
            assertEquals("eac3", dp.audioCodec)

            val dsRes = api.fetchActiveServerSession(baseUrl, "16862", "plexflix-cid", "secret-tok")
            assertTrue(dsRes is AppResult.Success)
            val ds = (dsRes as AppResult.Success).data!!
            assertEquals(PlaybackMode.DIRECT_STREAM, ds.verifiedMode)
            assertTrue(ds.isTranscoding)
            assertTrue(ds.transcodeReason!!.contains("dca"))
            assertTrue(ds.transcodeReason!!.contains("eac3"))
        }
    }

    @Test
    fun `DIRECT_STREAM builds HLS audio-transcode session without leaking token and ignores foreign sessions`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            // 1. Decision response for DIRECT_STREAM
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "generalDecisionCode": 1001,
                        "generalDecisionText": "Direct play not available; Conversion OK.",
                        "transcodeDecisionCode": 1001,
                        "transcodeDecisionText": "Direct play not available; Conversion OK."
                      }
                    }
                    """.trimIndent()
                )
            )
            // 2. /status/sessions containing ONLY another device playing the same movie
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [
                          {
                            "ratingKey": "16862",
                            "title": "#9",
                            "Player": {"machineIdentifier": "other-livingroom-tv", "product": "Plexflix", "state": "playing"},
                            "Media": [{"Part": [{"decision": "directplay"}]}]
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            // 3. /status/sessions matching client but missing decision fields -> verifiedMode must be null (ADR-010)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [
                          {
                            "ratingKey": "16862",
                            "title": "#9",
                            "Player": {"machineIdentifier": "plexflix-cid", "product": "Plexflix", "state": "playing"},
                            "Media": [{"Part": [{}]}]
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexPlaybackApi(client, dispatchers, AppLogger())
            val baseUrl = "https://localhost:${server.port}"

            val decRes = api.requestPlaybackDecision(
                baseUrl, "16862", "sess-dts", "plexflix-cid", "secret-tok", PlaybackMode.DIRECT_STREAM
            )
            assertTrue(decRes is AppResult.Success)
            val rDec = server.takeRequest()
            assertTrue(rDec.path!!.contains("protocol=hls"))
            assertTrue(rDec.path!!.contains("directPlay=0"))
            assertTrue(rDec.path!!.contains("directStream=1"))
            assertTrue(rDec.path!!.contains("directStreamAudio=0"))

            val part = com.plexcinema.domain.model.PlexMediaPartInfo(
                ratingKey = "16862",
                title = "#9",
                partId = "1",
                partKey = "/library/parts/1/file.mkv",
                container = "mkv",
                videoCodec = "h264",
                audioCodec = "dca",
                durationMs = 4_800_000L
            )
            val session = api.buildTranscodeOrDirectStreamSession(
                serverBaseUrl = baseUrl,
                serverId = "srv-1",
                sessionId = "sess-dts",
                clientIdentifier = "plexflix-cid",
                serverToken = "secret-tok",
                partInfo = part,
                mode = PlaybackMode.DIRECT_STREAM,
                decision = (decRes as AppResult.Success).data,
                startPositionMs = 0L
            )
            assertEquals(PlaybackMode.DIRECT_STREAM, session.mode)
            assertTrue(session.streamUrl.contains("/video/:/transcode/universal/start.m3u8"))
            assertTrue(session.streamUrl.contains("directStream=1"))
            assertTrue(session.streamUrl.contains("directStreamAudio=0"))
            assertFalse(session.streamUrl.contains("secret-tok"))
            assertEquals("secret-tok", session.requestHeaders["X-Plex-Token"])

            val foreignRes = api.fetchActiveServerSession(baseUrl, "16862", "plexflix-cid", "secret-tok")
            assertTrue(foreignRes is AppResult.Success && foreignRes.data == null)

            val unknownRes = api.fetchActiveServerSession(baseUrl, "16862", "plexflix-cid", "secret-tok")
            assertTrue(unknownRes is AppResult.Success)
            assertEquals(null, (unknownRes as AppResult.Success).data?.verifiedMode)
        }
    }

    @Test
    fun `fetchPlayableMediaPart parses external sidecar subtitles with key, ignores embedded subtitles, and builds HTTPS URLs without token`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [
                          {
                            "ratingKey": "42001",
                            "type": "movie",
                            "title": "Sidecar Test Film",
                            "duration": 5400000,
                            "Media": [
                              {
                                "container": "mkv",
                                "videoCodec": "h264",
                                "audioCodec": "eac3",
                                "audioChannels": 6,
                                "Part": [
                                  {
                                    "id": 9001,
                                    "key": "/library/parts/9001/file.mkv",
                                    "Stream": [
                                      {"id": 1, "streamType": 1, "codec": "h264", "profile": "high", "bitDepth": 8},
                                      {"id": 2, "streamType": 2, "codec": "eac3", "channels": 6},
                                      {"id": 301, "streamType": 3, "codec": "srt", "key": "/library/streams/301", "languageCode": "ger", "displayTitle": "Deutsch (SRT)", "forced": false, "selected": true},
                                      {"id": 302, "streamType": 3, "codec": "vtt", "key": "/library/streams/302", "languageCode": "eng", "displayTitle": "English Forced", "forced": true, "selected": false},
                                      {"id": 303, "streamType": 3, "codec": "ass", "key": "/library/streams/303", "languageCode": "jpn", "language": "Japanese"},
                                      {"id": 304, "streamType": 3, "codec": "pgs", "displayTitle": "Embedded PGS without key"},
                                      {"id": 305, "streamType": 3, "codec": "srt", "displayTitle": "Embedded SRT without key"},
                                      {"id": 306, "streamType": 3, "codec": "pgs", "key": "/library/streams/306", "displayTitle": "Unsupported external bitmap"}
                                    ]
                                  }
                                ]
                              }
                            ]
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexPlaybackApi(client, dispatchers, AppLogger())
            val baseUrl = "https://localhost:${server.port}"
            val res = api.fetchPlayableMediaPart(baseUrl, "42001", "plexflix-cid", "secret-tok-999")

            assertTrue(res is AppResult.Success)
            val part = (res as AppResult.Success).data
            assertEquals(3, part.externalSubtitles.size)

            assertEquals("301", part.externalSubtitles[0].id)
            assertEquals("srt", part.externalSubtitles[0].codec)
            assertEquals("ger", part.externalSubtitles[0].languageCode)
            assertEquals("Deutsch (SRT)", part.externalSubtitles[0].displayTitle)
            assertFalse(part.externalSubtitles[0].isForced)
            assertTrue(part.externalSubtitles[0].isSelected)

            assertEquals("302", part.externalSubtitles[1].id)
            assertEquals("vtt", part.externalSubtitles[1].codec)
            assertTrue(part.externalSubtitles[1].isForced)

            assertEquals("303", part.externalSubtitles[2].id)
            assertEquals("ass", part.externalSubtitles[2].codec)
            assertEquals("Japanese", part.externalSubtitles[2].displayTitle)

            val session = api.buildDirectPlaySession(
                serverBaseUrl = baseUrl,
                serverId = "srv-1",
                sessionId = "sess-sub",
                clientIdentifier = "plexflix-cid",
                serverToken = "secret-tok-999",
                partInfo = part,
                decision = null,
                startPositionMs = 0L
            )
            assertEquals(3, session.externalSubtitleUrls.size)
            assertEquals("$baseUrl/library/streams/301", session.externalSubtitleUrls["301"])
            assertTrue(session.externalSubtitleUrls.values.all { it.startsWith("https://") && !it.contains("secret-tok-999") })
            assertEquals("secret-tok-999", session.requestHeaders["X-Plex-Token"])
        }
    }

    @Test
    fun `fetchPlayableMediaPart maps optional audio stream metadata and handles missing optional fields`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [{
                          "ratingKey": "5501",
                          "title": "Dune: Part Two",
                          "duration": 9900000,
                          "Media": [{
                            "container": "mkv",
                            "videoCodec": "hevc",
                            "Part": [{
                              "id": 91,
                              "key": "/library/parts/91/file.mkv",
                              "Stream": [
                                { "id": 100, "streamType": 1, "codec": "hevc" },
                                {
                                  "id": 201,
                                  "streamType": 2,
                                  "codec": "eac3",
                                  "profile": "joc",
                                  "channels": 6,
                                  "audioChannelLayout": "5.1(side)",
                                  "bitrate": 768,
                                  "language": "Deutsch",
                                  "languageCode": "ger",
                                  "displayTitle": "Deutsch (EAC3 5.1)",
                                  "default": true,
                                  "selected": true
                                },
                                {
                                  "id": 202,
                                  "streamType": 2,
                                  "codec": "aac"
                                }
                              ]
                            }]
                          }]
                        }]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexPlaybackApi(client, dispatchers, AppLogger())
            val res = api.fetchPlayableMediaPart("https://localhost:${server.port}", "5501", "cid", "secret-tok")

            assertTrue(res is AppResult.Success)
            val part = (res as AppResult.Success).data
            assertEquals("eac3", part.audioCodec)
            assertEquals(6, part.audioChannels)
            assertEquals(2, part.audioStreams.size)

            val de = part.audioStreams[0]
            assertEquals(201L, de.id)
            assertEquals("eac3", de.codec)
            assertEquals("joc", de.profile)
            assertEquals(6, de.channels)
            assertEquals("5.1(side)", de.channelLayout)
            assertEquals(768, de.bitrateKbps)
            assertEquals("Deutsch", de.language)
            assertEquals("ger", de.languageCode)
            assertEquals("Deutsch (EAC3 5.1)", de.displayTitle)
            assertTrue(de.isDefault)
            assertTrue(de.isSelected)

            val minimal = part.audioStreams[1]
            assertEquals(202L, minimal.id)
            assertEquals("aac", minimal.codec)
            assertEquals(null, minimal.bitrateKbps)
            assertEquals(null, minimal.languageCode)
            assertEquals(null, minimal.channelLayout)
            assertFalse(minimal.isDefault)
            assertFalse(minimal.isSelected)
        }
    }

    @Test
    fun `fetchPlayableMediaPart parses intro and credits markers with identical IDs and ignores invalid ones`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [{
                          "ratingKey": "181892",
                          "type": "episode",
                          "title": "Einbruch zur Christmette",
                          "duration": 3577792,
                          "Marker": [
                            { "id": "1", "type": "intro", "startTimeOffset": 990, "endTimeOffset": 23364 },
                            { "id": "1", "type": "credits", "startTimeOffset": 3488012, "endTimeOffset": 3599999, "final": true },
                            { "id": "2", "type": "credits", "startTimeOffset": -5, "endTimeOffset": 1000 },
                            { "id": "3", "type": "credits", "startTimeOffset": 2000, "endTimeOffset": 2000 }
                          ],
                          "Media": [{
                            "container": "mkv",
                            "Part": [{ "id": 1, "key": "/library/parts/1/file.mkv" }]
                          }]
                        }]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexPlaybackApi(client, dispatchers, AppLogger())
            val res = api.fetchPlayableMediaPart("https://localhost:${server.port}", "181892", "cid", "tok")

            assertTrue(res is AppResult.Success)
            val markers = (res as AppResult.Success).data.markers
            assertEquals(2, markers.size)
            assertEquals(com.plexcinema.domain.model.PlexMarkerType.INTRO, markers[0].type)
            assertEquals(990L, markers[0].startTimeOffsetMs)
            assertEquals(23364L, markers[0].endTimeOffsetMs)

            assertEquals(com.plexcinema.domain.model.PlexMarkerType.CREDITS, markers[1].type)
            assertEquals(3488012L, markers[1].startTimeOffsetMs)
            assertEquals(3577792L, markers[1].endTimeOffsetMs)
            assertEquals(true, markers[1].isFinal)
        }
    }

    @Test
    fun `fetchPlayableMediaPart parses chapters sorted and drops invalid ones`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [{
                          "ratingKey": "500",
                          "type": "movie",
                          "title": "Film",
                          "duration": 600000,
                          "Chapter": [
                            { "id": 3, "index": 2, "tag": "Zwei", "startTimeOffset": 200000, "endTimeOffset": 400000 },
                            { "id": 2, "index": 1, "tag": "Eins", "startTimeOffset": 0, "endTimeOffset": 200000 },
                            { "id": 4, "index": 3, "startTimeOffset": 400000 },
                            { "id": 5, "index": 4, "startTimeOffset": 700000 },
                            { "id": 6, "index": 5, "startTimeOffset": -1 }
                          ],
                          "Media": [{
                            "container": "mkv",
                            "Part": [{ "id": 1, "key": "/library/parts/1/file.mkv" }]
                          }]
                        }]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexPlaybackApi(client, dispatchers, AppLogger())
            val res = api.fetchPlayableMediaPart("https://localhost:${server.port}", "500", "cid", "tok")

            assertTrue(res is AppResult.Success)
            val chapters = (res as AppResult.Success).data.chapters
            assertEquals(listOf(0L, 200000L, 400000L), chapters.map { it.startTimeOffsetMs })
            assertEquals("Eins", chapters[0].title)
            assertEquals(null, chapters[2].title)
        }
    }

    @Test
    fun `PLAY-001 episode labels follow the Plex type, not stray index numbers`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            fun body(type: String, extra: String) = """
                {"MediaContainer":{"Metadata":[{"ratingKey":"7","type":"$type","title":"Titel","duration":600000,
                  "parentIndex":2,"index":4,$extra
                  "Media":[{"container":"mkv","Part":[{"id":1,"key":"/library/parts/1/file.mkv"}]}]}]}}
            """.trimIndent()
            // A movie with unusual metadata: Plex sends index/parentIndex and even a grandparent title.
            server.enqueue(MockResponse().setResponseCode(200).setBody(body("movie", "\"grandparentTitle\":\"Sammlung\",")))
            server.enqueue(MockResponse().setResponseCode(200).setBody(body("episode", "\"grandparentTitle\":\"Serie\",\"grandparentRatingKey\":\"1\",")))
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexPlaybackApi(client, dispatchers, AppLogger())
            val movie = (api.fetchPlayableMediaPart("https://localhost:${server.port}", "7", "cid", "tok") as AppResult.Success).data
            val episode = (api.fetchPlayableMediaPart("https://localhost:${server.port}", "7", "cid", "tok") as AppResult.Success).data

            assertFalse(movie.isEpisode)
            assertEquals(null, movie.seasonNumber)
            assertEquals(null, movie.episodeNumber)
            assertEquals(null, movie.episodeDisplayLine)
            assertEquals(null, movie.parentSeriesRatingKey)
            assertFalse(movie.subtitle.orEmpty().contains("S02E04"))

            assertTrue(episode.isEpisode)
            assertEquals(2, episode.seasonNumber)
            assertEquals(4, episode.episodeNumber)
            assertEquals("Serie · S02E04", episode.subtitle)
            assertEquals("S02 · E04 – Titel", episode.episodeDisplayLine)
        }
    }

    @Test
    fun `requestPlaybackDecision and buildTranscodeSession include quality limits only for limited TRANSCODE`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"generalDecisionCode":1001}}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"generalDecisionCode":1001}}"""))
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexPlaybackApi(client, dispatchers, AppLogger())
            val baseUrl = "https://localhost:${server.port}"

            // ORIGINAL TRANSCODE -> no maxVideoBitrate/videoResolution params
            api.requestPlaybackDecision(
                baseUrl, "100", "sess-1", "cid", "tok",
                mode = PlaybackMode.TRANSCODE,
                qualityPreference = com.plexcinema.domain.model.VideoQualityPreference.ORIGINAL
            )
            val reqOrig = server.takeRequest().path.orEmpty()
            assertFalse(reqOrig.contains("maxVideoBitrate="))
            assertFalse(reqOrig.contains("videoResolution="))

            // 720p 8Mbps TRANSCODE -> includes maxVideoBitrate=8000 & videoResolution=1280x720
            api.requestPlaybackDecision(
                baseUrl, "100", "sess-2", "cid", "tok",
                mode = PlaybackMode.TRANSCODE,
                qualityPreference = com.plexcinema.domain.model.VideoQualityPreference.P720_8M
            )
            val reqLimited = server.takeRequest().path.orEmpty()
            assertTrue(reqLimited.contains("maxVideoBitrate=8000"))
            assertTrue(reqLimited.contains("videoBitrate=8000"))
            assertTrue(reqLimited.contains("videoResolution=1280x720"))
            assertTrue(reqLimited.contains("videoQuality=100"))

            val part = com.plexcinema.domain.model.PlexMediaPartInfo(
                ratingKey = "100",
                title = "Movie",
                partId = "1",
                partKey = "/library/parts/1/file.mkv",
                durationMs = 120_000L
            )
            val session = api.buildTranscodeOrDirectStreamSession(
                serverBaseUrl = baseUrl,
                serverId = "srv",
                sessionId = "sess-2",
                clientIdentifier = "cid",
                serverToken = "tok",
                partInfo = part,
                mode = PlaybackMode.TRANSCODE,
                decision = null,
                startPositionMs = 30_000L,
                qualityPreference = com.plexcinema.domain.model.VideoQualityPreference.P720_8M
            )
            assertTrue(session.streamUrl.contains("maxVideoBitrate=8000"))
            assertTrue(session.streamUrl.contains("videoResolution=1280x720"))
            assertEquals(com.plexcinema.domain.model.VideoQualityPreference.P720_8M, session.requestedQuality)
        }
    }
}
