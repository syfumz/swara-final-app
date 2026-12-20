package com.example

import android.app.Application
import com.example.data.local.SwaraDatabase
import com.example.data.local.SwaraLocalRepository
import com.example.data.network.LyricsRepository
import com.example.data.network.YouTubeAudioRepository
import com.example.data.network.YouTubeSessionManager

class SwaraApplication : Application() {
    val sessionManager: YouTubeSessionManager by lazy {
        YouTubeSessionManager(this).also {
            YouTubeSessionManager.sharedSessionManager = it
        }
    }
    val database: SwaraDatabase by lazy { SwaraDatabase.getInstance(this) }
    val localRepository: SwaraLocalRepository by lazy { SwaraLocalRepository(database.trackDao()) }
    val youtubeRepository: YouTubeAudioRepository by lazy { YouTubeAudioRepository(sessionManager = sessionManager) }
    val lyricsRepository: LyricsRepository by lazy { LyricsRepository() }

    override fun onCreate() {
        super.onCreate()
        // Ensure shared session manager is registered before NewPipeExtractor executes requests
        sessionManager
        YouTubeAudioRepository.ensureInitialized()
    }
}
