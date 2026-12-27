package com.depromeet.team2.member.dto

import com.depromeet.team2.global.config.StrictLongDeserializer
import com.depromeet.team2.global.config.StrictStringDeserializer
import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Pattern
import tools.jackson.databind.annotation.JsonDeserialize

private const val MAX_HOURLY_RATE_KRW = 5_000_000L

data class CreateMemberProfileRequest(
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictLongDeserializer::class)
    @field:Min(1)
    @field:Max(MAX_HOURLY_RATE_KRW)
    val hourlyRateKrw: Long,
)

data class UpdateMemberProfileRequest(
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictLongDeserializer::class)
    @field:Min(1)
    @field:Max(MAX_HOURLY_RATE_KRW)
    val hourlyRateKrw: Long? = null,
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictStringDeserializer::class)
    @field:Pattern(regexp = "(?Us)(?=.*\\S).{1,20}", message = "닉네임은 공백만으로 구성할 수 없고 최대 20자입니다.")
    val nickname: String? = null,
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictStringDeserializer::class)
    val avatarId: String? = null,
) {
    @get:JsonIgnore
    @get:AssertTrue(message = "변경할 항목을 하나 이상 입력해야 합니다.")
    val hasChanges: Boolean
        get() = hourlyRateKrw != null || nickname != null || avatarId != null
}
