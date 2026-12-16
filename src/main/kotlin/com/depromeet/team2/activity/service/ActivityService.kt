package com.depromeet.team2.activity.service

import com.depromeet.team2.activity.dto.ActivityCountsResponse
import com.depromeet.team2.activity.dto.AppStopAttempt
import com.depromeet.team2.activity.dto.MissionAttempt
import com.depromeet.team2.activity.dto.RecordActivityResult
import com.depromeet.team2.activity.repository.ActivityRepository
import com.depromeet.team2.global.config.SEOUL_TIME_ZONE_ID
import com.depromeet.team2.global.exception.InvalidRequestException
import com.depromeet.team2.member.service.MemberProfileService
import com.depromeet.team2.mission.service.MissionCatalog
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

@Service
class ActivityService(
    private val profiles: MemberProfileService,
    private val missions: MissionCatalog,
    private val activities: ActivityRepository,
    private val clock: Clock,
) {
    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun recordMission(
        accountId: Long,
        attempt: MissionAttempt,
    ): RecordActivityResult<MissionAttempt> {
        profiles.requireProfile(accountId)
        activities.findMissionAttempt(accountId, attempt.attemptId)?.let { return RecordActivityResult(false, it) }
        validateOccurrence(attempt.occurredAt)
        missions.requireKnown(attempt.missionId)
        val created = activities.insertMissionAttempt(accountId, attempt)
        return RecordActivityResult(created, checkNotNull(activities.findMissionAttempt(accountId, attempt.attemptId)))
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun recordAppStop(
        accountId: Long,
        attempt: AppStopAttempt,
    ): RecordActivityResult<AppStopAttempt> {
        profiles.requireProfile(accountId)
        activities.findAppStopAttempt(accountId, attempt.attemptId)?.let { return RecordActivityResult(false, it) }
        validateOccurrence(attempt.occurredAt)
        val created = activities.insertAppStopAttempt(accountId, attempt)
        return RecordActivityResult(created, checkNotNull(activities.findAppStopAttempt(accountId, attempt.attemptId)))
    }

    @Transactional(readOnly = true)
    fun countToday(
        accountId: Long,
        timeZone: String?,
    ): ActivityCountsResponse {
        profiles.requireProfile(accountId)
        val zoneId = timeZone ?: SEOUL_TIME_ZONE_ID
        if (zoneId !in supportedZones) throw InvalidRequestException("timeZone", "IANA 시간대 이름을 입력해야 합니다.")
        val zone = ZoneId.of(zoneId)
        val date = clock.instant().atZone(zone).toLocalDate()
        return activities.count(date, zone, accountId)
    }

    private fun validateOccurrence(occurredAt: Instant) {
        val now = clock.instant()
        if (occurredAt < now.minus(Duration.ofHours(24)) || occurredAt > now.plus(Duration.ofMinutes(5))) {
            throw InvalidRequestException("occurredAt", "서버 기준 과거 24시간부터 미래 5분 사이의 시각을 입력해야 합니다.")
        }
    }

    companion object {
        private val supportedZones = ZoneId.getAvailableZoneIds()
    }
}
