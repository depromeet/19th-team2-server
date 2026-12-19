package com.depromeet.team2.auth.service

import com.depromeet.team2.auth.client.KakaoApiClient
import com.depromeet.team2.auth.config.KakaoProperties
import com.depromeet.team2.auth.exception.AuthErrorCode
import com.depromeet.team2.global.exception.DynamicException
import com.depromeet.team2.member.service.MemberAccountService
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClientException
import tools.jackson.databind.ObjectMapper

@Service
class WithdrawalService(
    private val accounts: MemberAccountService,
    private val kakao: KakaoApiClient,
    private val properties: KakaoProperties,
    private val mapper: ObjectMapper,
) {
    // 계정을 먼저 지우면 연결 끊기가 실패했을 때 우리 쪽 기록 없이 카카오 연결만 남는다.
    fun withdraw(accountId: Long) {
        val login = accounts.findLogin(accountId) ?: return
        if (login.loginIssuer == KakaoLoginService.KAKAO_LOGIN_ISSUER) unlinkKakao(login.loginSubject.toLong())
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
