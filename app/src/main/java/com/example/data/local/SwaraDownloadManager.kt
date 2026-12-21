package com.example.data.local

import android.content.Context
import com.example.data.network.OkHttpDownloader
import com.example.data.network.OpenMusicProvidersClient
import com.example.model.DownloadStatus
import com.example.model.SwaraTrack
import com.example.model.TrackProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed class DownloadStartResult {
    data class Success(val filePath: String, val sizeBytes: Long) : DownloadStartResult()
    data class Unsupported(val reason: String) : DownloadStartResult()
    data class Failure(val reason: String) : DownloadStartResult()
}

class SwaraDownloadManager(
    context: Context,
    private val localRepository: SwaraLocalRepository,
    private val openMusicProvidersClient: OpenMusicProvidersClient = OpenMusicProvidersClient(),
) {
    private val downloadsDir: File = File(context.filesDir, "downloads").apply { mkdirs() }
    private val httpClient = OkHttpDownloader.sharedClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun isDownloadSupported(track: SwaraTrack): Boolean = track.provider == TrackProvider.AUDIUS

    suspend fun getLocalFileIfReady(videoUrl: String): File? = withContext(Dispatchers.IO) {
        val record = localRepository.getDownload(videoUrl) ?: return@withContext null
        if (record.status != DownloadStatus.COMPLETED) return@withContext null
        val file = File(record.localFilePath)
        if (file.exists() && file.length() > 0L) file else null
    }

    suspend fun downloadTrack(track: SwaraTrack): DownloadStartResult = withContext(Dispatchers.IO) {
        when (track.provider) {
            TrackProvider.LOCAL -> DownloadStartResult.Unsupported("Lagu ini sudah tersimpan di perangkat.")
            TrackProvider.MONOCHROME -> DownloadStartResult.Unsupported(
                "URL stream Monochrome bersifat sementara; download offline hanya tersedia untuk Audius.",
            )
            TrackProvider.YOUTUBE -> DownloadStartResult.Unsupported(
                "Download hanya tersedia untuk sumber terbuka (Audius).",
            )
            TrackProvider.AUDIUS -> executeAudiusDownload(track)
        }
    }

    private suspend fun executeAudiusDownload(track: SwaraTrack): DownloadStartResult {
        val targetFile = File(downloadsDir, "${hashKey(track.videoUrl)}.mp3")
        val partFile = File(downloadsDir, "${hashKey(track.videoUrl)}.mp3.part")

        localRepository.upsertDownload(
            track = track,
            localFilePath = targetFile.absolutePath,
            status = DownloadStatus.DOWNLOADING,
            progressPercent = 0,
            fileSizeBytes = 0L,
            errorMessage = null,
        )

        return try {
            val streamMeta = openMusicProvidersClient.resolveStream(track).getOrThrow()
            val request = Request.Builder()
                .url(streamMeta.streamUrl)
                .header("User-Agent", streamMeta.userAgent.ifBlank { "SwaraMusicPlayer/1.0 (Android)" })
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Server mengembalikan HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("Respons kosong dari server")
                val totalBytes = body.contentLength()
                var bytesRead = 0L
                var lastReportedProgress = -1

                FileOutputStream(partFile).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break
                            out.write(buffer, 0, count)
                            bytesRead += count
                            val percent = if (totalBytes > 0L) {
                                ((bytesRead * 100L) / totalBytes).toInt().coerceIn(1, 99)
                            } else {
                                50
                            }
                            if (percent != lastReportedProgress && (percent == 99 || percent - lastReportedProgress >= 4)) {
                                lastReportedProgress = percent
                                localRepository.upsertDownload(
                                    track = track,
                                    localFilePath = targetFile.absolutePath,
                                    status = DownloadStatus.DOWNLOADING,
                                    progressPercent = percent,
                                    fileSizeBytes = bytesRead,
                                )
                            }
                        }
                        out.flush()
                    }
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }

            val finalSize = targetFile.length()
            if (finalSize <= 0L) {
                throw IllegalStateException("File hasil download kosong")
            }

            localRepository.upsertDownload(
                track = track,
                localFilePath = targetFile.absolutePath,
                status = DownloadStatus.COMPLETED,
                progressPercent = 100,
                fileSizeBytes = finalSize,
                errorMessage = null,
            )
            DownloadStartResult.Success(targetFile.absolutePath, finalSize)
        } catch (e: Exception) {
            runCatching { partFile.delete() }
            val message = e.message?.takeIf { it.isNotBlank() } ?: "Gagal mengunduh audio"
            localRepository.upsertDownload(
                track = track,
                localFilePath = targetFile.absolutePath,
                status = DownloadStatus.FAILED,
                progressPercent = 0,
                fileSizeBytes = 0L,
                errorMessage = message,
            )
            DownloadStartResult.Failure(message)
        }
    }

    suspend fun deleteDownload(videoUrl: String) = withContext(Dispatchers.IO) {
        val record = localRepository.getDownload(videoUrl)
        if (record != null) {
            runCatching { File(record.localFilePath).delete() }
            runCatching { File("${record.localFilePath}.part").delete() }
        }
        val fallbackFile = File(downloadsDir, "${hashKey(videoUrl)}.mp3")
        runCatching { fallbackFile.delete() }
        runCatching { File("${fallbackFile.absolutePath}.part").delete() }
        localRepository.deleteDownloadRecord(videoUrl)
    }

    private fun hashKey(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }
}
