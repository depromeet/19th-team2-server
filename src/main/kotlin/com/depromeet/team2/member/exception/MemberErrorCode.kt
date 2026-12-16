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
    MEMBER_PROFILE_REQUIRED(HttpStatus.CONFLICT, "프로필을 먼저 설정해야 합니다."),
    MEMBER_INVALID_AVATAR_ID(HttpStatus.BAD_REQUEST, "선택할 수 없는 기본 이미지입니다."),
    MEMBER_UNSUPPORTED_AVATAR_FORMAT(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "JPEG 이미지를 올려야 합니다."),
    MEMBER_AVATAR_STORAGE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "프로필 사진 저장소를 사용할 수 없습니다."),
}

object MemberProfileNotFoundException : CodeException(MemberErrorCode.MEMBER_PROFILE_NOT_FOUND)

object MemberProfileAlreadyExistsException : CodeException(MemberErrorCode.MEMBER_PROFILE_ALREADY_EXISTS)

object MemberInvalidAvatarIdException : CodeException(MemberErrorCode.MEMBER_INVALID_AVATAR_ID)

object MemberProfileRequiredException : CodeException(MemberErrorCode.MEMBER_PROFILE_REQUIRED)

object MemberUnsupportedAvatarFormatException : CodeException(MemberErrorCode.MEMBER_UNSUPPORTED_AVATAR_FORMAT)

object MemberAvatarStorageUnavailableException : CodeException(MemberErrorCode.MEMBER_AVATAR_STORAGE_UNAVAILABLE)
