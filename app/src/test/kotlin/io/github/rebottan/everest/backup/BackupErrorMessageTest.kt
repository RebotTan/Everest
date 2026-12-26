package io.github.rebottan.everest.backup

import io.github.rebottan.everest.ui.screens.backupErrorMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupErrorMessageTest {
    private val texts = BackupError.entries.associateWith { "mapped-$it" }

    @Test
    fun backupErrorsUseTheirMappedText() {
        BackupError.entries.forEach { error ->
            assertEquals("mapped-$error", backupErrorMessage(BackupException(error), texts, "fallback"))
        }
    }

    @Test
    fun nonBackupErrorsUseTheFallbackText() {
        assertEquals("fallback", backupErrorMessage(IllegalStateException("boom"), texts, "fallback"))
        assertEquals("fallback", backupErrorMessage(BackupException(BackupError.ReadFailed), emptyMap(), "fallback"))
    }
}
