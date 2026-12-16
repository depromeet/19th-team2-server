package com.depromeet.team2.activity.dto

import tools.jackson.core.JsonParser
import tools.jackson.core.JsonToken
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.deser.std.StdDeserializer
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException

class UtcInstantDeserializer : StdDeserializer<Instant>(Instant::class.java) {
    override fun deserialize(
        parser: JsonParser,
        context: DeserializationContext,
    ): Instant {
        if (parser.hasToken(JsonToken.VALUE_STRING)) {
            val timestamp =
                try {
                    OffsetDateTime.parse(parser.string)
                } catch (_: DateTimeParseException) {
                    null
                }
            if (timestamp?.offset == ZoneOffset.UTC) return timestamp.toInstant()
        }
        return context.reportInputMismatch(this, "UTC ISO 8601 시각을 입력해야 합니다.")
    }
}
