package com.example

import com.example.model.ActivePlayerKind
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.ui.components.formatDurationMs
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun extractVideoId_handlesStandardAndShortUrls() {
        assertEquals(
            "dQw4w9WgXcQ",
            SwaraTrack.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        )
        assertEquals(
            "abcDEF12345",
            SwaraTrack.extractVideoId("https://youtu.be/abcDEF12345?si=test")
        )
        assertEquals(
            "xyz789_-ABC",
            SwaraTrack.extractVideoId("https://www.youtube.com/embed/xyz789_-ABC?autoplay=1")
        )
    }

    @Test
    fun badgeLabel_formatsWithAndWithoutSampleRate() {
        val opusMeta = StreamMetadata(
            streamUrl = "https://example.com/audio",
            codec = ".Opus",
            badgeCodec = "OPUS",
            sampleRate = "48 kHz",
            badgeSampleRate = "48,0 kHz",
            bitrate = "141 kbps",
            bitrateKbps = 141,
            channelType = "Stereo",
            containerFormat = "WebM / Opus",
            sourceId = "dQw4w9WgXcQ",
            videoUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            itag = 251,
        )
        assertEquals("OPUS • 48,0 kHz", opusMeta.badgeLabel)

        val webNoRate = opusMeta.copy(
            badgeCodec = "WEB",
            badgeSampleRate = "",
            playerKind = ActivePlayerKind.WEB_EMBED,
        )
        assertEquals("WEB", webNoRate.badgeLabel)
    }

    @Test
    fun formatDurationMs_formatsMinutesAndHours() {
        assertEquals("2:03", formatDurationMs(123_000L))
        assertEquals("1:01:05", formatDurationMs(3_665_000L))
    }
}
