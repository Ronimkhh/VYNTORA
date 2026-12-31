package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.ProjectRepository
import com.example.model.LayerType
import com.example.model.ProjectDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

enum class ExportQuality(val label: String, val bitrateMbps: Float) {
    LOW("Low", 4f),
    MEDIUM("Medium", 10f),
    HIGH("High", 20f)
}

data class ExportConfig(
    val width: Int,
    val height: Int,
    val fps: Int,
    val quality: ExportQuality,
    val includeAudio: Boolean,
    val startMs: Long,
    val endMs: Long
)

data class ExportProgress(
    val currentFrame: Int,
    val totalFrames: Int,
    val statusText: String
)

sealed interface ExportOutcome {
    data class Success(val uri: Uri, val fileName: String, val sizeBytes: Long) : ExportOutcome
    data class Failure(val errorMessage: String) : ExportOutcome
    data object Cancelled : ExportOutcome
}

object Mp4Exporter {

    fun estimateSizeMb(config: ExportConfig): Float {
        val durSec = ((config.endMs - config.startMs).coerceAtLeast(500L)) / 1000f
        val resScale = (config.width * config.height).toFloat() / (1920f * 1080f)
        val effectiveMbps = (config.quality.bitrateMbps * resScale.coerceIn(0.35f, 3.2f))
        return ((effectiveMbps * durSec) / 8f).coerceAtLeast(0.2f)
    }

    fun estimateSeconds(config: ExportConfig): Int {
        val totalFrames = (((config.endMs - config.startMs).coerceAtLeast(500L) / 1000f) * config.fps).roundToInt()
        val factor = ((config.width * config.height).toFloat() / (1280f * 720f)).coerceIn(0.5f, 3.5f)
        return max(2, (totalFrames * 0.045f * factor).roundToInt())
    }

