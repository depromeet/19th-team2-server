package com.depromeet.team2.auth.service

import com.depromeet.team2.auth.client.AppleApiClient
import com.depromeet.team2.auth.client.KakaoApiClient
import com.depromeet.team2.auth.config.AppleProperties
import com.depromeet.team2.auth.config.KakaoProperties
import com.depromeet.team2.auth.exception.AuthErrorCode
import com.depromeet.team2.auth.repository.AppleCredentialRepository
import com.depromeet.team2.global.exception.DynamicException
import com.depromeet.team2.member.service.MemberAccountService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClientException
import tools.jackson.databind.ObjectMapper

@Service
class WithdrawalService(
    private val accounts: MemberAccountService,
    private val kakao: KakaoApiClient,
    private val properties: KakaoProperties,
    private val apple: AppleApiClient,
    private val appleProperties: AppleProperties,
    private val appleClientSecrets: AppleClientSecretFactory,
    private val appleCredentials: AppleCredentialRepository,
    private val mapper: ObjectMapper,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    // 계정을 먼저 지우면 연결 끊기가 실패했을 때 우리 쪽 기록 없이 카카오 연결만 남는다.
    fun withdraw(accountId: Long) {
        val login = accounts.findLogin(accountId) ?: return
        when (login.loginIssuer) {
            KakaoLoginService.KAKAO_LOGIN_ISSUER -> unlinkKakao(login.loginSubject.toLong())
            AppleLoginService.APPLE_LOGIN_ISSUER -> revokeApple(accountId)
        }
        accounts.delete(accountId)
    }

    private fun unlinkKakao(kakaoId: Long) {
        try {
            val unlinked = kakao.unlink("KakaoAK ${properties.adminKey}", "user_id", kakaoId)?.id
            if (unlinked != kakaoId) throw unlinkFailed(null, "카카오 연결 끊기 응답 회원번호 불일치")
        } catch (e: HttpClientErrorException) {
            if (kakaoErrorCode(e) == ALREADY_UNLINKED) return
            throw unlinkFailed(e, "카카오 응답 ${e.statusCode.value()} code=${kakaoErrorCode(e)}")
        } catch (e: RestClientException) {
            throw unlinkFailed(e, "카카오 연결 끊기 실패")
        }
    }

    // Apple 토큰은 사용자가 Apple ID 설정에서 끊거나 만료되는 등 이미 무효일 수 있어, revoke 가 실패해도 탈퇴는 진행한다.
    private fun revokeApple(accountId: Long) {
        try {
            val refreshToken = appleCredentials.findRefreshToken(accountId) ?: return
            apple.revoke(appleProperties.clientId, appleClientSecrets.create(), refreshToken, "refresh_token")
        } catch (e: HttpClientErrorException) {
            if (appleError(e) != AppleLoginService.INVALID_GRANT) {
                log.warn("Apple 토큰 revoke 실패, 탈퇴는 진행 status={} error={}", e.statusCode.value(), appleError(e))
            }
        } catch (e: Exception) {
            log.warn("Apple 토큰 revoke 실패, 탈퇴는 진행 type={}", e.javaClass.simpleName)
        }
    }

    private fun appleError(e: HttpClientErrorException): String? =
        runCatching { mapper.readTree(e.responseBodyAsString).path("error").asString() }.getOrNull()

    private fun kakaoErrorCode(e: HttpClientErrorException): Int? =
        runCatching { mapper.readTree(e.responseBodyAsString).path("code") }
            .getOrNull()
            ?.takeIf { it.isInt }
            ?.asInt()

    private fun unlinkFailed(
        cause: Exception?,
        detail: String,
    ) = DynamicException(AuthErrorCode.AUTH_KAKAO_UNLINK_FAILED, detail = detail, cause = cause)

    companion object {
        private const val ALREADY_UNLINKED = -101
    }
}
