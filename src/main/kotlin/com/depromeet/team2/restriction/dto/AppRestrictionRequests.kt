package com.depromeet.team2.restriction.dto

import com.depromeet.team2.global.config.StrictBooleanDeserializer
import com.depromeet.team2.global.config.StrictLongDeserializer
import com.depromeet.team2.global.config.StrictUuidDeserializer
import com.fasterxml.jackson.annotation.JsonFormat
import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Size
import org.hibernate.validator.constraints.UniqueElements
import tools.jackson.databind.annotation.JsonDeserialize
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.UUID

data class FreeUsageWindow(
    @param:JsonDeserialize(using = MinuteTimeDeserializer::class)
    @get:JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm")
    val start: LocalTime,
    @param:JsonDeserialize(using = MinuteTimeDeserializer::class)
    @get:JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm")
    val end: LocalTime,
) {
    @get:JsonIgnore
    @get:AssertTrue(message = "자유 사용 시간의 시작과 끝은 서로 달라야 합니다.")
    val hasDifferentTimes: Boolean
        get() = start != end
}

data class CreateAppRestrictionRequest(
    @param:JsonDeserialize(using = StrictUuidDeserializer::class)
    val clientRequestId: UUID,
    @param:JsonProperty(required = true)
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictLongDeserializer::class)
    @field:Min(1)
    @field:Max(1440)
    val intervalMinutes: Long,
    @param:JsonSetter(contentNulls = Nulls.FAIL)
    @param:JsonDeserialize(contentUsing = RestrictedDayDeserializer::class)
    @field:Size(min = 1, max = 7)
    @field:UniqueElements
    val restrictedDays: List<DayOfWeek>,
    @param:JsonProperty(required = true)
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictBooleanDeserializer::class)
    val enabled: Boolean,
    @field:Valid
    val freeUsageWindow: FreeUsageWindow? = null,
)

class UpdateAppRestrictionRequest(
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictLongDeserializer::class)
    @field:Min(1)
    @field:Max(1440)
    val intervalMinutes: Long? = null,
    @param:JsonSetter(nulls = Nulls.FAIL, contentNulls = Nulls.FAIL)
    @param:JsonDeserialize(contentUsing = RestrictedDayDeserializer::class)
    @field:Size(min = 1, max = 7)
    @field:UniqueElements
    val restrictedDays: List<DayOfWeek>? = null,
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictBooleanDeserializer::class)
    val enabled: Boolean? = null,
) {
    @get:JsonIgnore
    var hasFreeUsageWindow: Boolean = false
        private set

    @field:Valid
    @set:JsonSetter("freeUsageWindow")
    var freeUsageWindow: FreeUsageWindow? = null
        set(value) {
            field = value
            hasFreeUsageWindow = true
        }

    @get:JsonIgnore
    @get:AssertTrue(message = "변경할 항목을 하나 이상 입력해야 합니다.")
    val hasChanges: Boolean
        get() = intervalMinutes != null || restrictedDays != null || enabled != null || hasFreeUsageWindow
}
