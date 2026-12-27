package com.depromeet.team2.mission.service

import com.depromeet.team2.mission.dto.MissionResponse
import com.depromeet.team2.mission.entity.Mission
import com.depromeet.team2.mission.exception.UnknownMissionIdException
import org.springframework.stereotype.Component

@Component
class MissionCatalog {
    private val missions =
        Mission.entries.map { MissionResponse(it.id, it.title) }.also {
            require(it.isNotEmpty()) { "At least one mission must be configured" }
        }

    private val missionIds =
        missions.map { it.missionId }.toSet().also { ids ->
            require(ids.size == missions.size) { "Mission IDs must be unique" }
        }

    fun listMissions(): List<MissionResponse> = missions

    internal fun isKnown(missionId: String): Boolean = missionId in missionIds

    fun requireKnown(missionId: String) {
        if (!isKnown(missionId)) throw UnknownMissionIdException
    }
}
