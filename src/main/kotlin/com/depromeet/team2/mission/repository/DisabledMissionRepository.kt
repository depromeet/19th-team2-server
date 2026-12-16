package com.depromeet.team2.mission.repository

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

@Repository
class DisabledMissionRepository(
    private val jdbc: JdbcClient,
) {
    fun findIds(accountId: Long): List<String> =
        jdbc
            .sql("SELECT mission_id FROM disabled_missions WHERE account_id = :accountId ORDER BY mission_id")
            .param("accountId", accountId)
            .query { row, _ -> row.getString("mission_id") }
            .list()

    fun disable(
        accountId: Long,
        missionId: String,
    ) {
        jdbc
            .sql(
                """
                INSERT INTO disabled_missions (account_id, mission_id) VALUES (:accountId, :missionId)
                ON CONFLICT (account_id, mission_id) DO NOTHING
                """,
            ).param("accountId", accountId)
            .param("missionId", missionId)
            .update()
    }

    fun enable(
        accountId: Long,
        missionId: String,
    ) {
        jdbc
            .sql("DELETE FROM disabled_missions WHERE account_id = :accountId AND mission_id = :missionId")
            .param("accountId", accountId)
            .param("missionId", missionId)
            .update()
    }
}
