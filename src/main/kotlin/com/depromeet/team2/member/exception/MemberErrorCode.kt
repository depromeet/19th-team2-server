package com.depromeet.team2.member.exception

import com.depromeet.team2.global.exception.CodeException
import com.depromeet.team2.global.exception.ErrorCode
import org.springframework.http.HttpStatus

enum class MemberErrorCode(
    override val status: HttpStatus,
    override val message: String,
) : ErrorCode {
    MEMBER_PROFILE_NOT_FOUND(HttpStatus.NOT_FOUND, "프로필을 찾을 수 없습니다."),
    MEMBER_PROFILE_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 프로필이 설정되어 있습니다."),
    MEMBER_INVALID_AVATAR_ID(HttpStatus.BAD_REQUEST, "선택할 수 없는 기본 이미지입니다."),
}

object MemberProfileNotFoundException : CodeException(MemberErrorCode.MEMBER_PROFILE_NOT_FOUND)

object MemberProfileAlreadyExistsException : CodeException(MemberErrorCode.MEMBER_PROFILE_ALREADY_EXISTS)

object MemberInvalidAvatarIdException : CodeException(MemberErrorCode.MEMBER_INVALID_AVATAR_ID)
