package com.depromeet.team2.restriction.dto

import tools.jackson.core.JsonParser
import tools.jackson.core.JsonToken
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.deser.std.StdDeserializer
import java.time.DayOfWeek
import java.time.LocalTime

class MinuteTimeDeserializer : StdDeserializer<LocalTime>(LocalTime::class.java) {
    override fun deserialize(
        parser: JsonParser,
        context: DeserializationContext,
    ): LocalTime {
        if (!parser.hasToken(JsonToken.VALUE_STRING) || !format.matches(parser.string)) {
            return context.reportInputMismatch(this, "00:00부터 23:59까지의 HH:mm 시각을 입력해야 합니다.")
        }
        return LocalTime.parse(parser.string)
    }

    companion object {
        private val format = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")
    }
}

class RestrictedDayDeserializer : StdDeserializer<DayOfWeek>(DayOfWeek::class.java) {
    override fun deserialize(
        parser: JsonParser,
        context: DeserializationContext,
    ): DayOfWeek {
        val day = if (parser.hasToken(JsonToken.VALUE_STRING)) daysByName[parser.string] else null
        return day ?: context.reportInputMismatch(this, "유효한 요일 이름을 입력해야 합니다.")
    }

    companion object {
        private val daysByName = DayOfWeek.entries.associateBy { it.name }
    }
}
