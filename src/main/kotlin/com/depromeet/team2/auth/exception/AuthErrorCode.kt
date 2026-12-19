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
    AUTH_KAKAO_INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "카카오 토큰이 유효하지 않습니다."),
    AUTH_KAKAO_APP_MISMATCH(HttpStatus.UNAUTHORIZED, "우리 앱에서 발급한 카카오 토큰이 아닙니다."),
    AUTH_KAKAO_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "카카오 서버와 통신하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    AUTH_APPLE_INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "Apple identity token 이 유효하지 않습니다."),
    AUTH_APPLE_INVALID_CODE(HttpStatus.UNAUTHORIZED, "Apple authorization code 가 만료됐거나 이미 사용됐습니다. 다시 로그인해 주세요."),
    AUTH_APPLE_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "Apple 서버와 통신하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    AUTH_APPLE_REVOKE_FAILED(HttpStatus.BAD_GATEWAY, "Apple 연결을 끊지 못해 탈퇴하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    AUTH_KAKAO_UNLINK_FAILED(HttpStatus.BAD_GATEWAY, "카카오 연결을 끊지 못해 탈퇴하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    AUTH_INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "리프레시 토큰이 유효하지 않습니다. 다시 로그인해 주세요."),
}

object InvalidTemporaryLoginCodeException : CodeException(AuthErrorCode.AUTH_INVALID_TEMP_CODE)

object InvalidRefreshTokenException : CodeException(AuthErrorCode.AUTH_INVALID_REFRESH_TOKEN)

object KakaoInvalidTokenException : CodeException(AuthErrorCode.AUTH_KAKAO_INVALID_TOKEN)

object KakaoAppMismatchException : CodeException(AuthErrorCode.AUTH_KAKAO_APP_MISMATCH)

object AppleInvalidTokenException : CodeException(AuthErrorCode.AUTH_APPLE_INVALID_TOKEN)

object AppleInvalidCodeException : CodeException(AuthErrorCode.AUTH_APPLE_INVALID_CODE)
