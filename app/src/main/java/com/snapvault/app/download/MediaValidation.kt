package com.snapvault.app.download

import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import com.snapvault.app.data.db.MediaKind
import java.io.File

/** Track presence/type validation, not a guarantee that every frame can decode. */
internal object MediaValidation {
    fun validate(file: File, kind: MediaKind, requireAudio: Boolean, expectMp3: Boolean) {
        if (!file.isFile || file.length() == 0L) throw DownloadException("Downloaded file is empty")
        if (kind == MediaKind.IMAGE) {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, options)
            if (options.outWidth <= 0 || options.outHeight <= 0)
                throw DownloadException("The downloaded image could not be recognized")
            return
        }
        val extractor = MediaExtractor()
        val types = try {
            extractor.setDataSource(file.absolutePath)
            (0 until extractor.trackCount).mapNotNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
            }
        } catch (e: Exception) {
            throw DownloadException("The downloaded media could not be opened")
        } finally { extractor.release() }
        ValidationPolicy.problem(kind, requireAudio, expectMp3, types)?.let { throw DownloadException(it) }
    }
}

/** Pure policy, independently unit-testable without an Android device. */
internal object ValidationPolicy {
    fun problem(kind: MediaKind, requireAudio: Boolean, expectMp3: Boolean, types: List<String>): String? {
        val video = types.any { it.startsWith("video/") }
        val audio = types.any { it.startsWith("audio/") }
        return when {
            kind == MediaKind.VIDEO && !video -> "Downloaded file has no video track"
            kind == MediaKind.VIDEO && requireAudio && !audio -> "Downloaded video has no audio track. Try another format."
            kind == MediaKind.AUDIO && !audio -> "Downloaded file has no audio track"
            kind == MediaKind.AUDIO && expectMp3 && types.none { it.equals("audio/mpeg", true) } -> "Downloaded audio is not MP3"
            else -> null
        }
    }
}
