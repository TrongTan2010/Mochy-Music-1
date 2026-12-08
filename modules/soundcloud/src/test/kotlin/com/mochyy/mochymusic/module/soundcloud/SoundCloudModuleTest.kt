package com.mochyy.mochymusic.module.soundcloud

import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleStorage
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.module.TrackQuery
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SoundCloudModuleTest {

    private val trackJson = """
        {
          "kind": "track",
          "id": 987654,
          "title": "Night Drive",
          "duration": 210000,
          "full_duration": 210000,
          "streamable": true,
          "policy": "ALLOW",
          "genre": "Synthwave",
          "tag_list": "\"chill electronic\" retro",
          "release_date": "2025-04-12T00:00:00Z",
          "description": "Late night synth session",
          "permalink_url": "https://soundcloud.com/synthartist/night-drive",
          "artwork_url": "https://i1.sndcdn.com/artworks-abc-large.jpg",
          "playback_count": 125000,
          "likes_count": 4300,
          "track_authorization": "auth_xyz",
          "user": { "username": "SynthArtist" },
          "publisher_metadata": {
            "artist": "SynthArtist",
            "album_title": "Midnight EP",
            "writer_composer": "SynthArtist, CoWriter"
          },
          "media": {
            "transcodings": [
              {
                "url": "https://api-v2.soundcloud.com/media/sc:987654/progressive",
                "snipped": false,
                "format": { "protocol": "progressive", "mime_type": "audio/mpeg" }
              },
              {
                "url": "https://api-v2.soundcloud.com/media/sc:987654/opus",
                "snipped": false,
                "format": { "protocol": "hls", "mime_type": "audio/ogg; codecs=\"opus\"" }
              }
            ]
          }
        }
    """.trimIndent()

    @Test
    fun resolvesStreamMetadataLinkAndDirectScId() = runBlocking {
        val searchJson = """{"collection":[$trackJson]}"""
        val mod = SoundCloudModule()
        mod.attach(
            fakeHost { req ->
                when {
                    req.url == "https://soundcloud.com" ->
                        HttpResponse(200, """{"clientId":"AbCdEfGhIjKlMnOpQrStUvWxYz123456"}""".toByteArray())
                    "/search/tracks" in req.url ->
                        HttpResponse(200, searchJson.toByteArray())
                    "/tracks/987654" in req.url ->
                        HttpResponse(200, trackJson.toByteArray())
                    "/resolve?" in req.url ->
                        HttpResponse(200, trackJson.toByteArray())
                    "/media/sc:987654/opus" in req.url ->
                        HttpResponse(200, """{"url":"https://cf-hls-opus-media.sndcdn.com/playlist.m3u8"}""".toByteArray())
                    "/media/sc:987654/progressive" in req.url ->
                        HttpResponse(200, """{"url":"https://cf-media.sndcdn.com/track.mp3"}""".toByteArray())
                    else -> HttpResponse(404, ByteArray(0))
                }
            },
        )

        assertEquals(setOf(ModuleFeature.AudioSource, ModuleFeature.Metadata, ModuleFeature.Integration), mod.adds)

        // 1. Search-based resolve with HLS Opus
        val query = TrackQuery(title = "Night Drive", artists = listOf("SynthArtist"), durationMs = 210_000L)
        val resOpus = mod.resolve(query, mapOf(SoundCloudModule.ChoiceQuality to SoundCloudModule.OptionOpus))
        assertTrue(resOpus is ResolveResult.Found)
        val stream = (resOpus as ResolveResult.Found).stream
        assertEquals(StreamFormat.Hls, stream.format)
        assertEquals("OPUS", stream.codec)

        // 2. Direct SC_<id> resolve via TrackQuery.videoId
        val directRes = mod.resolve(
            TrackQuery(title = "Night Drive", artists = listOf("SynthArtist"), videoId = "SC_987654"),
            mapOf(SoundCloudModule.ChoiceQuality to SoundCloudModule.OptionMp3),
        )
        assertTrue(directRes is ResolveResult.Found)
        assertEquals("https://cf-media.sndcdn.com/track.mp3", (directRes as ResolveResult.Found).stream.url)

        // 3. Metadata & canonical track link matching & shareUrlFor & resolveLink
        val meta = mod.metadata(query)
        assertNotNull(meta)
        assertEquals("Midnight EP", meta!!.album)
        assertEquals("2025-04-12", meta.releaseDate)
        assertEquals(listOf("Synthwave", "chill electronic", "retro"), meta.genres)
        assertEquals("https://i1.sndcdn.com/artworks-abc-t500x500.jpg", meta.coverUrl)

        val matchedLink = mod.matchTrackLink("Night Drive", listOf("SynthArtist"), durationMs = 210_000L)
        assertEquals("https://soundcloud.com/synthartist/night-drive", matchedLink)
        assertEquals("https://soundcloud.com/synthartist/night-drive", mod.shareUrlFor("track", "SC_987654"))

        val resolvedLink = mod.resolveLink("https://soundcloud.com/synthartist/night-drive")
        assertNotNull(resolvedLink)
        assertEquals("track", resolvedLink!!.kind)
        assertEquals(1, resolvedLink.tracks.size)
    }

    @Test
    fun skipsGoPlusSnippedPreviewsWhenSignedOut() {
        val mod = SoundCloudModule()
        val snippedJson = """
            {
              "collection": [
                {
                  "kind": "track",
                  "id": 111,
                  "title": "Preview Only",
                  "duration": 30000,
                  "full_duration": 210000,
                  "streamable": true,
                  "policy": "SNIP",
                  "media": {
                    "transcodings": [
                      {
                        "url": "https://api-v2.soundcloud.com/media/sc:111/progressive",
                        "snipped": true,
                        "format": { "protocol": "progressive", "mime_type": "audio/mpeg" }
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        assertTrue(mod.parseSearchTracks(snippedJson).isEmpty())
    }

    private fun fakeHost(onHttp: (HttpRequest) -> HttpResponse): ModuleHost = object : ModuleHost {
        private val map = HashMap<String, String>()
        override val storage = object : ModuleStorage {
            override fun get(key: String): String? = map[key]
            override fun set(key: String, value: String?) {
                if (value == null) map.remove(key) else map[key] = value
            }
        }
        override fun http(request: HttpRequest): HttpResponse = onHttp(request)
        override fun log(message: String) {}
        override val folder: File = File(System.getProperty("java.io.tmpdir"), "sc-mod-test")
    }
}