    suspend fun exportProjectToMp4(
        context: Context,
        repository: ProjectRepository,
        project: ProjectDocument,
        config: ExportConfig,
        onProgress: (ExportProgress) -> Unit
    ): ExportOutcome = withContext(Dispatchers.Default) {
        val renderer = ProjectRenderer(repository)
        val tempFile = File(context.cacheDir, "export_${System.currentTimeMillis()}.mp4")
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            // Ensure even H.264 dimensions
            val encW = (config.width / 2) * 2
            val encH = (config.height / 2) * 2
            val fps = config.fps.coerceIn(1, 60)
            val totalDurationMs = (config.endMs - config.startMs).coerceAtLeast(500L)
            val totalFrames = max(1, ((totalDurationMs / 1000.0) * fps).roundToInt())
            val bitrate = (config.quality.bitrateMbps * 1_000_000f * ((encW * encH).toFloat() / (1920f * 1080f)).coerceIn(0.4f, 3f)).roundToInt()

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, encW, encH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = codec.createInputSurface()
            codec.start()

            muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var videoTrackIndex = -1
            var audioTrackIndex = -1

            // Check if project has an audio asset we can mux alongside video
            val audioLayer = if (config.includeAudio) {
                project.layers.firstOrNull {
                    it.type == LayerType.AUDIO && it.visible && !it.audio.muted && it.assetId != null
                }
            } else null
            val audioAsset = audioLayer?.assetId?.let { id -> project.assets.firstOrNull { it.id == id } }
            val audioFile = audioAsset?.let { repository.resolveAssetFile(it) }?.takeIf { it.exists() }
            var audioExtractor: MediaExtractor? = null
            var audioSourceTrack = -1
            if (audioFile != null) {
                val extractor = MediaExtractor()
                runCatching {
                    extractor.setDataSource(audioFile.absolutePath)
                    for (t in 0 until extractor.trackCount) {
                        val tf = extractor.getTrackFormat(t)
                        val mime = tf.getString(MediaFormat.KEY_MIME).orEmpty()
                        if (mime.startsWith("audio/")) {
                            extractor.selectTrack(t)
                            audioExtractor = extractor
                            audioSourceTrack = t
                            break
                        }
                    }
                }
                if (audioSourceTrack < 0) {
                    runCatching { extractor.release() }
                }
            }

            val bufferInfo = MediaCodec.BufferInfo()
            val frameDurationUs = 1_000_000L / fps
            var emittedVideoFrames = 0L

            val activeCodec = codec
            val activeMuxer = muxer

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) activeCodec.signalEndOfInputStream()
                while (true) {
                    val outIdx = activeCodec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!endOfStream) break
                    } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val outFormat = activeCodec.outputFormat
                        videoTrackIndex = activeMuxer.addTrack(outFormat)
                        val ext = audioExtractor
                        if (ext != null && audioSourceTrack >= 0) {
                            runCatching {
                                audioTrackIndex = activeMuxer.addTrack(ext.getTrackFormat(audioSourceTrack))
                            }
                        }
                        activeMuxer.start()
                        muxerStarted = true
                    } else if (outIdx >= 0) {
                        val encoded = activeCodec.getOutputBuffer(outIdx)
                        if (encoded != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && muxerStarted) {
                            encoded.position(bufferInfo.offset)
                            encoded.limit(bufferInfo.offset + bufferInfo.size)
                            bufferInfo.presentationTimeUs = emittedVideoFrames * frameDurationUs
                            emittedVideoFrames++
                            activeMuxer.writeSampleData(videoTrackIndex, encoded, bufferInfo)
                        }
                        activeCodec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }

            for (frameIdx in 0 until totalFrames) {
                if (!isActive) throw CancellationException("Export cancelled")

                val frameTimeMs = config.startMs + ((frameIdx.toLong() * totalDurationMs) / totalFrames)
                onProgress(
                    ExportProgress(
                        currentFrame = frameIdx + 1,
                        totalFrames = totalFrames,
                        statusText = "Rendering frame ${frameIdx + 1} of $totalFrames"
                    )
                )

                val frameBitmap: Bitmap = renderer.renderFrame(
                    project = project,
                    timeMs = frameTimeMs,
                    targetWidth = encW,
                    targetHeight = encH,
                    fastPreview = false
                )

                val surfaceCanvas = inputSurface.lockCanvas(null)
                try {
                    surfaceCanvas.drawBitmap(frameBitmap, 0f, 0f, null)
                } finally {
                    inputSurface.unlockCanvasAndPost(surfaceCanvas)
                    frameBitmap.recycle()
                }
                drainEncoder(endOfStream = false)
            }

            drainEncoder(endOfStream = true)

            // Mux AAC audio samples if available
            val ext = audioExtractor
            if (ext != null && audioTrackIndex >= 0 && muxerStarted) {
                val audioBuf = ByteBuffer.allocate(256 * 1024)
                val audioInfo = MediaCodec.BufferInfo()
                val maxAudioUs = totalDurationMs * 1000L
                while (isActive) {
                    val sampleSize = ext.readSampleData(audioBuf, 0)
                    if (sampleSize < 0) break
                    val sampleTime = ext.sampleTime
                    if (sampleTime > maxAudioUs) break
                    audioInfo.offset = 0
                    audioInfo.size = sampleSize
                    audioInfo.presentationTimeUs = sampleTime
                    audioInfo.flags = if ((ext.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    muxer.writeSampleData(audioTrackIndex, audioBuf, audioInfo)
                    ext.advance()
                }
                runCatching { ext.release() }
            }

            runCatching { codec.stop(); codec.release() }
            runCatching { if (muxerStarted) muxer.stop(); muxer.release() }
            codec = null
            muxer = null

            val safeName = project.name.replace(Regex("[^A-Za-z0-9_\\-]"), "_").ifBlank { "AI_Motion" }
            val fileName = "${safeName}_${System.currentTimeMillis()}.mp4"
            val savedUri = publishToMoviesFolder(context, tempFile, fileName)
            val sizeBytes = tempFile.length()
            tempFile.delete()

            ExportOutcome.Success(uri = savedUri, fileName = fileName, sizeBytes = sizeBytes)
        } catch (ce: CancellationException) {
            tempFile.delete()
            ExportOutcome.Cancelled
        } catch (e: Exception) {
            tempFile.delete()
            ExportOutcome.Failure(e.localizedMessage ?: "Hardware MP4 encoding failed.")
        } finally {
            runCatching { codec?.stop(); codec?.release() }
            runCatching { if (muxerStarted) muxer?.stop(); muxer?.release() }
            renderer.release()
        }
    }

    private fun publishToMoviesFolder(context: Context, sourceFile: File, fileName: String): Uri {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/AI Motion")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val itemUri = resolver.insert(collection, values)
                ?: error("Could not create MediaStore entry for MP4.")
            resolver.openOutputStream(itemUri)?.use { out ->
                sourceFile.inputStream().use { inp -> inp.copyTo(out) }
            } ?: error("Could not open output stream for MP4.")
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            return itemUri
        } else {
            val moviesDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "AI Motion").apply { mkdirs() }
            val dst = File(moviesDir, fileName)
            sourceFile.copyTo(dst, overwrite = true)
            return androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                dst
            )
        }
    }
}
