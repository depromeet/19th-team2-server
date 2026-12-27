package com.depromeet.team2.member.service

import com.depromeet.team2.member.config.DefaultAvatarCatalog
import com.depromeet.team2.member.dto.AvatarUpload
import com.depromeet.team2.member.dto.AvatarUploadResponse
import com.depromeet.team2.member.dto.CreateAvatarUploadRequest
import com.depromeet.team2.member.dto.CreateMemberProfileRequest
import com.depromeet.team2.member.dto.CreateMemberProfileResult
import com.depromeet.team2.member.dto.MemberProfileResponse
import com.depromeet.team2.member.dto.UpdateMemberProfileRequest
import com.depromeet.team2.member.entity.MemberProfile
import com.depromeet.team2.member.exception.MemberAvatarUploadAlreadyCompletedException
import com.depromeet.team2.member.exception.MemberAvatarUploadExpiredException
import com.depromeet.team2.member.exception.MemberAvatarUploadNotFoundException
import com.depromeet.team2.member.exception.MemberInvalidAvatarIdException
import com.depromeet.team2.member.exception.MemberProfileAlreadyExistsException
import com.depromeet.team2.member.exception.MemberProfileNotFoundException
import com.depromeet.team2.member.exception.MemberProfileRequiredException
import com.depromeet.team2.member.repository.AvatarUploadRepository
import com.depromeet.team2.member.repository.MemberProfileRepository
import net.logstash.logback.argument.StructuredArguments.kv
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID

@Service
class MemberProfileService(
    private val profiles: MemberProfileRepository,
    private val avatars: DefaultAvatarCatalog,
    private val avatarService: MemberAvatarService,
    private val uploads: AvatarUploadRepository,
    private val transactions: TransactionTemplate,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional(readOnly = true)
    fun requireProfile(accountId: Long) {
        if (!profiles.existsById(accountId)) throw MemberProfileRequiredException
    }

    @Transactional(readOnly = true)
    fun get(accountId: Long): MemberProfileResponse =
        response(profiles.findByAccountId(accountId) ?: throw MemberProfileNotFoundException)

    @Transactional(readOnly = true)
    fun exists(accountId: Long): Boolean = profiles.existsByAccountId(accountId)

    @Transactional(isolation = Isolation.READ_COMMITTED)
    fun create(
        accountId: Long,
        request: CreateMemberProfileRequest,
    ): CreateMemberProfileResult {
        val created =
            profiles.insertIfAbsent(
                accountId,
                request.hourlyRateKrw,
                "${adjectives.random()} ${nouns.random()}",
                avatars.initialAvatarId,
                Instant.now(),
            ) == 1
        val profile = checkNotNull(profiles.findByAccountId(accountId))
        if (profile.hourlyRateKrw != request.hourlyRateKrw) throw MemberProfileAlreadyExistsException
        return CreateMemberProfileResult(created, response(profile))
    }

    @Transactional
    fun update(
        accountId: Long,
        request: UpdateMemberProfileRequest,
    ): MemberProfileResponse {
        val profile = profiles.findForUpdate(accountId) ?: throw MemberProfileNotFoundException
        val avatarId = request.avatarId
        if (avatarId != null && avatarId !in avatars.selectableIds) throw MemberInvalidAvatarIdException

        if (avatarId != null && avatarId != profile.avatarId) avatarService.deleteAfterCommit(profile.avatarId)
        profile.update(request.hourlyRateKrw, request.nickname, avatarId)
        return response(profile)
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun createAvatarUpload(
        accountId: Long,
        request: CreateAvatarUploadRequest,
    ): AvatarUploadResponse {
        if (!profiles.existsById(accountId)) throw MemberProfileNotFoundException
        val id = UUID.randomUUID()
        val signed = avatarService.presignUpload(id, request)
        val completeBy = signed.expiresAt.plus(Duration.ofMinutes(10))
        uploads.insert(AvatarUpload(id, accountId, request.contentLength, request.checksumSha256, completeBy))
        log.info("프로필 사진 업로드 URL 발급 완료 {} {}", kv("accountId", accountId), kv("uploadId", id))
        return AvatarUploadResponse(id, signed.url, signed.headers, signed.expiresAt, completeBy)
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun completeAvatarUpload(
        accountId: Long,
        uploadId: UUID,
    ): MemberProfileResponse {
        if (!profiles.existsById(accountId)) throw MemberProfileNotFoundException
        val upload = findUpload(accountId, uploadId)
        if (!upload.completed) {
            requireUnexpired(upload)
            avatarService.verifyUpload(upload)
        }

        val avatarId = avatarService.uploadedAvatarId(uploadId)
        var previousAvatarId: String? = null
        val result =
            checkNotNull(
                transactions.execute {
                    val profile = profiles.findForUpdate(accountId) ?: throw MemberProfileNotFoundException
                    val current = findUpload(accountId, uploadId)
                    if (current.completed) {
                        if (profile.avatarId != avatarId) throw MemberAvatarUploadAlreadyCompletedException
                        return@execute response(profile)
                    }
                    requireUnexpired(current)
                    previousAvatarId = profile.avatarId
                    profile.update(hourlyRateKrw = null, nickname = null, avatarId = avatarId)
                    uploads.complete(accountId, uploadId)
                    response(profile)
                },
            )
        previousAvatarId?.let {
            log.info("프로필 사진 업로드 확정 완료 {} {}", kv("accountId", accountId), kv("uploadId", uploadId))
            avatarService.deleteUpload(it)
        }
        return result
    }

    private fun findUpload(
        accountId: Long,
        id: UUID,
    ): AvatarUpload = uploads.find(accountId, id) ?: throw MemberAvatarUploadNotFoundException

    private fun requireUnexpired(upload: AvatarUpload) {
        if (!clock.instant().isBefore(upload.expiresAt)) throw MemberAvatarUploadExpiredException
    }

    private fun response(profile: MemberProfile): MemberProfileResponse {
        val access = avatarService.access(profile.avatarId)
        return MemberProfileResponse(
            accountId = profile.accountId,
            nickname = profile.nickname,
            hourlyRateKrw = profile.hourlyRateKrw,
            avatarId = profile.avatarId,
            avatarUrl = access.url,
            createdAt = checkNotNull(profile.createdAt),
            avatarUrlExpiresAt = access.expiresAt,
        )
    }

    companion object {
        private val adjectives = listOf("차분한", "씩씩한", "궁금한", "느긋한")
        private val nouns = listOf("수달", "고양이", "펭귄", "토끼")
    }
}
