package com.depromeet.team2.global.exception

import com.depromeet.team2.global.payload.FieldErrorResponse

class InvalidRequestException(
    field: String,
    reason: String,
) : CodeException(CommonErrorCode.COMMON_INVALID_REQUEST) {
    val fieldError = FieldErrorResponse(field, reason)
}
