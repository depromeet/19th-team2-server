package com.depromeet.team2.activity.repository

import com.depromeet.team2.activity.dto.ActivityCountsResponse
import com.depromeet.team2.activity.dto.AppStopAttempt
import com.depromeet.team2.activity.dto.MissionAttempt
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

@Repository
class ActivityRepository(
    private val jdbc: JdbcClient,
) {
    fun findMissionAttempt(
        accountId: Long,
        attemptId: UUID,
    ): MissionAttempt? =
        jdbc
            .sql(
                """
                SELECT mission_id, completed, occurred_at
                FROM mission_attempts WHERE account_id = :accountId AND attempt_id = :attemptId
                """,
            ).param("accountId", accountId)
            .param("attemptId", attemptId)
            .query { row, _ ->
                MissionAttempt(
                    attemptId,
                    row.getString("mission_id"),
                    row.getBoolean("completed"),
                    row.getObject("occurred_at", OffsetDateTime::class.java).toInstant(),
                )
            }.optional()
            .orElse(null)

    fun findAppStopAttempt(
        accountId: Long,
        attemptId: UUID,
    ): AppStopAttempt? =
        jdbc
            .sql(
                """
                SELECT stop_selected, occurred_at
                FROM app_stop_attempts WHERE account_id = :accountId AND attempt_id = :attemptId
                """,
            ).param("accountId", accountId)
            .param("attemptId", attemptId)
            .query { row, _ ->
                AppStopAttempt(
                    attemptId,
                    row.getBoolean("stop_selected"),
                    row.getObject("occurred_at", OffsetDateTime::class.java).toInstant(),
                )
            }.optional()
            .orElse(null)

    fun insertMissionAttempt(
        accountId: Long,
        attempt: MissionAttempt,
    ): Boolean =
        jdbc
            .sql(
                """
                INSERT INTO mission_attempts (account_id, attempt_id, mission_id, completed, occurred_at)
                VALUES (:accountId, :attemptId, :missionId, :completed, :occurredAt)
                ON CONFLICT (account_id, attempt_id) DO NOTHING
                """,
            ).param("accountId", accountId)
            .param("attemptId", attempt.attemptId)
            .param("missionId", attempt.missionId)
            .param("completed", attempt.completed)
            .param("occurredAt", attempt.occurredAt.truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC))
            .update() == 1

    fun insertAppStopAttempt(
        accountId: Long,
        attempt: AppStopAttempt,
    ): Boolean =
        jdbc
            .sql(
                """
                INSERT INTO app_stop_attempts (account_id, attempt_id, stop_selected, occurred_at)
                VALUES (:accountId, :attemptId, :stopSelected, :occurredAt)
                ON CONFLICT (account_id, attempt_id) DO NOTHING
                """,
            ).param("accountId", accountId)
            .param("attemptId", attempt.attemptId)
            .param("stopSelected", attempt.stopSelected)
            .param("occurredAt", attempt.occurredAt.truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC))
            .update() == 1

    fun count(
        date: LocalDate,
        zone: ZoneId,
        accountId: Long,
    ): ActivityCountsResponse =
        jdbc
            .sql(
                """
                SELECT
                    (SELECT count(*) FROM mission_attempts
                     WHERE account_id = :accountId AND completed
                     AND occurred_at >= :start AND occurred_at < :end) AS mission_count,
                    (SELECT count(*) FROM app_stop_attempts
                     WHERE account_id = :accountId AND stop_selected
                     AND occurred_at >= :start AND occurred_at < :end) AS stop_count
                """,
            ).param("accountId", accountId)
            .param("start", date.atStartOfDay(zone).toOffsetDateTime())
            .param("end", date.plusDays(1).atStartOfDay(zone).toOffsetDateTime())
            .query { row, _ ->
                ActivityCountsResponse(date, zone.id, row.getLong("mission_count"), row.getLong("stop_count"))
            }.single()
}
