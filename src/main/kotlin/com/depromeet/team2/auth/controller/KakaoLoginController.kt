package com.depromeet.team2.auth.controller

import com.depromeet.team2.auth.config.KAKAO_LOGIN_PATH
import com.depromeet.team2.auth.dto.KakaoLoginRequest
import com.depromeet.team2.auth.dto.KakaoLoginResponse
import com.depromeet.team2.auth.service.KakaoLoginService
import com.depromeet.team2.global.payload.ApiResponse
import com.depromeet.team2.global.payload.ErrorResponse
import com.depromeet.team2.global.payload.SuccessCode
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import io.swagger.v3.oas.annotations.responses.ApiResponse as OpenApiResponse

@RestController
@Tag(name = "인증")
class KakaoLoginController(
    private val logins: KakaoLoginService,
) {
    @PostMapping(KAKAO_LOGIN_PATH)
    @Operation(
        summary = "카카오 로그인",
        description = "처음 로그인하면 계정을 만듭니다. hasProfile 이 false 면 POST /api/v1/me/profile 로 가입을 마칩니다.",
        responses = [
            OpenApiResponse(responseCode = "200", useReturnTypeSchema = true),
            OpenApiResponse(
                responseCode = "401",
                description = "만료된 카카오 토큰 (AUTH_KAKAO_INVALID_TOKEN), 다른 앱에서 발급한 토큰 (AUTH_KAKAO_APP_MISMATCH)",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = ErrorResponse::class),
                    ),
                ],
            ),
            OpenApiResponse(
                responseCode = "502",
                description = "카카오 서버 응답 실패 · 시간 초과 (AUTH_KAKAO_UNAVAILABLE)",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = ErrorResponse::class),
                    ),
                ],
            ),
        ],
    )
    fun login(
        @Valid @RequestBody request: KakaoLoginRequest,
    ): ResponseEntity<ApiResponse<KakaoLoginResponse>> =
        ApiResponse.of(SuccessCode.OK, logins.login(request.accessToken)) {
            it.setCacheControl(CacheControl.noStore())
        }
}
