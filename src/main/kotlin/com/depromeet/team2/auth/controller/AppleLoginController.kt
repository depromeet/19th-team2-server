package com.depromeet.team2.auth.controller

import com.depromeet.team2.auth.config.APPLE_LOGIN_PATH
import com.depromeet.team2.auth.dto.AppleLoginRequest
import com.depromeet.team2.auth.dto.SocialLoginResponse
import com.depromeet.team2.auth.service.AppleLoginService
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

private const val APPLE_LOGIN_DESCRIPTION =
    "Apple 로그인으로 받은 identityToken 과 authorizationCode 로 로그인하고 우리 서버의 access · refresh token 을 받습니다. " +
        "처음 로그인하면 계정을 만들고, hasProfile 이 false 면 POST /api/v1/me/profile 로 가입을 마칩니다."

@RestController
@Tag(name = "인증")
class AppleLoginController(
    private val logins: AppleLoginService,
) {
    @PostMapping(APPLE_LOGIN_PATH)
    @Operation(
        summary = "Apple 로그인",
        description = APPLE_LOGIN_DESCRIPTION,
        responses = [
            OpenApiResponse(responseCode = "200", useReturnTypeSchema = true),
            OpenApiResponse(
                responseCode = "401",
                description = "identityToken 검증 실패 (AUTH_APPLE_INVALID_TOKEN), 만료 · 사용한 code (AUTH_APPLE_INVALID_CODE)",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = ErrorResponse::class),
                    ),
                ],
            ),
            OpenApiResponse(
                responseCode = "502",
                description = "Apple 서버 응답 실패 · 시간 초과 (AUTH_APPLE_UNAVAILABLE)",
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
        @Valid @RequestBody request: AppleLoginRequest,
    ): ResponseEntity<ApiResponse<SocialLoginResponse>> =
        ApiResponse.of(SuccessCode.OK, logins.login(request.identityToken, request.authorizationCode)) {
            it.setCacheControl(CacheControl.noStore())
        }
}
