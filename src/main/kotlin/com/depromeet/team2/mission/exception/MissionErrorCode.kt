package com.depromeet.team2.mission.exception

import com.depromeet.team2.global.exception.CodeException
import com.depromeet.team2.global.exception.ErrorCode
import org.springframework.http.HttpStatus

enum class MissionErrorCode(
    override val status: HttpStatus,
    override val message: String,
) : ErrorCode {
    MISSION_UNKNOWN_ID(HttpStatus.BAD_REQUEST, "공통 미션 목록에 없는 ID입니다."),
}

object UnknownMissionIdException : CodeException(MissionErrorCode.MISSION_UNKNOWN_ID)
