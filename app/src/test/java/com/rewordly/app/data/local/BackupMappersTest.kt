package com.rewordly.app.data.local

import com.rewordly.app.domain.model.BackupCollection
import com.rewordly.app.domain.model.BackupDecodeResult
import com.rewordly.app.domain.model.BackupReviewLog
import com.rewordly.app.domain.model.BackupWord
import com.rewordly.app.domain.model.VocabularyBackup
import com.rewordly.app.domain.service.BackupCodec
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMappersTest {
    private val codec = BackupCodec(Json)
    private val old = VocabularyBackup(1, words = listOf(BackupWord("w", text = "cat", translation = "кот")))

    @Test fun legacyAndCollectionsRoundTrip() {
        val copy = old.copy(collections = listOf(BackupCollection("1", "Pets", listOf("w"))))
        listOf(old, copy).forEach {
            assertEquals(it, (codec.decode(codec.encode(it)) as BackupDecodeResult.Valid).backup)
        }
        val log = BackupReviewLog("w", "123", skill = "LISTEN")
        assertEquals(log, log.toEntity().toBackup())
    }

    @Test fun rejectsDanglingMembershipBeforeReplace() {
        val copy = old.copy(collections = listOf(BackupCollection("1", "Pets", listOf("missing"))))
        assertTrue(codec.decode(codec.encode(copy)) is BackupDecodeResult.Invalid)
    }
}
