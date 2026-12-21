package com.example

import com.example.data.network.InnerTubeClient
import com.example.data.network.MonochromeRepository
import com.example.data.network.OpenMusicProvidersClient
import com.example.data.network.PipedInvidiousClient
import com.example.data.network.ProxyInstanceHealthTracker
import com.example.model.ActivePlayerKind
import com.example.model.AudioSourcePriority
import com.example.model.LiquidGlassIntensity
import com.example.model.NowPlayingMediaMode
import com.example.model.RepeatModeState
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.model.TrackProvider
import com.example.model.computeNextTrackIndex
import com.example.ui.components.WebPlayerPlaybackGuard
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
        assertEquals(TrackProvider.MONOCHROME, TrackProvider.fromUrl("https://monochrome.st/track/194567102"))
        assertEquals(TrackProvider.MONOCHROME, TrackProvider.fromUrl("https://monochrome.tf/track/998877"))
        assertEquals("194567102", SwaraTrack.extractVideoId("https://monochrome.st/track/194567102"))
        assertEquals(TrackProvider.YOUTUBE, TrackProvider.fromUrl("https://www.youtube.com/watch?v=abc"))
        assertEquals(TrackProvider.AUDIUS, TrackProvider.fromUrl("https://audius.co/swara-track/Nzw8250"))
        assertEquals(TrackProvider.LOCAL, TrackProvider.fromUrl("content://media/external/audio/media/42"))
        assertEquals(TrackProvider.LOCAL, TrackProvider.fromUrl("file:///data/user/0/com.example/files/downloads/a.mp3"))
        assertEquals(4, TrackProvider.entries.size)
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

    @Test
    fun webPlayerPlaybackGuard_boundsAutoResumeAndRespectsCooldownAndUserPause() {
        val guard = WebPlayerPlaybackGuard(
            maxAutoResumeAttempts = 3,
            autoResumeCooldownMs = 650L,
        )

        // Too early in playback (< 0.2s) does not trigger auto-resume loop
        assertFalse(guard.shouldAttemptAutoResume(isEnded = false, currentTimeSec = 0.1, nowMs = 1_000L))

        // First unexpected pause after 0.2s triggers recovery
        assertTrue(guard.shouldAttemptAutoResume(isEnded = false, currentTimeSec = 11.0, nowMs = 1_000L))
        // Immediate repeat pause within cooldown is blocked
        assertFalse(guard.shouldAttemptAutoResume(isEnded = false, currentTimeSec = 11.0, nowMs = 1_300L))

        // Next two attempts succeed after cooldown
        assertTrue(guard.shouldAttemptAutoResume(isEnded = false, currentTimeSec = 11.0, nowMs = 1_700L))
        assertTrue(guard.shouldAttemptAutoResume(isEnded = false, currentTimeSec = 11.0, nowMs = 2_400L))

        // 4th attempt is capped so it can never ping-pong forever
        assertFalse(guard.shouldAttemptAutoResume(isEnded = false, currentTimeSec = 11.0, nowMs = 5_000L))

        // Stable playing resets retry counter
        guard.onStablePlaying()
        assertEquals(0, guard.autoResumeAttempts)
        assertTrue(guard.shouldAttemptAutoResume(isEnded = false, currentTimeSec = 15.0, nowMs = 6_000L))

        // User-initiated pause strictly suppresses auto-resume
        guard.onUserPause()
        assertFalse(guard.shouldAttemptAutoResume(isEnded = false, currentTimeSec = 15.0, nowMs = 10_000L))

        // Track ended strictly suppresses auto-resume
        guard.onUserPlay()
        guard.onTrackEnded()
        assertFalse(guard.shouldAttemptAutoResume(isEnded = true, currentTimeSec = 150.0, nowMs = 12_000L))
    }

    @Test
    fun innerTubeOrderedProfiles_adaptsToSignInStateWithoutDroppingProfiles() {
        val signedOut = InnerTubeClient.orderedPlayerProfiles(isSignedIn = false).map { it.name }
        val signedIn = InnerTubeClient.orderedPlayerProfiles(isSignedIn = true).map { it.name }
        val allNames = InnerTubeClient.PLAYER_PROFILES.map { it.name }.toSet()

        assertEquals(allNames, signedOut.toSet())
        assertEquals(allNames, signedIn.toSet())
        assertEquals(allNames.size, signedOut.size)
        assertEquals(allNames.size, signedIn.size)

        // Signed out puts anonymous VR & iOS ahead of MWEB
        assertTrue(signedOut.indexOf("ANDROID_VR") < signedOut.indexOf("MWEB"))
        assertTrue(signedOut.indexOf("IOS") < signedOut.indexOf("MWEB"))

        // Signed in puts cookie-capable MWEB & WEB_EMBEDDED_PLAYER right after ANDROID_VR (ahead of IOS)
        assertEquals("ANDROID_VR", signedIn.first())
        assertTrue(signedIn.indexOf("MWEB") < signedIn.indexOf("IOS"))
        assertTrue(signedIn.indexOf("WEB_EMBEDDED_PLAYER") < signedIn.indexOf("IOS"))
    }

    @Test
    fun monochrome_parseSearchResponse_parsesWrappedItemsAndSkipsUnavailable() {
        val sampleJson = """
            {
              "version": "2.0",
              "data": {
                "items": [
                  {
                    "id": 194567102,
                    "title": "Nights",
                    "duration": 307,
                    "allowStreaming": true,
                    "streamReady": true,
                    "artist": { "name": "Frank Ocean" },
                    "album": {
                      "title": "Blonde",
                      "cover": "11111111-2222-3333-4444-555555555555"
                    }
                  },
                  {
                    "id": 194567103,
                    "title": "Blocked Track",
                    "duration": 200,
                    "allowStreaming": false,
                    "artist": { "name": "Nobody" }
                  }
                ]
              }
            }
        """.trimIndent()

        val parsed = MonochromeRepository.parseSearchResponse(sampleJson)
        assertEquals(1, parsed.size)
        val track = parsed.first()
        assertEquals("https://monochrome.st/track/194567102", track.videoUrl)
        assertEquals("Nights", track.title)
        assertEquals("Frank Ocean", track.artist)
        assertEquals("Blonde", track.album)
        assertEquals(307L, track.durationSeconds)
        assertEquals(
            "https://resources.tidal.com/images/11111111/2222/3333/4444/555555555555/640x640.jpg",
            track.thumbnailUrl,
        )
        assertEquals(TrackProvider.MONOCHROME, track.provider)
    }

    @Test
    fun monochrome_buildArtworkUrl_validatesUuid() {
        assertEquals(
            "https://resources.tidal.com/images/abcdef12/3456/7890/abcd/ef1234567890/640x640.jpg",
            MonochromeRepository.buildArtworkUrl("abcdef12-3456-7890-abcd-ef1234567890"),
        )
        assertEquals("", MonochromeRepository.buildArtworkUrl("not-a-uuid"))
        assertEquals("", MonochromeRepository.buildArtworkUrl(null))
    }

    @Test
    fun monochrome_decodeBtsManifest_andBase64_workOnJvm() {
        val manifestJson = """{"mimeType":"audio/flac","codecs":"flac","encryptionType":"NONE","urls":["https://sp-ad-fa.audio.tidal.com/track.flac?token=abc"]}"""
        val b64 = java.util.Base64.getEncoder().encodeToString(manifestJson.toByteArray(Charsets.UTF_8))
        val decoded = MonochromeRepository.decodeBase64ToUtf8(b64)
        assertEquals(manifestJson, decoded)

        val bts = MonochromeRepository.decodeBtsManifest(decoded!!)
        assertEquals("https://sp-ad-fa.audio.tidal.com/track.flac?token=abc", bts?.url)
        assertEquals("audio/flac", bts?.mimeType)
        assertEquals("flac", bts?.codecs)
        assertEquals("NONE", bts?.encryptionType)
        assertNull(MonochromeRepository.decodeBtsManifest("""{"urls":[]}"""))
    }

    @Test
    fun monochrome_classifyVerifiedQuality_isHonestAcrossFormats() {
        val hiRes = MonochromeRepository.classifyVerifiedQuality(
            mimeType = "audio/flac",
            codecs = "flac",
            bitDepth = 24,
            sampleRateHz = 96_000,
        )
        assertEquals("Hi-Res", hiRes.badgeCodec)
        assertTrue(hiRes.isLossless)
        assertTrue(hiRes.isHiRes)
        assertEquals("24-bit/96 kHz", hiRes.badgeSampleRate)

        val cdFlac = MonochromeRepository.classifyVerifiedQuality(
            mimeType = "audio/flac",
            codecs = "flac",
            bitDepth = 16,
            sampleRateHz = 44_100,
        )
        assertEquals("FLAC", cdFlac.badgeCodec)
        assertTrue(cdFlac.isLossless)
        assertFalse(cdFlac.isHiRes)
        assertEquals("16-bit/44.1 kHz", cdFlac.badgeSampleRate)

        val aac = MonochromeRepository.classifyVerifiedQuality(
            mimeType = "audio/mp4",
            codecs = "mp4a.40.2",
            bitDepth = 0,
            sampleRateHz = 44_100,
        )
        assertEquals("AAC", aac.badgeCodec)
        assertFalse(aac.isLossless)
        assertFalse(aac.isHiRes)
    }

    @Test
    fun monochrome_isSafeAudioStreamUrl_rejectsUnsafeAndNonAudioUrls() {
        assertTrue(MonochromeRepository.isSafeAudioStreamUrl("https://sp-ad-fa.audio.tidal.com/audio.flac?sig=1"))
        assertFalse(MonochromeRepository.isSafeAudioStreamUrl("http://insecure.example.com/audio.flac"))
        assertFalse(MonochromeRepository.isSafeAudioStreamUrl("https://resources.tidal.com/images/a/b/640x640.jpg"))
        assertFalse(MonochromeRepository.isSafeAudioStreamUrl("https://monochrome.st/track/12345"))
        assertFalse(MonochromeRepository.isSafeAudioStreamUrl("https://example.com/response.html"))
        assertFalse(MonochromeRepository.isSafeAudioStreamUrl("https://example.com/api.json"))
        assertFalse(MonochromeRepository.isSafeAudioStreamUrl("https://127.0.0.1/audio.flac"))
        assertFalse(MonochromeRepository.isSafeAudioStreamUrl("https://192.168.1.10/audio.flac"))
        assertNull(MonochromeRepository.normalizeSafeInstanceUrl("https://10.0.0.1"))
        assertNull(MonochromeRepository.normalizeSafeInstanceUrl("https://127.0.0.1:8080"))
        assertEquals("https://api.monochrome.st", MonochromeRepository.normalizeSafeInstanceUrl(" https://api.monochrome.st/ "))
    }

    @Test
    fun monochrome_isCloudflareChallenge_detectsOnlyRealChallenges() {
        assertTrue(
            MonochromeRepository.isCloudflareChallenge(
                httpCode = 403,
                cfMitigatedHeader = "challenge",
                contentType = "text/html",
                bodySnippet = "<html></html>",
            )
        )
        assertTrue(
            MonochromeRepository.isCloudflareChallenge(
                httpCode = 503,
                cfMitigatedHeader = null,
                contentType = "text/html; charset=utf-8",
                bodySnippet = "<html><title>Just a moment...</title><script src='/cdn-cgi/challenge-platform/scripts/jsd/main.js'></script></html>",
            )
        )
        // Ordinary API HTTP 403/503 JSON errors must NOT trigger Cloudflare verification banner
        assertFalse(
            MonochromeRepository.isCloudflareChallenge(
                httpCode = 403,
                cfMitigatedHeader = null,
                contentType = "application/json",
                bodySnippet = """{"error":"forbidden","message":"track restricted"}""",
            )
        )
        assertFalse(
            MonochromeRepository.isCloudflareChallenge(
                httpCode = 503,
                cfMitigatedHeader = null,
                contentType = "application/json",
                bodySnippet = """{"status":503,"detail":"temporarily unavailable"}""",
            )
        )
    }

    @Test
    fun monochrome_mergeUnifiedResults_andAudioSourcePriority() {
        val m1 = SwaraTrack("https://monochrome.st/track/1", "Mono Song", "Artist M", 190L, "")
        val y1 = SwaraTrack("https://www.youtube.com/watch?v=abc123", "YT Song", "Artist Y", 200L, "")
        val a1 = SwaraTrack("https://audius.co/swara-track/9", "Audius Song", "Artist A", 210L, "")
        val merged = OpenMusicProvidersClient.mergeUnifiedResults(
            audius = listOf(a1),
            youtube = listOf(y1),
            monochrome = listOf(m1),
        )
        assertEquals(listOf(m1, y1, a1), merged)

        assertEquals(AudioSourcePriority.MONOCHROME, AudioSourcePriority.fromStoredName("monochrome"))
        assertEquals(AudioSourcePriority.AUTO, AudioSourcePriority.fromStoredName("UNKNOWN"))
        assertEquals(AudioSourcePriority.AUTO, AudioSourcePriority.fromStoredName(null))
    }
}
