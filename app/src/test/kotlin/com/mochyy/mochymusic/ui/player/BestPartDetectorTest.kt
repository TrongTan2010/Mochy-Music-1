package com.mochyy.mochymusic.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BestPartDetectorTest {

    @Test
    fun `parseYouTubeHeatmap ignores opening intro spike and lands on peak entry`() {
        val sampleJson = """
            {
              "frameworkUpdates": {
                "entityBatchUpdate": {
                  "mutations": [
                    {
                      "payload": {
                        "macroMarkersListEntity": {
                          "markersList": {
                            "markerType": "MARKER_TYPE_HEATMAP",
                            "markers": [
                              {"startMillis": "0", "durationMillis": "3000", "intensityScoreNormalized": 1.0},
                              {"startMillis": "30000", "durationMillis": "3000", "intensityScoreNormalized": 0.35},
                              {"startMillis": "66000", "durationMillis": "3000", "intensityScoreNormalized": 0.78},
                              {"startMillis": "69000", "durationMillis": "3000", "intensityScoreNormalized": 0.96},
                              {"startMillis": "150000", "durationMillis": "3000", "intensityScoreNormalized": 0.40}
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val result = BestPartDetector.parseYouTubeHeatmap(sampleJson, durationMs = 200_000L)
        assertNotNull(result)
        assertEquals(BestPartSource.YOUTUBE_HEATMAP, result!!.source)
        // Steps back one rising bucket (66s) instead of jumping mid-drop (69s)
        assertEquals(66_000L, result.positionMs)
    }

    @Test
    fun `detectChorusFromLyrics finds repeated chorus and ignores intro ad-libs`() {
        val lrc = """
            [00:05.00]Oh yeah yeah
            [00:08.00]Oh yeah yeah
            [00:18.00]Walking down the quiet street tonight
            [00:25.00]Looking at the city lights so bright
            [00:48.00]We can dance until the morning sun
            [00:53.00]Hold my hand and never come undone
            [01:15.00]Another verse is passing right on by
            [01:22.00]Watching every shadow in the sky
            [01:45.00]We can dance until the morning sun
            [01:50.00]Hold my hand and never come undone
        """.trimIndent()

        val result = BestPartDetector.detectChorusFromLyrics(lrc, durationMs = 180_000L)
        assertNotNull(result)
        assertEquals(BestPartSource.LYRICS_CHORUS, result!!.source)
        assertEquals(48_000L, result.positionMs)
    }

    @Test
    fun `detectChorusFromLyrics returns null when no repeated chorus exists`() {
        val lrc = """
            [00:10.00]First unique line in the track
            [00:30.00]Second unique line in the track
            [00:50.00]Third unique line in the track
        """.trimIndent()

        assertNull(BestPartDetector.detectChorusFromLyrics(lrc, durationMs = 120_000L))
    }
}
