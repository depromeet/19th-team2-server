package com.depromeet.team2.mission.controller

import com.depromeet.team2.global.payload.ApiResponse
import com.depromeet.team2.mission.dto.MissionResponse
import com.depromeet.team2.mission.service.MissionCatalog
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "미션 설정")
class MissionCatalogController(
    private val catalog: MissionCatalog,
) {
    @GetMapping("/api/v1/missions")
    @Operation(summary = "전체 미션 목록 조회")
    fun list(): ResponseEntity<ApiResponse<List<MissionResponse>>> = ApiResponse.ok(catalog.listMissions())
}
