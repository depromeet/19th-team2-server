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
    MEMBER_AVATAR_UPLOAD_NOT_FOUND(HttpStatus.NOT_FOUND, "사진 업로드 요청을 찾을 수 없습니다."),
    MEMBER_AVATAR_UPLOAD_EXPIRED(HttpStatus.CONFLICT, "사진 업로드 요청이 만료되었습니다."),
    MEMBER_AVATAR_UPLOAD_NOT_READY(HttpStatus.CONFLICT, "S3 사진 업로드를 완료해 주세요."),
    MEMBER_AVATAR_UPLOAD_MISMATCH(HttpStatus.BAD_REQUEST, "업로드한 사진이 요청 정보와 일치하지 않습니다."),
    MEMBER_AVATAR_UPLOAD_ALREADY_COMPLETED(HttpStatus.CONFLICT, "이미 반영한 사진 업로드 요청입니다."),
}

object MemberProfileNotFoundException : CodeException(MemberErrorCode.MEMBER_PROFILE_NOT_FOUND)

object MemberProfileAlreadyExistsException : CodeException(MemberErrorCode.MEMBER_PROFILE_ALREADY_EXISTS)

object MemberInvalidAvatarIdException : CodeException(MemberErrorCode.MEMBER_INVALID_AVATAR_ID)

object MemberProfileRequiredException : CodeException(MemberErrorCode.MEMBER_PROFILE_REQUIRED)

object MemberUnsupportedAvatarFormatException : CodeException(MemberErrorCode.MEMBER_UNSUPPORTED_AVATAR_FORMAT)

object MemberAvatarStorageUnavailableException : CodeException(MemberErrorCode.MEMBER_AVATAR_STORAGE_UNAVAILABLE)

object MemberAvatarUploadNotFoundException : CodeException(MemberErrorCode.MEMBER_AVATAR_UPLOAD_NOT_FOUND)

object MemberAvatarUploadExpiredException : CodeException(MemberErrorCode.MEMBER_AVATAR_UPLOAD_EXPIRED)

object MemberAvatarUploadNotReadyException : CodeException(MemberErrorCode.MEMBER_AVATAR_UPLOAD_NOT_READY)

object MemberAvatarUploadMismatchException : CodeException(MemberErrorCode.MEMBER_AVATAR_UPLOAD_MISMATCH)

object MemberAvatarUploadAlreadyCompletedException : CodeException(
    MemberErrorCode.MEMBER_AVATAR_UPLOAD_ALREADY_COMPLETED,
)
