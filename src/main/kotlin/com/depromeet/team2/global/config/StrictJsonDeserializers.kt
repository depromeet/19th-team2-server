package com.depromeet.team2.global.config

import tools.jackson.core.JsonParser
import tools.jackson.core.JsonToken
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.deser.std.StdDeserializer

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
