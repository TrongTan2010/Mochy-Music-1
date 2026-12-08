package com.mochyy.mochymusic.module.netease

import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleStorage
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.TrackQuery
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NetEaseModuleTest {

    @Test
    fun parsesSearchLyricsBilingualAndMetadata() = runBlocking {
        val searchJson = """
            {
              "result": {
                "songs": [
                  {
                    "id": 29947420,
                    "name": "Fade",
                    "ar": [{"name": "Alan Walker"}],
                    "al": {
                      "name": "Fade",
                      "picUrl": "http://p2.music.126.net/cover.jpg"
                    },
                    "dt": 264048,
                    "publishTime": 1416326400000,
                    "fee": 8
                  }
                ]
              }
            }
        """.trimIndent()
        val lyricJson = """
            {
              "lrc": { "lyric": "[00:10.00]Hello world\n[00:15.50]Second line" },
              "tlyric": { "lyric": "[00:10.05]Xin chào thế giới\n[00:15.50]Dòng thứ hai" }
            }
        """.trimIndent()
        val playerJson = """
            {
              "data": [
                {
                  "id": 29947420,
                  "code": 200,
                  "url": "http://m701.music.126.net/fade.mp3",
                  "br": 320000,
                  "type": "mp3",
                  "freeTrialInfo": null
                }
              ]
            }
        """.trimIndent()

        val mod = NetEaseModule()
        mod.attach(
            fakeHost { req ->
                when {
                    "cloudsearch" in req.url -> HttpResponse(200, searchJson.toByteArray())
                    "song/lyric" in req.url -> HttpResponse(200, lyricJson.toByteArray())
                    "player/url" in req.url -> HttpResponse(200, playerJson.toByteArray())
                    else -> HttpResponse(404, ByteArray(0))
                }
            },
        )
        mod.onFields(mapOf(NetEaseModule.FieldLyricsMode to NetEaseModule.LyricsBilingual))

        assertEquals(setOf(ModuleFeature.AudioSource, ModuleFeature.Lyrics, ModuleFeature.Metadata), mod.adds)

        val query = TrackQuery(title = "Fade", artists = listOf("Alan Walker"), durationMs = 264_000L)
        val res = mod.resolve(query, mapOf(NetEaseModule.ChoiceQuality to NetEaseModule.Option320))
        assertTrue(res is ResolveResult.Found)
        val stream = (res as ResolveResult.Found).stream
        assertEquals("https://m701.music.126.net/fade.mp3", stream.url)
        assertEquals("MP3 320", stream.qualityLabel)

        val lyrics = mod.lyrics(query)!!
        assertTrue(lyrics.contains("[00:10.00]Hello world"))
        assertTrue(lyrics.contains("[00:10.00]Xin chào thế giới"))

        val meta = mod.metadata(query)!!
        assertEquals("Fade", meta.album)
        assertEquals("https://p2.music.126.net/cover.jpg", meta.coverUrl)
        assertEquals("2014-11-18", meta.releaseDate)
    }

    @Test
    fun rejectsVipTrialPreviewStreams() {
        val mod = NetEaseModule()
        val trialJson = """
            {
              "data": [
                {
                  "id": 123,
                  "code": 200,
                  "url": "http://m701.music.126.net/preview.mp3",
                  "br": 128000,
                  "type": "mp3",
                  "freeTrialInfo": {"start": 0, "end": 30}
                }
              ]
            }
        """.trimIndent()
        assertNull(mod.parsePlayerUrlResponse(trialJson))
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
        override val folder: File = File(System.getProperty("java.io.tmpdir"), "netease-test")
    }
}
