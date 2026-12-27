package com.depromeet.team2.global.payload

import com.fasterxml.jackson.annotation.JsonFormat
import com.fasterxml.jackson.annotation.JsonInclude
import io.swagger.v3.oas.annotations.media.Schema
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import java.time.Instant

@JsonInclude(JsonInclude.Include.NON_NULL)
data class ApiResponse<T>(
    val success: Boolean = true,
    val code: String,
    val message: String,
    val result: T? = null,
    @get:JsonFormat(shape = JsonFormat.Shape.STRING, pattern = TIMESTAMP_PATTERN, timezone = "UTC")
    @get:Schema(example = TIMESTAMP_EXAMPLE)
    val timestamp: Instant = Instant.now(),
) {
    companion object {
        fun <T> of(
            successCode: SuccessCode,
            result: T? = null,
            headers: (HttpHeaders) -> Unit = {},
        ): ResponseEntity<ApiResponse<T>> =
            ResponseEntity
                .status(successCode.status)
                .headers { headers(it) }
                .body(ApiResponse(code = successCode.code, message = successCode.message, result = result))

        fun <T> ok(result: T? = null) = of(SuccessCode.OK, result)

        fun <T> created(result: T? = null) = of(SuccessCode.CREATED, result)
    }
}
