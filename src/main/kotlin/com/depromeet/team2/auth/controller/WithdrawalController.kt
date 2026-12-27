package com.depromeet.team2.auth.controller

import com.depromeet.team2.auth.service.WithdrawalService
import com.depromeet.team2.global.payload.ApiResponse
import com.depromeet.team2.global.payload.ErrorResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.RestController
import java.security.Principal
import io.swagger.v3.oas.annotations.responses.ApiResponse as OpenApiResponse

private const val WITHDRAWAL_DESCRIPTION =
    "계정과 프로필 · 앱 제한 · 미션 설정 · 수행 기록 · 로그인 세션을 모두 지웁니다. " +
        "카카오 계정은 먼저 카카오 연결을 끊고, 끊지 못하면 탈퇴하지 않습니다. " +
        "Apple 계정은 Apple 토큰을 revoke 하며, revoke 가 실패해도 탈퇴합니다. " +
        "탈퇴 후 앱은 저장한 토큰을 지워야 합니다. 이미 탈퇴한 계정이어도 성공합니다."

@RestController
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "인증")
class WithdrawalController(
    private val withdrawals: WithdrawalService,
) {
    @DeleteMapping("/api/v1/me")
    @Operation(
        summary = "회원 탈퇴",
        description = WITHDRAWAL_DESCRIPTION,
        responses = [
            OpenApiResponse(responseCode = "200", useReturnTypeSchema = true),
            OpenApiResponse(
                responseCode = "502",
                description = "카카오 연결 끊기 실패 (AUTH_KAKAO_UNLINK_FAILED). 계정은 그대로이며 다시 시도할 수 있습니다",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = ErrorResponse::class),
                    ),
                ],
            ),
        ],
    )
    fun withdraw(principal: Principal): ResponseEntity<ApiResponse<Unit>> {
        withdrawals.withdraw(principal.name.toLong())
        return ApiResponse.ok()
    }
}
