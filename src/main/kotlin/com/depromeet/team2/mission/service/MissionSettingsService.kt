package com.depromeet.team2.mission.service

import com.depromeet.team2.member.service.MemberProfileService
import com.depromeet.team2.mission.dto.MissionSettingResponse
import com.depromeet.team2.mission.dto.MissionSettingsResponse
import com.depromeet.team2.mission.repository.DisabledMissionRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class MissionSettingsService(
    private val profiles: MemberProfileService,
    private val catalog: MissionCatalog,
    private val disabledMissions: DisabledMissionRepository,
) {
    @Transactional(readOnly = true)
    fun get(accountId: Long): MissionSettingsResponse {
        profiles.requireProfile(accountId)
        return MissionSettingsResponse(disabledMissions.findIds(accountId).filter(catalog::isKnown))
    }

    @Transactional
    fun update(
        accountId: Long,
        missionId: String,
        enabled: Boolean,
    ): MissionSettingResponse {
        profiles.requireProfile(accountId)
        catalog.requireKnown(missionId)
        if (enabled) {
            disabledMissions.enable(accountId, missionId)
        } else {
            disabledMissions.disable(accountId, missionId)
        }
        return MissionSettingResponse(missionId, enabled)
    }
}
