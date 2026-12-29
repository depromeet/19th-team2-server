package com.depromeet.team2.mission.controller

import com.depromeet.team2.global.payload.ApiResponse
import com.depromeet.team2.mission.dto.MissionSettingResponse
import com.depromeet.team2.mission.dto.MissionSettingsResponse
import com.depromeet.team2.mission.dto.UpdateMissionSettingRequest
import com.depromeet.team2.mission.service.MissionSettingsService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import net.logstash.logback.argument.StructuredArguments.kv
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.security.Principal

@RestController
@RequestMapping("/api/v1/me/mission-settings")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "미션 설정")
class MissionSettingsController(
    private val settings: MissionSettingsService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @GetMapping
    @Operation(summary = "꺼둔 미션 ID 목록 조회")
    fun get(principal: Principal): ResponseEntity<ApiResponse<MissionSettingsResponse>> =
        ApiResponse.ok(settings.get(principal.name.toLong()))

    @PutMapping("/{missionId}")
    @Operation(summary = "미션 켜기 또는 끄기")
    fun update(
        principal: Principal,
        @PathVariable missionId: String,
        @RequestBody request: UpdateMissionSettingRequest,
    ): ResponseEntity<ApiResponse<MissionSettingResponse>> {
        val accountId = principal.name.toLong()
        val setting = settings.update(accountId, missionId, request.enabled)
        log.info(
            "미션 설정 저장 완료 {} {} {}",
            kv("accountId", accountId),
            kv("missionId", setting.missionId),
            kv("enabled", setting.enabled),
        )
        return ApiResponse.ok(setting)
    }
}
