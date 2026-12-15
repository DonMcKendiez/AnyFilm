package com.example.tools

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

data class AudioConvertResult(
    val outputFile: File,
    val mimeType: String,
    val durationMs: Long
)

object VideoToAudioConverter {

    /**
     * Extracts the embedded AAC/audio track cleanly into a standalone .m4a file inside Music/DMXplay
     * using Android's native MediaExtractor + MediaMuxer with zero third-party native binaries.
     */
    suspend fun extractAudioToM4a(
        context: Context,
        sourceUri: Uri,
        outputBaseName: String,
        onProgress: (Int) -> Unit = {}
    ): Result<AudioConvertResult> = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(context, sourceUri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }

            if (audioTrackIndex < 0 || audioFormat == null) {
                return@withContext Result.failure(IllegalStateException("No audio track found in selected video."))
            }

            val safeDir = DownloadStorageHelper.resolveMusicDir(context)
            val safeName = DownloadStorageHelper.sanitizeFileName(outputBaseName, "dmx_audio_${System.currentTimeMillis()}")
            val cleanFileName = "${safeName.removeSuffix(".mp4").removeSuffix(".m4a").removeSuffix(".mp3")}.m4a"
            val outFile = File(safeDir, cleanFileName)
            if (outFile.exists()) outFile.delete()

            val durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
            } else 1L

            extractor.selectTrack(audioTrackIndex)
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxTrackIndex = muxer.addTrack(audioFormat)
            muxer.start()

            val maxInputSize = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(64 * 1024)
            } else 256 * 1024

            val buffer = ByteBuffer.allocate(maxInputSize)
            val bufferInfo = MediaCodec.BufferInfo()
            var lastReportedPct = -1

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = extractor.sampleTime
                bufferInfo.flags = extractor.sampleFlags

                muxer.writeSampleData(muxTrackIndex, buffer, bufferInfo)
                val pct = ((extractor.sampleTime * 100L) / durationUs).toInt().coerceIn(0, 99)
                if (pct != lastReportedPct) {
                    lastReportedPct = pct
                    onProgress(pct)
                }
                extractor.advance()
            }

            muxer.stop()
            onProgress(100)

            val (publishedFile, _) = DownloadStorageHelper.publishToPublicDownloads(
                context = context,
                sourceFile = outFile,
                subFolderRelativeToDmx = DownloadStorageHelper.MUSIC_SUBFOLDER,
                displayFileName = cleanFileName,
                mimeType = "audio/mp4"
            )

            Result.success(
                AudioConvertResult(
                    outputFile = publishedFile,
                    mimeType = audioFormat.getString(MediaFormat.KEY_MIME) ?: "audio/mp4",
                    durationMs = durationUs / 1000L
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }
}
