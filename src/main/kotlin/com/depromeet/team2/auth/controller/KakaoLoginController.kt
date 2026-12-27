package com.depromeet.team2.auth.controller

import com.depromeet.team2.auth.config.KAKAO_LOGIN_PATH
import com.depromeet.team2.auth.dto.KakaoLoginRequest
import com.depromeet.team2.auth.dto.SocialLoginResponse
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

private const val KAKAO_LOGIN_DESCRIPTION =
    "카카오 SDK 가 발급한 카카오 access token(`kakaoAccessToken`)으로 로그인하고 우리 서버의 access · refresh token 을 받습니다. " +
        "이후 API 는 우리 서버 access token 으로 호출합니다. 처음 로그인하면 계정을 만들고, " +
        "hasProfile 이 false 면 POST /api/v1/me/profile 로 가입을 마칩니다."

@RestController
@Tag(name = "인증")
class KakaoLoginController(
    private val logins: KakaoLoginService,
) {
    @PostMapping(KAKAO_LOGIN_PATH)
    @Operation(
        summary = "카카오 로그인",
        description = KAKAO_LOGIN_DESCRIPTION,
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
    ): ResponseEntity<ApiResponse<SocialLoginResponse>> =
        ApiResponse.of(SuccessCode.OK, logins.login(request.kakaoAccessToken)) {
            it.setCacheControl(CacheControl.noStore())
        }
}
