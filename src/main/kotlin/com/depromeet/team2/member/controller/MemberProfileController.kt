package com.depromeet.team2.member.controller

import com.depromeet.team2.global.payload.ApiResponse
import com.depromeet.team2.global.payload.ErrorResponse
import com.depromeet.team2.global.payload.SuccessCode
import com.depromeet.team2.member.dto.AvatarUploadResponse
import com.depromeet.team2.member.dto.CreateAvatarUploadRequest
import com.depromeet.team2.member.dto.CreateMemberProfileRequest
import com.depromeet.team2.member.dto.MemberProfileResponse
import com.depromeet.team2.member.dto.UpdateMemberProfileRequest
import com.depromeet.team2.member.service.MemberProfileService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.headers.Header
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import net.logstash.logback.argument.StructuredArguments.kv
import org.slf4j.LoggerFactory
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.net.URI
import java.security.Principal
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as OpenApiResponse

@RestController
@RequestMapping("/api/v1/me/profile")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "회원 프로필")
class MemberProfileController(
    private val profiles: MemberProfileService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @GetMapping
    @Operation(summary = "내 프로필 조회")
    fun get(principal: Principal): ResponseEntity<ApiResponse<MemberProfileResponse>> =
        profileResponse(profiles.get(principal.name.toLong()))

    @PostMapping
    @Operation(
        summary = "내 프로필 생성",
        responses = [
            OpenApiResponse(
                responseCode = "200",
                description = "저장된 시급과 같은 값으로 재요청해 기존 프로필 반환",
                useReturnTypeSchema = true,
            ),
            OpenApiResponse(
                responseCode = "201",
                description = "프로필 최초 생성",
                headers = [
                    Header(name = "Location", description = "생성한 프로필 경로", schema = Schema(type = "string")),
                ],
                useReturnTypeSchema = true,
            ),
            OpenApiResponse(
                responseCode = "409",
                description = "저장된 시급과 다른 값으로 생성 요청 (MEMBER_PROFILE_ALREADY_EXISTS)",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = ErrorResponse::class),
                    ),
                ],
            ),
        ],
    )
    fun create(
        principal: Principal,
        @Valid @RequestBody request: CreateMemberProfileRequest,
    ): ResponseEntity<ApiResponse<MemberProfileResponse>> {
        val accountId = principal.name.toLong()
        val result = profiles.create(accountId, request)
        if (result.created) log.info("프로필 생성 완료 {}", kv("accountId", accountId))
        return profileResponse(result.profile, if (result.created) SuccessCode.CREATED else SuccessCode.OK)
    }

    @PatchMapping
    @Operation(summary = "내 프로필 수정")
    fun update(
        principal: Principal,
        @Valid @RequestBody request: UpdateMemberProfileRequest,
    ): ResponseEntity<ApiResponse<MemberProfileResponse>> {
        val accountId = principal.name.toLong()
        val profile = profiles.update(accountId, request)
        log.info("프로필 수정 완료 {}", kv("accountId", accountId))
        return profileResponse(profile)
    }

    @PostMapping("/avatar/uploads", consumes = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        summary = "내 프로필 사진 업로드 URL 발급",
        description = "단말에서 변환한 최대 5MB JPEG의 바이트 수와 Base64 SHA-256을 입력합니다. 발급된 URL에 PUT 요청합니다.",
        responses = [OpenApiResponse(responseCode = "201", description = "업로드 URL 발급", useReturnTypeSchema = true)],
    )
    fun createAvatarUpload(
        principal: Principal,
        @Valid @RequestBody request: CreateAvatarUploadRequest,
    ): ResponseEntity<ApiResponse<AvatarUploadResponse>> =
        ApiResponse.of(SuccessCode.CREATED, profiles.createAvatarUpload(principal.name.toLong(), request)) {
            it.cacheControl = CacheControl.noStore().headerValue
        }

    @PostMapping("/avatar/uploads/{uploadId}/complete")
    @Operation(summary = "내 프로필 사진 업로드 확정", description = "S3 PUT 성공 후 호출하여 프로필에 사진을 연결합니다.")
    fun completeAvatarUpload(
        principal: Principal,
        @PathVariable uploadId: UUID,
    ): ResponseEntity<ApiResponse<MemberProfileResponse>> =
        profileResponse(profiles.completeAvatarUpload(principal.name.toLong(), uploadId))

    private fun profileResponse(
        profile: MemberProfileResponse,
        code: SuccessCode = SuccessCode.OK,
    ): ResponseEntity<ApiResponse<MemberProfileResponse>> =
        ApiResponse.of(code, profile) {
            if (code == SuccessCode.CREATED) it.location = URI.create("/api/v1/me/profile")
            if (profile.avatarUrlExpiresAt != null) it.cacheControl = CacheControl.noStore().headerValue
        }
}
