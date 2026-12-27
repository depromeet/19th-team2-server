package com.depromeet.team2.activity.dto

import com.depromeet.team2.global.config.StrictBooleanDeserializer
import com.depromeet.team2.global.config.StrictStringDeserializer
import com.depromeet.team2.global.config.StrictUuidDeserializer
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import tools.jackson.databind.annotation.JsonDeserialize
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class MissionAttempt(
    @param:JsonDeserialize(using = StrictUuidDeserializer::class)
    val attemptId: UUID,
    @param:JsonDeserialize(using = StrictStringDeserializer::class)
    val missionId: String,
    @param:JsonProperty(required = true)
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictBooleanDeserializer::class)
    val completed: Boolean,
    @param:JsonDeserialize(using = UtcInstantDeserializer::class)
    val occurredAt: Instant,
)

data class AppStopAttempt(
    @param:JsonDeserialize(using = StrictUuidDeserializer::class)
    val attemptId: UUID,
    @param:JsonProperty(required = true)
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictBooleanDeserializer::class)
    val stopSelected: Boolean,
    @param:JsonDeserialize(using = UtcInstantDeserializer::class)
    val occurredAt: Instant,
)

data class RecordActivityResult<T>(
    val created: Boolean,
    val attempt: T,
)

data class ActivityCountsResponse(
    val date: LocalDate,
    val timeZone: String,
    val missionCompletedCount: Long,
    val appStopSuccessCount: Long,
)
