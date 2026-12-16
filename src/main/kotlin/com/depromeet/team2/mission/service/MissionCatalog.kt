package com.depromeet.team2.mission.service

import com.depromeet.team2.mission.dto.MissionResponse
import com.depromeet.team2.mission.exception.UnknownMissionIdException
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.Resource
import org.springframework.stereotype.Component
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.ObjectMapper

@Component
class MissionCatalog(
    mapper: ObjectMapper,
    @Value("classpath:missions.json") resource: Resource,
) {
    private val missions =
        resource.inputStream.use { input ->
            val entries = mapper.readValue(input, object : TypeReference<List<MissionResponse?>>() {})
            require(entries.isNotEmpty()) { "At least one mission must be configured" }
            entries.map { entry ->
                requireNotNull(entry) { "Mission entries must be objects" }
                require(entry.missionId.isNotBlank() && entry.title.isNotBlank() && entry.description.isNotBlank()) {
                    "Mission IDs, titles, and descriptions must be non-blank"
                }
                entry
            }
        }

    private val missionIds =
        missions.map { it.missionId }.toSet().also { ids ->
            require(ids.size == missions.size) { "Mission IDs must be unique" }
        }

    fun listMissions(): List<MissionResponse> = missions

    fun requireKnown(missionId: String) {
        if (missionId !in missionIds) throw UnknownMissionIdException
    }
}
