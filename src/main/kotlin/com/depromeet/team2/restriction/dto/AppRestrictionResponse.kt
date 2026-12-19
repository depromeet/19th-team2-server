package com.depromeet.team2.restriction.dto

import com.fasterxml.jackson.annotation.JsonInclude
import java.time.DayOfWeek

data class AppRestrictionResponse(
    val id: Long,
    val intervalMinutes: Int,
    val restrictedDays: List<DayOfWeek>,
    @get:JsonInclude(JsonInclude.Include.ALWAYS)
    val freeUsageWindow: FreeUsageWindow?,
    val enabled: Boolean,
)

data class CreateAppRestrictionResult(
    val created: Boolean,
    val restriction: AppRestrictionResponse,
)
