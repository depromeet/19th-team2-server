package com.depromeet.team2.member.service

import com.depromeet.team2.global.config.UTC_TIME_ZONE_ID
import com.depromeet.team2.global.exception.DynamicException
import com.depromeet.team2.member.config.DefaultAvatarCatalog
import com.depromeet.team2.member.dto.AvatarAccess
import com.depromeet.team2.member.dto.AvatarUpload
import com.depromeet.team2.member.dto.CreateAvatarUploadRequest
import com.depromeet.team2.member.dto.DefaultAvatarResponse
import com.depromeet.team2.member.dto.PresignedAvatarUpload
import com.depromeet.team2.member.exception.MemberAvatarStorageUnavailableException
import com.depromeet.team2.member.exception.MemberAvatarUploadMismatchException
import com.depromeet.team2.member.exception.MemberAvatarUploadNotReadyException
import com.depromeet.team2.member.exception.MemberErrorCode.MEMBER_AVATAR_STORAGE_UNAVAILABLE
import com.depromeet.team2.member.repository.AvatarUploadRepository
import com.depromeet.team2.member.repository.MemberProfileRepository
import com.depromeet.team2.member.storage.AvatarJpeg
import com.depromeet.team2.member.storage.AvatarStorage
import net.logstash.logback.argument.StructuredArguments.kv
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import software.amazon.awssdk.core.exception.SdkException
import java.time.Clock
import java.time.Duration
import java.time.temporal.ChronoUnit
import java.util.UUID

@Service
class MemberAvatarService(
    private val avatars: DefaultAvatarCatalog,
    private val storageProvider: ObjectProvider<AvatarStorage>,
    private val profiles: MemberProfileRepository,
    private val uploads: AvatarUploadRepository,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun listDefaults(): List<DefaultAvatarResponse> =
        avatars.selectableIds.map { avatarId -> DefaultAvatarResponse(avatarId, avatars.urlFor(avatarId)) }

    fun access(avatarId: String): AvatarAccess {
        val uploadId = uploadId(avatarId) ?: return AvatarAccess(avatars.urlFor(avatarId))
        val expiresAt = clock.instant().truncatedTo(ChronoUnit.SECONDS).plus(Duration.ofMinutes(15))
        return AvatarAccess(storage().signedUrl(uploadId, expiresAt), expiresAt)
    }

    fun presignUpload(
        id: UUID,
        request: CreateAvatarUploadRequest,
    ): PresignedAvatarUpload =
        try {
            storage().presignUpload(id, request.contentLength, request.checksumSha256, Duration.ofMinutes(5))
        } catch (error: SdkException) {
            throw storageUnavailable("프로필 사진 업로드 URL 발급 실패", error)
        }

    fun verifyUpload(upload: AvatarUpload) {
        val storage = storage()
        try {
            val matches =
                storage.matchesUpload(upload.id, upload.contentLength, upload.checksumSha256)
                    ?: throw MemberAvatarUploadNotReadyException
            if (!matches) throw MemberAvatarUploadMismatchException
            val header = storage.readJpegHeader(upload.id) ?: throw MemberAvatarUploadNotReadyException
            AvatarJpeg.validateHeader(header)
        } catch (error: SdkException) {
            throw storageUnavailable("프로필 사진 업로드 확인 실패", error)
        }
    }

    fun uploadedAvatarId(id: UUID): String = "$UPLOAD_PREFIX$id"

    fun deleteUpload(avatarId: String) {
        val id = uploadId(avatarId) ?: return
        val storage = storageProvider.ifAvailable ?: return
        deleteIfPossible(storage, id)
    }

    fun deleteAfterCommit(avatarId: String) {
        val id = uploadId(avatarId) ?: return
        val storage = storageProvider.ifAvailable ?: return
        TransactionSynchronizationManager.registerSynchronization(
            object : TransactionSynchronization {
                override fun afterCommit() = deleteIfPossible(storage, id)
            },
        )
    }

    @Scheduled(cron = "0 30 18 * * *", zone = UTC_TIME_ZONE_ID)
    fun deleteUnreferencedUploads() {
        val storage = storageProvider.ifAvailable ?: return
        val cutoff = clock.instant().minus(Duration.ofHours(24))
        uploads.deleteExpired(cutoff)
        try {
            storage.uploadsBefore(cutoff).forEach { id ->
                if (!profiles.existsByAvatarId(uploadedAvatarId(id))) deleteIfPossible(storage, id)
            }
        } catch (error: SdkException) {
            log.warn("프로필 사진 정리 대상 조회 실패 {}", kv("exceptionType", error.javaClass.simpleName))
        }
    }

    private fun storage(): AvatarStorage = storageProvider.ifAvailable ?: throw MemberAvatarStorageUnavailableException

    private fun storageUnavailable(
        detail: String,
        error: SdkException,
    ): DynamicException =
        // SDK 예외 메시지에 요청 정보가 포함될 수 있으므로 실패 단계와 예외 종류만 전달한다.
        DynamicException(MEMBER_AVATAR_STORAGE_UNAVAILABLE, "$detail type=${error.javaClass.simpleName}")

    private fun deleteIfPossible(
        storage: AvatarStorage,
        id: UUID,
    ) {
        try {
            storage.delete(id)
        } catch (error: RuntimeException) {
            log.warn("프로필 사진 삭제 실패 {} {}", kv("uploadId", id), kv("exceptionType", error.javaClass.simpleName))
        }
    }

    private fun uploadId(avatarId: String): UUID? =
        avatarId.takeIf { it.startsWith(UPLOAD_PREFIX) }?.removePrefix(UPLOAD_PREFIX)?.let(UUID::fromString)

    companion object {
        private const val UPLOAD_PREFIX = "upload_"
    }
}
