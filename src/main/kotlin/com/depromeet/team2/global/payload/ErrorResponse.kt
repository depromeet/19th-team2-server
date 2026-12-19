package com.depromeet.team2.global.payload

import com.depromeet.team2.global.exception.ErrorCode
import com.fasterxml.jackson.annotation.JsonFormat
import com.fasterxml.jackson.annotation.JsonInclude
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

@JsonInclude(JsonInclude.Include.NON_NULL)
data class ErrorResponse(
    val success: Boolean = false,
    val code: String,
    val message: String,
    val detail: String? = null,
    val fieldErrors: List<FieldErrorResponse>? = null,
    @get:JsonFormat(shape = JsonFormat.Shape.STRING, pattern = TIMESTAMP_PATTERN, timezone = "UTC")
    @get:Schema(example = TIMESTAMP_EXAMPLE)
    val timestamp: Instant = Instant.now(),
) {
    companion object {
        fun of(
            errorCode: ErrorCode,
            detail: String? = null,
            fieldErrors: List<FieldErrorResponse>? = null,
        ) = ErrorResponse(
            code = errorCode.code,
            message = errorCode.message,
            detail = detail,
            fieldErrors = fieldErrors,
        )
    }
}
