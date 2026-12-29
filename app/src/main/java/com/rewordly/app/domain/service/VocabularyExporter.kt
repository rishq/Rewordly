package com.rewordly.app.domain.service

import com.rewordly.app.domain.model.BackupDecodeResult
import com.rewordly.app.domain.model.BackupIssue
import com.rewordly.app.domain.model.BackupLimits
import com.rewordly.app.domain.model.BackupWord
import com.rewordly.app.domain.model.DataTransferLimits
import com.rewordly.app.domain.model.VocabularyBackup
import com.rewordly.app.domain.model.WordWithProgress
import javax.inject.Inject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import okio.Buffer

/**
 * Writes the vocabulary out as CSV or JSON, and reads a full backup back in.
 *
 * The JSON export deliberately uses the same shape the importer accepts, so a file that was exported
 * can be imported again unchanged. CSV is flat: several examples are joined with `" | "` inside the
 * `example` column, which is exactly what the importer splits on.
 */
class VocabularyExporter @Inject constructor(private val json: Json) {

    /** One row per word, header first. An empty vocabulary still produces a valid, header-only file. */
    fun exportCsv(words: List<WordWithProgress>) = VocabularyExport { output ->
        output.write(CsvCodec.write(listOf(CSV_HEADER)))
        for (item in words) {
            val word = item.word
            val row = listOf(
                word.text,
                word.translation.text,
                word.partOfSpeech.name,
                word.definition,
                word.definitionTranslation,
                word.examples.joinToString(EXAMPLE_SEPARATOR) { it.text },
                word.examples.joinToString(EXAMPLE_SEPARATOR) { it.translation },
                word.topic,
                word.difficulty.name,
                word.pronunciation,
            )
            output.write(CsvCodec.write(listOf(row)))
        }
    }

    fun exportJson(words: List<WordWithProgress>) = VocabularyExport { output ->
        output.write("""{"version":$EXPORT_VERSION,"words":[""")
        words.forEachIndexed { index, item ->
            if (index > 0) output.write(",")
            val entry = ImportJsonWord(
                word = item.word.text,
                translation = item.word.translation.text,
                partOfSpeech = item.word.partOfSpeech.name,
                definition = item.word.definition,
                definitionTranslation = item.word.definitionTranslation,
                topic = item.word.topic,
                difficulty = item.word.difficulty.name,
                pronunciation = item.word.pronunciation,
                examples = item.word.examples.map { ImportJsonExample(it.text, it.translation) },
            )
            output.write(json.encodeToString(ImportJsonWord.serializer(), entry))
        }
        output.write("]}")
    }

    private companion object {
        const val EXPORT_VERSION = 1
        const val EXAMPLE_SEPARATOR = " | "

        val CSV_HEADER = listOf(
            "word",
            "translation",
            "part_of_speech",
            "definition",
            "definition_translation",
            "example",
            "example_translation",
            "topic",
            "difficulty",
            "pronunciation",
        )
    }
}

/** Encodes and validates full backups. */
class BackupCodec @Inject constructor(private val json: Json) {

    fun encode(backup: VocabularyBackup): String = json.encodeToString(VocabularyBackup.serializer(), backup)

    /** Serialize into bounded segments before opening (and truncating) the user's destination. */
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    fun prepare(backup: VocabularyBackup): PreparedBackup {
        validate(backup, BackupLimits())?.let { return PreparedBackup.Invalid(it) }
        val buffer = Buffer()
        val sink = object : java.io.OutputStream() {
            override fun write(b: Int) {
                if (buffer.size >= DataTransferLimits.MAX_BACKUP_BYTES) throw LimitExceeded()
                buffer.writeByte(b)
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                if (buffer.size + len > DataTransferLimits.MAX_BACKUP_BYTES) throw LimitExceeded()
                buffer.write(b, off, len)
            }
        }
        return try {
            json.encodeToStream(VocabularyBackup.serializer(), backup, sink)
            PreparedBackup.Ready(buffer)
        } catch (_: LimitExceeded) {
            PreparedBackup.Invalid(BackupIssue.TOO_LARGE)
        }
    }

    private class LimitExceeded : java.io.IOException()

