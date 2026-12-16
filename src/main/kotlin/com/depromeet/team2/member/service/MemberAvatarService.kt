package com.depromeet.team2.member.service

import com.depromeet.team2.member.config.DefaultAvatarCatalog
import com.depromeet.team2.member.dto.AvatarAccess
import com.depromeet.team2.member.dto.DefaultAvatarResponse
import com.depromeet.team2.member.exception.MemberAvatarStorageUnavailableException
import com.depromeet.team2.member.repository.MemberProfileRepository
import com.depromeet.team2.member.storage.AvatarJpeg
import com.depromeet.team2.member.storage.AvatarStorage
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.web.multipart.MultipartFile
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

    fun save(image: MultipartFile): String {
        val jpeg = AvatarJpeg.sanitize(image)
        val storage = storage()
        val id = UUID.randomUUID()
        TransactionSynchronizationManager.registerSynchronization(
            object : TransactionSynchronization {
                override fun afterCompletion(status: Int) {
                    if (status == TransactionSynchronization.STATUS_ROLLED_BACK) deleteIfPossible(storage, id)
                }
            },
        )
        try {
            storage.put(id, jpeg)
        } catch (error: SdkException) {
            log.warn("프로필 사진 저장 실패 type={}", error.javaClass.simpleName)
            throw MemberAvatarStorageUnavailableException
        }
        return "$UPLOAD_PREFIX$id"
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

    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Seoul")
    fun deleteUnreferencedUploads() {
        val storage = storageProvider.ifAvailable ?: return
        val cutoff = clock.instant().minus(Duration.ofHours(24))
        try {
            storage.uploadsBefore(cutoff).forEach { id ->
                if (!profiles.existsByAvatarId("$UPLOAD_PREFIX$id")) deleteIfPossible(storage, id)
            }
        } catch (error: SdkException) {
            log.warn("프로필 사진 정리 대상 조회 실패 type={}", error.javaClass.simpleName)
        }
    }

    private fun storage(): AvatarStorage = storageProvider.ifAvailable ?: throw MemberAvatarStorageUnavailableException

    private fun deleteIfPossible(
        storage: AvatarStorage,
        id: UUID,
    ) {
        try {
            storage.delete(id)
        } catch (error: RuntimeException) {
            log.warn("교체된 프로필 사진 삭제 실패 type={}", error.javaClass.simpleName)
        }
    }

    private fun uploadId(avatarId: String): UUID? =
        avatarId.takeIf { it.startsWith(UPLOAD_PREFIX) }?.removePrefix(UPLOAD_PREFIX)?.let(UUID::fromString)

    companion object {
        private const val UPLOAD_PREFIX = "upload_"
    }
}
