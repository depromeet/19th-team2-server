package com.depromeet.team2.member.controller

import com.depromeet.team2.global.payload.ApiResponse
import com.depromeet.team2.global.payload.SuccessCode
import com.depromeet.team2.member.dto.CreateMemberProfileRequest
import com.depromeet.team2.member.dto.MemberProfileResponse
import com.depromeet.team2.member.dto.UpdateMemberProfileRequest
import com.depromeet.team2.member.service.MemberProfileService
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.net.URI
import java.security.Principal

@RestController
@RequestMapping("/api/v1/me/profile")
@SecurityRequirement(name = "bearerAuth")
class MemberProfileController(
    private val profiles: MemberProfileService,
) {
    @GetMapping
    fun get(principal: Principal): ResponseEntity<ApiResponse<MemberProfileResponse>> =
        ApiResponse.ok(profiles.get(principal.name.toLong()))

    @PostMapping
    fun create(
        principal: Principal,
        @Valid @RequestBody request: CreateMemberProfileRequest,
    ): ResponseEntity<ApiResponse<MemberProfileResponse>> {
        val result = profiles.create(principal.name.toLong(), request)
        if (!result.created) return ApiResponse.ok(result.profile)

        return ApiResponse.of(SuccessCode.CREATED, result.profile) {
            it.location = URI.create("/api/v1/me/profile")
        }
    }

    @PatchMapping
    fun update(
        principal: Principal,
        @Valid @RequestBody request: UpdateMemberProfileRequest,
    ): ResponseEntity<ApiResponse<MemberProfileResponse>> =
        ApiResponse.ok(profiles.update(principal.name.toLong(), request))
}
