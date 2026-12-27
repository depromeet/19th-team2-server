package com.depromeet.team2.member.controller

import com.depromeet.team2.global.payload.ApiResponse
import com.depromeet.team2.member.dto.DefaultAvatarResponse
import com.depromeet.team2.member.service.MemberAvatarService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "회원 프로필")
class DefaultAvatarController(
    private val avatars: MemberAvatarService,
) {
    @GetMapping("/api/v1/profile-avatars")
    @Operation(summary = "선택 가능한 기본 프로필 이미지 조회")
    fun list(): ResponseEntity<ApiResponse<List<DefaultAvatarResponse>>> = ApiResponse.ok(avatars.listDefaults())
}
