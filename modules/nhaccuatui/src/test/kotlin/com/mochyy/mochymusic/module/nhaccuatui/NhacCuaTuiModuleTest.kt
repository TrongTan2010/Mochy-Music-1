package com.mochyy.mochymusic.module.nhaccuatui

import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleStorage
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.TrackQuery
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NhacCuaTuiModuleTest {

    @Test
    fun parsesNuxtSearchAndResolves320Mp3() = runBlocking {
        // Minimal valid Nuxt 3 devalue payload matching NhacCuaTui's live search structure
        val nuxtArray = """
            [
              {"data":1},
              {"search-category-result":2},
              {"data":3},
              {"songs":4},
              [5],
              {"key":6,"name":7,"artistName":8,"duration":9,"genreName":10,"dateRelease":11,"image":12,"streamURL":13},
              "Qtd3XdEr5XtP",
              "Chúng Ta Không Thuộc Về Nhau",
              "Sơn Tùng M-TP",
              233,
              "Nhạc Trẻ",
              1470070800000,
              "https://image-cdn.nct.vn/song/cover_300.jpg",
              [14,19],
              {"stream":15,"type":16,"onlyVIP":17,"status":18},
              "https://a01.nct.vn/song_128.mp3?st=abc",
              "128",
              false,
              0,
              {"stream":20,"type":21,"onlyVIP":17,"status":18},
              "https://a01.nct.vn/song_320.mp3?st=xyz",
              "320"
            ]
        """.trimIndent()
        val html = """<html><body><script type="application/json" id="__NUXT_DATA__">$nuxtArray</script></body></html>"""

        val mod = NhacCuaTuiModule()
        mod.attach(fakeHost { HttpResponse(200, html.toByteArray()) })

        assertEquals(setOf(ModuleFeature.AudioSource, ModuleFeature.Lyrics, ModuleFeature.Metadata), mod.adds)

        val result = mod.resolve(
            TrackQuery(title = "Chúng Ta Không Thuộc Về Nhau", artists = listOf("Sơn Tùng M-TP"), durationMs = 233_000L),
            mapOf(NhacCuaTuiModule.ChoiceQuality to NhacCuaTuiModule.Option320),
        )
        assertTrue(result is ResolveResult.Found)
        val stream = (result as ResolveResult.Found).stream
        assertEquals("https://a01.nct.vn/song_320.mp3?st=xyz", stream.url)
        assertEquals("MP3 320", stream.qualityLabel)
        assertEquals("MP3", stream.codec)

        val meta = mod.metadata(TrackQuery(title = "Chúng Ta Không Thuộc Về Nhau", artists = listOf("Sơn Tùng M-TP")))
        assertNotNull(meta)
        assertEquals(listOf("Nhạc Trẻ"), meta!!.genres)
        assertEquals("https://image-cdn.nct.vn/song/cover.jpg", meta.coverUrl)
        assertEquals("2016-08-01", meta.releaseDate)
    }

    @Test
    fun decryptsRc4TimedLyricWithServerKey() {
        val mod = NhacCuaTuiModule()
        val key = "sampleKey123"
        val plainLrc = "[00:12.50]Niềm tin đã mất\n[00:16.20]Giọt nước mắt rơi"
        val encryptedBytes = mod.rc4(plainLrc.toByteArray(Charsets.UTF_8), key.toByteArray(Charsets.UTF_8))
        val hex = encryptedBytes.joinToString("") { "%02X".format(it) }

        val decoded = mod.decodeLyricPayload(hex, key)
        assertEquals(plainLrc, decoded)
    }

    @Test
    fun skipsVipOnlyStreamsWhenChoosingFreeStream() {
        val mod = NhacCuaTuiModule()
        val streams = listOf(
            NhacCuaTuiModule.NctStream("https://cdn.nct.vn/vip320.mp3", 320, onlyVip = true),
            NhacCuaTuiModule.NctStream("https://cdn.nct.vn/free128.mp3", 128, onlyVip = false),
        )
        val picked = mod.pickStream(streams, NhacCuaTuiModule.Option320)
        assertEquals("https://cdn.nct.vn/free128.mp3", picked?.url)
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
        override val folder: File = File(System.getProperty("java.io.tmpdir"), "nct-test")
    }
}
