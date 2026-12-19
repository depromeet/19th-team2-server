package com.depromeet.team2.restriction.repository

import com.depromeet.team2.restriction.entity.AppRestriction
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

interface AppRestrictionRepository : Repository<AppRestriction, Long> {
    fun findAllByAccountIdOrderById(accountId: Long): List<AppRestriction>

    fun findByAccountIdAndClientRequestId(
        accountId: Long,
        clientRequestId: UUID,
    ): AppRestriction?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    fun findByAccountIdAndId(
        accountId: Long,
        id: Long,
    ): AppRestriction?

    @Modifying
    @Query(
        value = """
            INSERT INTO app_restrictions (
                account_id, client_request_id, interval_minutes, restricted_days,
                free_start, free_end, enabled, created_at, updated_at
            )
            VALUES (
                :accountId, :clientRequestId, :intervalMinutes, :restrictedDays,
                :freeStart, :freeEnd, :enabled, :now, :now
            )
            ON CONFLICT (account_id, client_request_id) DO NOTHING
        """,
        nativeQuery = true,
    )
    fun insertIfAbsent(
        accountId: Long,
        clientRequestId: UUID,
        intervalMinutes: Int,
        restrictedDays: Short,
        freeStart: LocalTime?,
        freeEnd: LocalTime?,
        enabled: Boolean,
        now: LocalDateTime,
    ): Int

    @Modifying
    @Query("delete from AppRestriction restriction where restriction.accountId = :accountId and restriction.id = :id")
    fun deleteOwned(
        accountId: Long,
        id: Long,
    ): Int
}
