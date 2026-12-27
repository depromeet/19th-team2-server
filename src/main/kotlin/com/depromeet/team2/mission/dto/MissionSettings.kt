package com.depromeet.team2.mission.dto

import com.depromeet.team2.global.config.StrictBooleanDeserializer
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import tools.jackson.databind.annotation.JsonDeserialize

data class UpdateMissionSettingRequest(
    @param:JsonProperty(required = true)
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictBooleanDeserializer::class)
    val enabled: Boolean,
)

data class MissionSettingsResponse(
    val disabledMissionIds: List<String>,
)

data class MissionSettingResponse(
    val missionId: String,
    val enabled: Boolean,
)
