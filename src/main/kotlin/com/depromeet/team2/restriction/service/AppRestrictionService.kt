package com.depromeet.team2.restriction.service

import com.depromeet.team2.member.service.MemberProfileService
import com.depromeet.team2.restriction.dto.AppRestrictionResponse
import com.depromeet.team2.restriction.dto.CreateAppRestrictionRequest
import com.depromeet.team2.restriction.dto.CreateAppRestrictionResult
import com.depromeet.team2.restriction.dto.FreeUsageWindow
import com.depromeet.team2.restriction.dto.UpdateAppRestrictionRequest
import com.depromeet.team2.restriction.entity.AppRestriction
import com.depromeet.team2.restriction.exception.RestrictionNotFoundException
import com.depromeet.team2.restriction.repository.AppRestrictionRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.time.DayOfWeek
import java.time.LocalDateTime

@Service
class AppRestrictionService(
    private val profiles: MemberProfileService,
    private val restrictions: AppRestrictionRepository,
) {
    @Transactional(readOnly = true)
    fun list(accountId: Long): List<AppRestrictionResponse> {
        profiles.requireProfile(accountId)
        return restrictions.findAllByAccountIdOrderById(accountId).map(::response)
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun create(
        accountId: Long,
        request: CreateAppRestrictionRequest,
    ): CreateAppRestrictionResult {
        profiles.requireProfile(accountId)
        val created =
            restrictions.insertIfAbsent(
                accountId,
                request.clientRequestId,
                request.intervalMinutes.toInt(),
                toDayMask(request.restrictedDays),
                request.freeUsageWindow?.start,
                request.freeUsageWindow?.end,
                request.enabled,
                LocalDateTime.now(),
            ) == 1
        val restriction =
            restrictions.findByAccountIdAndClientRequestId(accountId, request.clientRequestId)
                ?: throw RestrictionNotFoundException
        return CreateAppRestrictionResult(created, response(restriction))
    }

    @Transactional
    fun update(
        accountId: Long,
        restrictionId: Long,
        request: UpdateAppRestrictionRequest,
    ): AppRestrictionResponse {
        profiles.requireProfile(accountId)
        val restriction =
            restrictions.findByAccountIdAndId(accountId, restrictionId)
                ?: throw RestrictionNotFoundException
        val window = if (request.hasFreeUsageWindow) request.freeUsageWindow else freeUsageWindow(restriction)
        restriction.update(
            request.intervalMinutes?.toInt() ?: restriction.intervalMinutes,
            request.restrictedDays?.let(::toDayMask) ?: restriction.restrictedDays,
            window?.start,
            window?.end,
            request.enabled ?: restriction.enabled,
        )
        return response(restriction)
    }

    @Transactional
    fun delete(
        accountId: Long,
        restrictionId: Long,
    ) {
        profiles.requireProfile(accountId)
        if (restrictions.deleteOwned(accountId, restrictionId) == 0) throw RestrictionNotFoundException
    }

    private fun response(restriction: AppRestriction) =
        AppRestrictionResponse(
            id = checkNotNull(restriction.id),
            intervalMinutes = restriction.intervalMinutes,
            restrictedDays = DayOfWeek.entries.filter { day -> restriction.restrictedDays.toInt() and bit(day) != 0 },
            freeUsageWindow = freeUsageWindow(restriction),
            enabled = restriction.enabled,
        )

    private fun freeUsageWindow(restriction: AppRestriction): FreeUsageWindow? =
        restriction.freeStart?.let { FreeUsageWindow(it, checkNotNull(restriction.freeEnd)) }

    private fun toDayMask(days: List<DayOfWeek>): Short = days.fold(0) { mask, day -> mask or bit(day) }.toShort()

    private fun bit(day: DayOfWeek): Int = 1 shl (day.value - 1)
}
