package com.depromeet.team2.auth.controller

import com.depromeet.team2.auth.config.LOGOUT_PATH
import com.depromeet.team2.auth.config.REISSUE_PATH
import com.depromeet.team2.auth.dto.AuthTokenResponse
import com.depromeet.team2.auth.dto.RefreshTokenRequest
import com.depromeet.team2.auth.service.AuthTokenService
import com.depromeet.team2.global.payload.ApiResponse
import com.depromeet.team2.global.payload.SuccessCode
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@RestController
@Tag(name = "인증")
class AuthTokenController(
    private val tokens: AuthTokenService,
) {
    @PostMapping(REISSUE_PATH)
    @Operation(
        summary = "토큰 재발급",
        description = "refresh token 을 새로 교체해 발급합니다. 쓴 refresh token 은 더 이상 쓸 수 없습니다.",
    )
    fun reissue(
        @Valid @RequestBody request: RefreshTokenRequest,
    ): ResponseEntity<ApiResponse<AuthTokenResponse>> =
        ApiResponse.of(SuccessCode.OK, tokens.reissue(request.refreshToken)) {
            it.setCacheControl(CacheControl.noStore())
        }

    @PostMapping(LOGOUT_PATH)
    @Operation(summary = "로그아웃", description = "이 기기의 refresh token 을 폐기합니다. 이미 폐기된 토큰이어도 성공합니다.")
    fun logout(
        @Valid @RequestBody request: RefreshTokenRequest,
    ): ResponseEntity<ApiResponse<Unit>> {
        tokens.revoke(request.refreshToken)
        return ApiResponse.ok()
    }
}
