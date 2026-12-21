package com.example

import com.example.data.network.OpenMusicProvidersClient
import com.example.data.network.PipedInvidiousClient
import com.example.data.network.ProxyInstanceHealthTracker
import com.example.model.ActivePlayerKind
import com.example.model.LiquidGlassIntensity
import com.example.model.NowPlayingMediaMode
import com.example.model.RepeatModeState
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.model.TrackProvider
import com.example.model.computeNextTrackIndex
import com.example.ui.components.formatDurationMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun proxyTracker_normalizeBaseUrl_acceptsOnlyCleanHttpsHosts() {
        assertEquals(
            "https://yt.example.com",
            ProxyInstanceHealthTracker.normalizeBaseUrl(" https://YT.EXAMPLE.COM/ ")
        )
        assertNull(ProxyInstanceHealthTracker.normalizeBaseUrl("http://insecure.example.com"))
        assertNull(ProxyInstanceHealthTracker.normalizeBaseUrl("https://user:pass@example.com"))
        assertNull(ProxyInstanceHealthTracker.normalizeBaseUrl("https://localhost"))
        assertNull(ProxyInstanceHealthTracker.normalizeBaseUrl("not-a-url"))
    }

    @Test
    fun proxyTracker_prioritizesStickyAndFastestAndSkipsCooldown() {
        var now = 1_000L
        val tracker = ProxyInstanceHealthTracker(clock = { now })
        val pool = listOf(
            "https://a.example.com",
            "https://b.example.com",
            "https://c.example.com",
        )

        tracker.recordSuccess("https://a.example.com", latencyMs = 450L, nowMs = now)
        tracker.recordSuccess("https://b.example.com", latencyMs = 120L, nowMs = now + 10)
        tracker.recordFailure("https://c.example.com", httpCode = 429, nowMs = now)

        val ordered = tracker.selectOrdered(pool, maxAttempts = 5, nowMs = now + 100)
        assertEquals(listOf("https://b.example.com", "https://a.example.com"), ordered)

        // When b fails, sticky clears and a stays ahead of cooling-down b and c
        tracker.recordFailure("https://b.example.com", httpCode = 403, nowMs = now + 200)
        val afterFail = tracker.selectOrdered(pool, maxAttempts = 5, nowMs = now + 300)
        assertEquals(listOf("https://a.example.com"), afterFail)

        // Clearing cooldowns immediately restores all candidates
        tracker.clearCooldowns()
        assertTrue(tracker.hasHealthyCandidate(pool, nowMs = now + 300))
        assertEquals(3, tracker.selectOrdered(pool, maxAttempts = 5, nowMs = now + 300).size)
    }

    @Test
    fun proxyTracker_fallsBackToEarliestCooldownWhenAllBlocked() {
        val now = 10_000L
        val tracker = ProxyInstanceHealthTracker(clock = { now })
        val pool = listOf("https://slow.example.com", "https://fast.example.com")

        tracker.recordFailure("https://slow.example.com", httpCode = 429, nowMs = now) // 60s
        tracker.recordFailure("https://fast.example.com", isTimeout = true, nowMs = now) // 30s

        assertFalse(tracker.hasHealthyCandidate(pool, nowMs = now + 1_000L))
        assertEquals(
            listOf("https://fast.example.com", "https://slow.example.com"),
            tracker.selectOrdered(pool, maxAttempts = 5, nowMs = now + 1_000L)
        )
    }

    @Test
    fun isPlayableAudioUrl_rejectsWatchPagesAndHttp() {
        assertTrue(PipedInvidiousClient.isPlayableAudioUrl("https://rr1.googlevideo.com/videoplayback?id=123"))
        assertTrue(PipedInvidiousClient.isPlayableAudioUrl("https://pipedproxy.example.com/audio/stream"))
        assertFalse(PipedInvidiousClient.isPlayableAudioUrl("http://insecure.example.com/audio"))
        assertFalse(PipedInvidiousClient.isPlayableAudioUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertFalse(PipedInvidiousClient.isPlayableAudioUrl("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertFalse(PipedInvidiousClient.isPlayableAudioUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertFalse(PipedInvidiousClient.isPlayableAudioUrl("https://music.youtube.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test
    fun proxyTracker_doesNotCooldownHealthyInstanceForPerVideo500Or404() {
        val now = 20_000L
        val tracker = ProxyInstanceHealthTracker(clock = { now })
        val url = "https://pipedapi.ducks.party"

        tracker.recordSuccess(url, latencyMs = 180L, nowMs = now)
        tracker.recordFailure(url, httpCode = 500, nowMs = now + 100)
        tracker.recordFailure(url, httpCode = 404, nowMs = now + 200)

        assertEquals(url, tracker.lastWorkingUrl)
        assertTrue(tracker.hasHealthyCandidate(listOf(url), nowMs = now + 300))
        assertEquals(0, tracker.snapshot(url)?.failureCount)
    }

    @Test
    fun isMuxedMp4Candidate_acceptsProgressiveMp4AndRejectsVideoOnlyOrHls() {
        assertTrue(
            PipedInvidiousClient.isMuxedMp4Candidate(
                url = "https://piped-proxy.ducks.party/videoplayback?id=1",
                isVideoOnly = false,
                mime = "video/mp4",
                format = "MPEG_4",
            )
        )
        assertFalse(
            PipedInvidiousClient.isMuxedMp4Candidate(
                url = "https://piped-proxy.ducks.party/videoplayback?id=1",
                isVideoOnly = true,
                mime = "video/mp4",
                format = "MPEG_4",
            )
        )
        assertFalse(
            PipedInvidiousClient.isMuxedMp4Candidate(
                url = "https://player.odycdn.com/v6/streams/abc/master.m3u8",
                isVideoOnly = false,
                mime = "application/x-mpegurl",
                format = "HLS",
            )
        )
        assertFalse(
            PipedInvidiousClient.isMuxedMp4Candidate(
                url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                isVideoOnly = false,
                mime = "video/mp4",
                format = "MP4",
            )
        )
    }

    @Test
    fun trackProvider_fromUrl_detectsOnlyFullLengthProviders() {
        assertEquals(TrackProvider.YOUTUBE, TrackProvider.fromUrl("https://www.youtube.com/watch?v=abc"))
        assertEquals(TrackProvider.AUDIUS, TrackProvider.fromUrl("https://audius.co/swara-track/Nzw8250"))
        assertEquals(2, TrackProvider.entries.size)
        assertTrue(OpenMusicProvidersClient.isRemovedArchiveUrl("https://archive.org/details/sample-id"))
        assertFalse(OpenMusicProvidersClient.isRemovedArchiveUrl("https://audius.co/swara-track/Nzw8250"))
        assertTrue(OpenMusicProvidersClient.isLegacyRemovedPreviewUrl("https://www.deezer.com/track/12345"))
        assertTrue(OpenMusicProvidersClient.isLegacyRemovedPreviewUrl("https://music.apple.com/track/67890"))
        assertFalse(OpenMusicProvidersClient.isLegacyRemovedPreviewUrl("https://audius.co/swara-track/Nzw8250"))
    }

    @Test
    fun pickBestFallbackMatch_enforcesTitleArtistDurationAndVariants() {
        val exactMatch = SwaraTrack(
            videoUrl = "https://audius.co/swara-track/1",
            title = "Midnight Rain",
            artist = "Nova",
            durationSeconds = 210L,
            thumbnailUrl = "",
        )
        val wrongArtist = SwaraTrack(
            videoUrl = "https://audius.co/swara-track/2",
            title = "Midnight Rain",
            artist = "DJ Random",
            durationSeconds = 210L,
            thumbnailUrl = "",
        )
        val remixVariant = SwaraTrack(
            videoUrl = "https://audius.co/swara-track/3",
            title = "Midnight Rain (Lofi Remix)",
            artist = "Nova",
            durationSeconds = 210L,
            thumbnailUrl = "",
        )
        val wrongDuration = SwaraTrack(
            videoUrl = "https://audius.co/swara-track/4",
            title = "Midnight Rain",
            artist = "Nova",
            durationSeconds = 120L,
            thumbnailUrl = "",
        )

        val picked = OpenMusicProvidersClient.pickBestFallbackMatch(
            targetTitle = "Midnight Rain (Official Video)",
            targetArtist = "Nova - Topic",
            targetDurationSeconds = 205L,
            fullCandidates = listOf(wrongArtist, remixVariant, wrongDuration, exactMatch),
        )
        assertEquals(exactMatch, picked)

        // All invalid candidates must return null so Swara auto-skips instead of playing wrong audio
        val rejected = OpenMusicProvidersClient.pickBestFallbackMatch(
            targetTitle = "Midnight Rain",
            targetArtist = "Nova",
            targetDurationSeconds = 205L,
            fullCandidates = listOf(wrongArtist, remixVariant, wrongDuration),
        )
        assertNull(rejected)

        // One-sided title subset ("Love" vs "Love Story") must be rejected
        val partialTitle = SwaraTrack(
            videoUrl = "https://audius.co/swara-track/5",
            title = "Love Story",
            artist = "Taylor",
            durationSeconds = 200L,
            thumbnailUrl = "",
        )
        assertFalse(
            OpenMusicProvidersClient.isReliableFallbackMatch(
                targetTitle = "Love",
                targetArtist = "Taylor",
                targetDurationSeconds = 200L,
                candidate = partialTitle,
            )
        )
    }

    @Test
    fun mergeUnifiedResults_interleavesAndDeduplicatesPerProvider() {
        val a1 = SwaraTrack("https://audius.co/swara-track/1", "Song One", "Artist A", 180L, "")
        val a1Dup = SwaraTrack("https://audius.co/swara-track/2", "Song One (Official Audio)", "Artist A", 180L, "")
        val y1 = SwaraTrack("https://www.youtube.com/watch?v=abc123", "Song Two", "Artist B", 200L, "")
        val merged = OpenMusicProvidersClient.mergeUnifiedResults(
            audius = listOf(a1, a1Dup),
            youtube = listOf(y1),
        )
        assertEquals(listOf(y1, a1), merged)
    }

    @Test
    fun computeNextTrackIndex_respectsRepeatAndShuffleModes() {
        // Auto-advance at end with OFF stops (-1); with ALL wraps to 0; with ONE stays on current
        assertEquals(
            -1,
            computeNextTrackIndex(queueSize = 3, currentIndex = 2, isShuffleEnabled = false, repeatMode = RepeatModeState.OFF, isAutoAdvance = true)
        )
        assertEquals(
            0,
            computeNextTrackIndex(queueSize = 3, currentIndex = 2, isShuffleEnabled = false, repeatMode = RepeatModeState.ALL, isAutoAdvance = true)
        )
        assertEquals(
            2,
            computeNextTrackIndex(queueSize = 3, currentIndex = 2, isShuffleEnabled = false, repeatMode = RepeatModeState.ONE, isAutoAdvance = true)
        )
        // Manual skip with ONE still advances cleanly
        assertEquals(
            0,
            computeNextTrackIndex(queueSize = 3, currentIndex = 2, isShuffleEnabled = false, repeatMode = RepeatModeState.ONE, isAutoAdvance = false)
        )
        // Shuffle avoids repeating current index when queue has >1 items
        assertEquals(
            2,
            computeNextTrackIndex(
                queueSize = 3,
                currentIndex = 1,
                isShuffleEnabled = true,
                repeatMode = RepeatModeState.OFF,
                isAutoAdvance = false,
                randomIndexProvider = { 1 },
            )
        )
        assertEquals(RepeatModeState.ALL, RepeatModeState.OFF.next())
        assertEquals(RepeatModeState.ONE, RepeatModeState.ALL.next())
        assertEquals(RepeatModeState.OFF, RepeatModeState.ONE.next())
        assertEquals(2, NowPlayingMediaMode.entries.size)
    }

    @Test
    fun liquidGlassIntensity_fromStoredName_parsesAndFallsBackSafely() {
        assertEquals(LiquidGlassIntensity.LIGHT, LiquidGlassIntensity.fromStoredName("LIGHT"))
        assertEquals(LiquidGlassIntensity.BALANCED, LiquidGlassIntensity.fromStoredName("balanced"))
        assertEquals(LiquidGlassIntensity.STRONG, LiquidGlassIntensity.fromStoredName("Strong"))
        assertEquals(LiquidGlassIntensity.BALANCED, LiquidGlassIntensity.fromStoredName(null))
        assertEquals(LiquidGlassIntensity.BALANCED, LiquidGlassIntensity.fromStoredName(""))
        assertEquals(LiquidGlassIntensity.BALANCED, LiquidGlassIntensity.fromStoredName("UNKNOWN"))
        assertEquals("Ringan", LiquidGlassIntensity.LIGHT.displayName)
        assertEquals("Seimbang", LiquidGlassIntensity.BALANCED.displayName)
        assertEquals("Kuat", LiquidGlassIntensity.STRONG.displayName)
    }
}
