package com.depromeet.team2.restriction.controller

import com.depromeet.team2.global.payload.ApiResponse
import com.depromeet.team2.restriction.dto.AppRestrictionResponse
import com.depromeet.team2.restriction.dto.CreateAppRestrictionRequest
import com.depromeet.team2.restriction.dto.UpdateAppRestrictionRequest
import com.depromeet.team2.restriction.service.AppRestrictionService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import net.logstash.logback.argument.StructuredArguments.kv
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.security.Principal
import io.swagger.v3.oas.annotations.responses.ApiResponse as OpenApiResponse

@RestController
@RequestMapping("/api/v1/me/app-restrictions")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "앱 제한")
class AppRestrictionController(
    private val restrictions: AppRestrictionService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @GetMapping
    @Operation(summary = "내 앱 제한 목록 조회")
    fun list(principal: Principal): ResponseEntity<ApiResponse<List<AppRestrictionResponse>>> =
        ApiResponse.ok(restrictions.list(principal.name.toLong()))

    @PostMapping
    @Operation(
        summary = "내 앱 제한 등록",
        responses = [
            OpenApiResponse(responseCode = "200", description = "재요청에 현재 설정 반환", useReturnTypeSchema = true),
            OpenApiResponse(responseCode = "201", description = "제한 설정 최초 등록", useReturnTypeSchema = true),
        ],
    )
    fun create(
        principal: Principal,
        @Valid @RequestBody request: CreateAppRestrictionRequest,
    ): ResponseEntity<ApiResponse<AppRestrictionResponse>> {
        val accountId = principal.name.toLong()
        val result = restrictions.create(accountId, request)
        val restriction = result.restriction
        if (!result.created) return ApiResponse.ok(restriction)
        log.info("앱 제한 등록 완료 {} {}", kv("accountId", accountId), kv("restrictionId", restriction.id))
        return ApiResponse.created(restriction)
    }

    @PatchMapping("/{restrictionId}")
    @Operation(
        summary = "내 앱 제한 설정 변경",
        description = "생략한 필드는 유지합니다. freeUsageWindow를 null로 보내면 자유 사용 시간대를 제거합니다.",
    )
    fun update(
        principal: Principal,
        @PathVariable restrictionId: Long,
        @Valid @RequestBody request: UpdateAppRestrictionRequest,
    ): ResponseEntity<ApiResponse<AppRestrictionResponse>> {
        val accountId = principal.name.toLong()
        val restriction = restrictions.update(accountId, restrictionId, request)
        log.info(
            "앱 제한 설정 변경 완료 {} {} {}",
            kv("accountId", accountId),
            kv("restrictionId", restrictionId),
            kv("enabled", restriction.enabled),
        )
        return ApiResponse.ok(restriction)
    }

    @DeleteMapping("/{restrictionId}")
    @Operation(summary = "내 앱 제한 삭제")
    fun delete(
        principal: Principal,
        @PathVariable restrictionId: Long,
    ): ResponseEntity<ApiResponse<Unit>> {
        val accountId = principal.name.toLong()
        restrictions.delete(accountId, restrictionId)
        log.info("앱 제한 삭제 완료 {} {}", kv("accountId", accountId), kv("restrictionId", restrictionId))
        return ApiResponse.ok()
    }
}
