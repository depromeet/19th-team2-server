package com.depromeet.team2.global.config

import tools.jackson.core.JsonParser
import tools.jackson.core.JsonToken
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.deser.std.StdDeserializer
import java.util.UUID

class StrictLongDeserializer : StdDeserializer<Long>(Long::class.javaObjectType) {
    override fun deserialize(
        parser: JsonParser,
        context: DeserializationContext,
    ): Long {
        if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
            return context.reportInputMismatch(this, "정수를 입력해야 합니다.")
        }
        return parser.longValue
    }
}

class StrictStringDeserializer : StdDeserializer<String>(String::class.java) {
    override fun deserialize(
        parser: JsonParser,
        context: DeserializationContext,
    ): String {
        if (!parser.hasToken(JsonToken.VALUE_STRING)) {
            return context.reportInputMismatch(this, "문자열을 입력해야 합니다.")
        }
        return parser.string
    }
}

class StrictBooleanDeserializer : StdDeserializer<Boolean>(Boolean::class.javaObjectType) {
    override fun deserialize(
        parser: JsonParser,
        context: DeserializationContext,
    ): Boolean =
        when (parser.currentToken()) {
            JsonToken.VALUE_TRUE -> true
            JsonToken.VALUE_FALSE -> false
            else -> context.reportInputMismatch(this, "불리언을 입력해야 합니다.")
        }
}

class StrictUuidDeserializer : StdDeserializer<UUID>(UUID::class.java) {
    override fun deserialize(
        parser: JsonParser,
        context: DeserializationContext,
    ): UUID {
        val value = if (parser.hasToken(JsonToken.VALUE_STRING)) parser.string else null
        if (value == null || !format.matches(value)) {
            return context.reportInputMismatch(this, "UUID를 입력해야 합니다.")
        }
        return UUID.fromString(value)
    }

    companion object {
        private val format = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
    }
}
