package com.example

import android.app.Application
import android.util.Log
import com.example.data.firebase.SwaraCloudRepository
import com.example.data.local.LocalMusicScanner
import com.example.data.local.SwaraDatabase
import com.example.data.local.SwaraDownloadManager
import com.example.data.local.SwaraLocalRepository
import com.example.data.network.LyricsRepository
import com.example.data.network.MonochromeRepository
import com.example.data.network.MusicBrainzClient
import com.example.data.network.YouTubeAudioRepository
import com.example.data.network.YouTubeSessionManager
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class SwaraApplication : Application() {
    val sessionManager: YouTubeSessionManager by lazy {
        YouTubeSessionManager(this).also {
            YouTubeSessionManager.sharedSessionManager = it
        }
    }

    val isFirebaseAvailable: Boolean by lazy {
        val available = runCatching {
            FirebaseApp.getApps(this).isNotEmpty() || FirebaseApp.initializeApp(this) != null
        }.getOrDefault(false)
        if (!available) {
            Log.w("SwaraApp", "FirebaseApp is not initialized (google-services.json missing or invalid). Running in local-only mode.")
        }
        available
    }

    val firebaseAuth: FirebaseAuth? by lazy {
        if (!isFirebaseAvailable) return@lazy null
        runCatching { Firebase.auth }
            .onFailure { Log.w("SwaraApp", "Failed to initialize FirebaseAuth", it) }
            .getOrNull()
    }

    val firestoreDb: FirebaseFirestore? by lazy {
        if (!isFirebaseAvailable) return@lazy null
        runCatching {
            FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        }
            .onFailure { Log.w("SwaraApp", "Failed to initialize FirebaseFirestore", it) }
            .getOrNull()
    }

    val cloudRepository: SwaraCloudRepository? by lazy {
        val db = firestoreDb
        val auth = firebaseAuth
        if (db != null && auth != null) SwaraCloudRepository(db, auth) else null
    }
    val database: SwaraDatabase by lazy { SwaraDatabase.getInstance(this) }
    val localRepository: SwaraLocalRepository by lazy {
        SwaraLocalRepository(database.trackDao(), database.libraryDao())
    }
    val localMusicScanner: LocalMusicScanner by lazy { LocalMusicScanner(this) }
    val downloadManager: SwaraDownloadManager by lazy { SwaraDownloadManager(this, localRepository) }
    val monochromeRepository: MonochromeRepository by lazy {
        MonochromeRepository(
            context = this,
            customInstanceUrlProvider = {
                sessionManager.customMonochromeUrl.value.takeIf { it.isNotBlank() }
            },
        )
    }
    val youtubeRepository: YouTubeAudioRepository by lazy {
        YouTubeAudioRepository(
            sessionManager = sessionManager,
            monochromeRepository = monochromeRepository,
        )
    }
    val lyricsRepository: LyricsRepository by lazy { LyricsRepository(localRepository) }
    val musicBrainzClient: MusicBrainzClient by lazy { MusicBrainzClient(localRepository) }

    override fun onCreate() {
        super.onCreate()
        // Ensure shared session manager is registered before NewPipeExtractor executes requests
        sessionManager
        YouTubeAudioRepository.ensureInitialized()
    }
}
