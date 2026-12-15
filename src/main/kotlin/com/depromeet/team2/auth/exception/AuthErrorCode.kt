package com.depromeet.team2.auth.exception

import com.depromeet.team2.global.exception.CodeException
import com.depromeet.team2.global.exception.ErrorCode
import org.springframework.http.HttpStatus

enum class AuthErrorCode(
    override val status: HttpStatus,
    override val message: String,
) : ErrorCode {
    AUTH_INVALID_TEMP_CODE(HttpStatus.UNAUTHORIZED, "임시 로그인 코드가 올바르지 않습니다."),
    AUTH_UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "유효한 인증 정보가 필요합니다."),
}

object InvalidTemporaryLoginCodeException : CodeException(AuthErrorCode.AUTH_INVALID_TEMP_CODE)
