package com.depromeet.team2.restriction.entity

import com.depromeet.team2.global.entity.BaseTimeEntity
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalTime
import java.util.UUID

@Entity
@Table(name = "app_restrictions")
class AppRestriction(
    val accountId: Long,
    val clientRequestId: UUID,
    intervalMinutes: Int,
    restrictedDays: Short,
    freeStart: LocalTime?,
    freeEnd: LocalTime?,
    enabled: Boolean,
) : BaseTimeEntity() {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
        protected set

    var intervalMinutes: Int = intervalMinutes
        protected set

    var restrictedDays: Short = restrictedDays
        protected set

    var freeStart: LocalTime? = freeStart
        protected set

    var freeEnd: LocalTime? = freeEnd
        protected set

    var enabled: Boolean = enabled
        protected set

    fun update(
        intervalMinutes: Int,
        restrictedDays: Short,
        freeStart: LocalTime?,
        freeEnd: LocalTime?,
        enabled: Boolean,
    ) {
        this.intervalMinutes = intervalMinutes
        this.restrictedDays = restrictedDays
        this.freeStart = freeStart
        this.freeEnd = freeEnd
        this.enabled = enabled
    }
}
