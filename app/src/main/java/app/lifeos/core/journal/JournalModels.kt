package app.lifeos.core.journal

import app.lifeos.core.db.entity.AttachmentEntity
import app.lifeos.core.db.entity.JournalEntryEntity
import app.lifeos.core.model.EventEnvelope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class JournalAnswerSnapshot(
    @SerialName("question_text")
    val questionText: String,
    @SerialName("answer")
    val answer: String
)

@Serializable
data class DayJournalAttachmentDto(
    @SerialName("id")
    val id: Long,
    @SerialName("relative_path")
    val relativePath: String,
    @SerialName("mime")
    val mime: String,
    @SerialName("size")
    val size: Long,
    @SerialName("sha256")
    val sha256: String
)

@Serializable
data class DayJournalDocument(
    @SerialName("schema_version")
    val schemaVersion: Int = EventEnvelope.CURRENT_SCHEMA_VERSION,
    @SerialName("local_date")
    val localDate: String,
    @SerialName("mood")
    val mood: Int? = null,
    @SerialName("answers")
    val answers: Map<String, JournalAnswerSnapshot> = emptyMap(),
    @SerialName("free_text")
    val freeText: String = "",
    @SerialName("attachments")
    val attachments: List<DayJournalAttachmentDto> = emptyList()
) {
    companion object {
        fun fromEntity(
            entry: JournalEntryEntity,
            attachments: List<AttachmentEntity>,
            json: Json = EventEnvelope.DefaultJson
        ): DayJournalDocument {
            val parsedAnswers = JournalAnswerCodec.decode(entry.answers, json)
                .toSortedMap()
            val attachmentDtos = attachments
                .sortedBy { it.id }
                .map { attachment ->
                    DayJournalAttachmentDto(
                        id = attachment.id,
                        relativePath = attachment.relativePath,
                        mime = attachment.mime,
                        size = attachment.size,
                        sha256 = attachment.sha256
                    )
                }

            return DayJournalDocument(
                schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                localDate = entry.localDate,
                mood = entry.mood,
                answers = parsedAnswers,
                freeText = entry.freeText,
                attachments = attachmentDtos
            )
        }
    }
}

object JournalAnswerCodec {

    fun encode(
        answers: Map<String, JournalAnswerSnapshot>,
        json: Json = EventEnvelope.DefaultJson
    ): String {
        val sorted: Map<String, JournalAnswerSnapshot> = answers.toSortedMap()
        return json.encodeToString(sorted)
    }

    fun decode(
        rawJson: String,
        json: Json = EventEnvelope.DefaultJson
    ): Map<String, JournalAnswerSnapshot> {
        if (rawJson.isBlank()) return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, JournalAnswerSnapshot>>(rawJson)
        }.getOrDefault(emptyMap())
    }
}
