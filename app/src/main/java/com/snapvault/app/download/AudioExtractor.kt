package com.snapvault.app.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.File

/**
 * Extracts the audio track from a video file into an .m4a (AAC) using only
 * platform APIs — no FFmpeg binary, so the APK stays small and fast.
 * Works for mp4/mov/m4a sources (the overwhelmingly common case).
 */
object AudioExtractor {

    fun extractAudio(input: File, output: File): File {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(input.absolutePath)
            val audioTrack = findAudioTrack(extractor)
                ?: throw DownloadException("No audio track found in this video")

            output.parentFile?.mkdirs()
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxerTrack = muxer.addTrack(extractor.getTrackFormat(audioTrack))
            muxer.start()

            extractor.selectTrack(audioTrack)
            val bufferSize = 1024 * 1024
            val buffer = java.nio.ByteBuffer.allocate(bufferSize)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                info.set(0, sampleSize, extractor.sampleTime, extractor.sampleFlags)
                muxer.writeSampleData(muxerTrack, buffer, info)
                buffer.clear()
                extractor.advance()
            }
            muxer.stop()
            return output
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    fun extractAudioFromUri(inputUri: Uri, output: File, openInput: () -> java.io.InputStream): File {
        // MediaExtractor needs a path or a file descriptor; copy to a temp file first.
        val temp = File(output.parentFile, "audio_src_${System.currentTimeMillis()}.tmp")
        temp.parentFile?.mkdirs()
        openInput().use { input ->
            temp.outputStream().use { out -> input.copyTo(out) }
        }
        try {
            return extractAudio(temp, output)
        } finally {
            runCatching { temp.delete() }
        }
    }

    private fun findAudioTrack(extractor: MediaExtractor): Int? {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) return i
        }
        return null
    }
}
