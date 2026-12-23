package com.snapvault.app.download

import com.snapvault.app.data.db.MediaKind
import org.junit.Assert.*
import org.junit.Test

class ValidationPolicyTest {
    @Test fun videoWithSoundMustContainBothTracks() {
        assertNull(ValidationPolicy.problem(MediaKind.VIDEO, true, false, listOf("video/avc", "audio/mp4a-latm")))
        assertNotNull(ValidationPolicy.problem(MediaKind.VIDEO, true, false, listOf("video/hevc")))
        assertNotNull(ValidationPolicy.problem(MediaKind.VIDEO, true, false, listOf("audio/mp4a-latm")))
    }
    @Test fun explicitlySilentVideoIsAllowed() {
        assertNull(ValidationPolicy.problem(MediaKind.VIDEO, false, false, listOf("video/avc")))
    }
    @Test fun mp3MustActuallyHaveMpegAudio() {
        assertNull(ValidationPolicy.problem(MediaKind.AUDIO, false, true, listOf("audio/mpeg")))
        assertNotNull(ValidationPolicy.problem(MediaKind.AUDIO, false, true, listOf("audio/mp4a-latm")))
        assertNotNull(ValidationPolicy.problem(MediaKind.AUDIO, false, true, emptyList()))
    }
}
