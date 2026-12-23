package com.snapvault.app.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test fun offersOnlyHigherVersions() {
        assertTrue(UpdateChecker.isNewer("1.0.8", "1.0.7"))
        assertTrue(UpdateChecker.isNewer("1.0.10", "1.0.9"))
        assertTrue(UpdateChecker.isNewer("1.1", "1.0.7"))
        assertFalse(UpdateChecker.isNewer("1.0.7", "1.0.7"))
        assertFalse(UpdateChecker.isNewer("1.0.6", "1.0.7"))
    }
    @Test fun ignoresSuffixOnInstalledVersion() {
        assertTrue(UpdateChecker.isNewer("1.0.7", "1.0.6-validation-lab"))
        assertFalse(UpdateChecker.isNewer("1.0.6", "1.0.6-validation-lab"))
    }
    @Test fun rejectsNonNumericReleaseTags() {
        assertFalse(UpdateChecker.isNewer("2.0.0-beta", "1.0.7"))
        assertFalse(UpdateChecker.isNewer("nightly", "1.0.7"))
    }
}
