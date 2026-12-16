package com.depromeet.team2.member.service

import com.depromeet.team2.member.config.DefaultAvatarCatalog
import com.depromeet.team2.member.dto.CreateMemberProfileRequest
import com.depromeet.team2.member.dto.CreateMemberProfileResult
import com.depromeet.team2.member.dto.MemberProfileResponse
import com.depromeet.team2.member.dto.UpdateMemberProfileRequest
import com.depromeet.team2.member.entity.MemberProfile
import com.depromeet.team2.member.exception.MemberInvalidAvatarIdException
import com.depromeet.team2.member.exception.MemberProfileAlreadyExistsException
import com.depromeet.team2.member.exception.MemberProfileNotFoundException
import com.depromeet.team2.member.exception.MemberProfileRequiredException
import com.depromeet.team2.member.repository.MemberProfileRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.multipart.MultipartFile
import java.time.LocalDateTime

@Service
class MemberProfileService(
    private val profiles: MemberProfileRepository,
    private val avatars: DefaultAvatarCatalog,
    private val avatarService: MemberAvatarService,
) {
    @Transactional(readOnly = true)
    fun requireProfile(accountId: Long) {
        if (!profiles.existsById(accountId)) throw MemberProfileRequiredException
    }

    @Transactional(readOnly = true)
    fun get(accountId: Long): MemberProfileResponse =
        response(profiles.findByAccountId(accountId) ?: throw MemberProfileNotFoundException)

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
                avatars.selectableIds.random(),
                LocalDateTime.now(),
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

    @Transactional
    fun uploadAvatar(
        accountId: Long,
        image: MultipartFile,
    ): MemberProfileResponse {
        val profile = profiles.findForUpdate(accountId) ?: throw MemberProfileNotFoundException
        val avatarId = avatarService.save(image)
        avatarService.deleteAfterCommit(profile.avatarId)
        profile.update(hourlyRateKrw = null, nickname = null, avatarId = avatarId)
        return response(profile)
    }

    private fun response(profile: MemberProfile): MemberProfileResponse {
        val access = avatarService.access(profile.avatarId)
        return MemberProfileResponse(
            accountId = profile.accountId,
            nickname = profile.nickname,
            hourlyRateKrw = profile.hourlyRateKrw,
            avatarId = profile.avatarId,
            avatarUrl = access.url,
            avatarUrlExpiresAt = access.expiresAt,
        )
    }

    companion object {
        private val adjectives = listOf("차분한", "씩씩한", "궁금한", "느긋한")
        private val nouns = listOf("수달", "고양이", "펭귄", "토끼")
    }
}
