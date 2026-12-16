package com.depromeet.team2.member.controller

import com.depromeet.team2.global.exception.InvalidRequestException
import com.depromeet.team2.global.payload.ApiResponse
import com.depromeet.team2.global.payload.ErrorResponse
import com.depromeet.team2.global.payload.SuccessCode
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
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.multipart.MultipartHttpServletRequest
import java.net.URI
import java.security.Principal
import io.swagger.v3.oas.annotations.responses.ApiResponse as OpenApiResponse

@RestController
@RequestMapping("/api/v1/me/profile")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "회원 프로필")
class MemberProfileController(
    private val profiles: MemberProfileService,
) {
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
        val result = profiles.create(principal.name.toLong(), request)
        return profileResponse(result.profile, if (result.created) SuccessCode.CREATED else SuccessCode.OK)
    }

    @PatchMapping
    @Operation(summary = "내 프로필 수정")
    fun update(
        principal: Principal,
        @Valid @RequestBody request: UpdateMemberProfileRequest,
    ): ResponseEntity<ApiResponse<MemberProfileResponse>> =
        profileResponse(profiles.update(principal.name.toLong(), request))

    @PostMapping("/avatar", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    @Operation(
        summary = "내 프로필 사진 업로드",
        description = "긴 변이 1,024px 이하인 최대 5MB의 JPEG 한 장을 image 필드에 보냅니다.",
    )
    fun uploadAvatar(
        principal: Principal,
        @RequestPart("image") image: MultipartFile,
        request: MultipartHttpServletRequest,
    ): ResponseEntity<ApiResponse<MemberProfileResponse>> {
        if (request.multiFileMap.values.sumOf { it.size } != 1) {
            throw InvalidRequestException("image", "사진 파일은 한 장만 올릴 수 있습니다.")
        }
        return profileResponse(profiles.uploadAvatar(principal.name.toLong(), image))
    }

    private fun profileResponse(
        profile: MemberProfileResponse,
        code: SuccessCode = SuccessCode.OK,
    ): ResponseEntity<ApiResponse<MemberProfileResponse>> =
        ApiResponse.of(code, profile) {
            if (code == SuccessCode.CREATED) it.location = URI.create("/api/v1/me/profile")
            if (profile.avatarUrlExpiresAt != null) it.cacheControl = CacheControl.noStore().headerValue
        }
}
