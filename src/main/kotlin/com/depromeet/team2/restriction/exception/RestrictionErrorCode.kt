package com.depromeet.team2.restriction.exception

import com.depromeet.team2.global.exception.CodeException
import com.depromeet.team2.global.exception.ErrorCode
import org.springframework.http.HttpStatus

enum class RestrictionErrorCode(
    override val status: HttpStatus,
    override val message: String,
) : ErrorCode {
    RESTRICTION_NOT_FOUND(HttpStatus.NOT_FOUND, "제한 설정을 찾을 수 없습니다."),
}

object RestrictionNotFoundException : CodeException(RestrictionErrorCode.RESTRICTION_NOT_FOUND)