    fun decode(content: String, limits: BackupLimits = BackupLimits()): BackupDecodeResult =
        decode(Buffer().writeUtf8(content), limits)

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    fun decode(bytes: Buffer, limits: BackupLimits = BackupLimits()): BackupDecodeResult {
        if (bytes.size > DataTransferLimits.MAX_BACKUP_BYTES) return BackupDecodeResult.Invalid(BackupIssue.TOO_LARGE)
        if (bytes.rangeEquals(0, okio.ByteString.of(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte()))) bytes.skip(3)
        while (bytes.size > 0 && bytes[0].toInt().toChar().isWhitespace()) bytes.skip(1)
        if (bytes.size == 0L || bytes[0].toInt().toChar() !in "{[") {
            return BackupDecodeResult.Invalid(
                BackupIssue.UNREADABLE,
            )
        }
        // Distinguish a truncated file from an unrelated JSON document without parsing a second tree.
        var last = bytes.size - 1
        while (last > 0 && bytes[last].toInt().toChar().isWhitespace()) last--
        if (bytes[last].toInt().toChar() !in "}]") return BackupDecodeResult.Invalid(BackupIssue.UNREADABLE)
        val backup = try {
            json.decodeFromStream(VocabularyBackup.serializer(), bytes.inputStream())
        } catch (_: IllegalArgumentException) {
            return BackupDecodeResult.Invalid(BackupIssue.NOT_A_BACKUP)
        }
        validate(backup, limits)?.let { return BackupDecodeResult.Invalid(it) }
        return BackupDecodeResult.Valid(backup)
    }

    internal fun validate(backup: VocabularyBackup, limits: BackupLimits = BackupLimits()): BackupIssue? {
        if (backup.schemaVersion !in 1..VocabularyBackup.CURRENT_SCHEMA_VERSION) return BackupIssue.UNSUPPORTED_VERSION
        if (backup.words.isEmpty()) return BackupIssue.EMPTY
        if (backup.words.size > limits.maxWords || backup.words.any { it.hasFieldLongerThan(limits.maxFieldLength) }) {
            return BackupIssue.TOO_LARGE
        }
        val ids = HashSet<String>()
        val examples = HashSet<String>()
        for (word in backup.words) {
            if (word.id.isBlank() || !ids.add(word.id)) return BackupIssue.UNREADABLE
            if (word.examples.any { it.id.isNotBlank() && !examples.add(it.id) }) return BackupIssue.UNREADABLE
        }
        if (backup.collections.hasDuplicates { it.id } || backup.collections.any { collection ->
                collection.id.isBlank() || collection.id.length > 100 ||
                    collection.name.isBlank() || collection.name.length > 60 ||
                    collection.wordIds.hasDuplicates { it } || collection.wordIds.any { it !in ids }
            }
        ) {
            return BackupIssue.UNREADABLE
        }
        if (backup.progress.hasDuplicates { it.wordId } || backup.activity.hasDuplicates { it.day } ||
            backup.reviewLog.hasDuplicates { Triple(it.sessionId, it.wordId, it.kind) }
        ) {
            return BackupIssue.UNREADABLE
        }
        return null
    }

    private inline fun <T, K> List<T>.hasDuplicates(key: (T) -> K): Boolean {
        val seen = HashSet<K>()
        return any { !seen.add(key(it)) }
    }

    /** True when any text this word would store is longer than [max]. */
    private fun BackupWord.hasFieldLongerThan(max: Int): Boolean = text.length > max ||
        id.length > max || pronunciation.length > max ||
        forms.any { it.length > max } || synonyms.any { it.length > max } || relatedWords.any { it.length > max } ||
        translation.length > max ||
        partOfSpeech.length > max ||
        difficulty.length > max ||
        definition.length > max ||
        definitionTranslation.length > max ||
        topic.length > max ||
        examples.any { it.text.length > max || it.translation.length > max }
}

sealed interface PreparedBackup {
    data class Ready(val bytes: Buffer) : PreparedBackup
    data class Invalid(val issue: BackupIssue) : PreparedBackup
}

/** Writes rows directly to the destination without building a second copy of the vocabulary. */
fun interface VocabularyExport {
    fun writeTo(output: java.io.Writer)
}
