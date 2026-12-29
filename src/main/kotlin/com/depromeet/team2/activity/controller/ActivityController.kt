package com.depromeet.team2.activity.controller

import com.depromeet.team2.activity.dto.ActivityCountsResponse
import com.depromeet.team2.activity.dto.AppStopAttempt
import com.depromeet.team2.activity.dto.MissionAttempt
import com.depromeet.team2.activity.service.ActivityService
import com.depromeet.team2.global.payload.ApiResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import net.logstash.logback.argument.StructuredArguments.kv
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.security.Principal
import io.swagger.v3.oas.annotations.responses.ApiResponse as OpenApiResponse

@RestController
@RequestMapping("/api/v1/me")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "수행 기록")
class ActivityController(
    private val activities: ActivityService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @PostMapping("/mission-attempts")
    @Operation(
        summary = "미션 수행 결과 기록",
        responses = [
            OpenApiResponse(responseCode = "200", description = "재요청에 최초 결과 반환", useReturnTypeSchema = true),
            OpenApiResponse(responseCode = "201", description = "수행 결과 최초 저장", useReturnTypeSchema = true),
        ],
    )
    fun recordMission(
        principal: Principal,
        @RequestBody request: MissionAttempt,
    ): ResponseEntity<ApiResponse<MissionAttempt>> {
        val accountId = principal.name.toLong()
        val result = activities.recordMission(accountId, request)
        if (log.isDebugEnabled) {
            log.debug(
                "미션 수행 기록 처리 완료 {} {} {}",
                kv("accountId", accountId),
                kv("attemptId", result.attempt.attemptId),
                kv("created", result.created),
            )
        }
        return if (result.created) ApiResponse.created(result.attempt) else ApiResponse.ok(result.attempt)
    }

    @PostMapping("/app-stop-attempts")
    @Operation(
        summary = "앱 멈추기 선택 결과 기록",
        responses = [
            OpenApiResponse(responseCode = "200", description = "재요청에 최초 결과 반환", useReturnTypeSchema = true),
            OpenApiResponse(responseCode = "201", description = "선택 결과 최초 저장", useReturnTypeSchema = true),
        ],
    )
    fun recordAppStop(
        principal: Principal,
        @RequestBody request: AppStopAttempt,
    ): ResponseEntity<ApiResponse<AppStopAttempt>> {
        val accountId = principal.name.toLong()
        val result = activities.recordAppStop(accountId, request)
        if (log.isDebugEnabled) {
            log.debug(
                "앱 멈추기 기록 처리 완료 {} {} {}",
                kv("accountId", accountId),
                kv("attemptId", result.attempt.attemptId),
                kv("created", result.created),
            )
        }
        return if (result.created) ApiResponse.created(result.attempt) else ApiResponse.ok(result.attempt)
    }

    @GetMapping("/activity-counts")
    @Operation(summary = "오늘의 미션 완료와 앱 멈추기 성공 횟수 조회")
    fun countToday(
        principal: Principal,
        @Parameter(description = "집계 시간대의 IANA ID")
        @RequestParam(defaultValue = "Asia/Seoul")
        timeZone: String,
    ): ResponseEntity<ApiResponse<ActivityCountsResponse>> =
        ApiResponse.ok(activities.countToday(principal.name.toLong(), timeZone))
}
