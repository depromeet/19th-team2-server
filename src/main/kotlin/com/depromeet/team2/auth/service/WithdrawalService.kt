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

/**
 * 회원 탈퇴. 소셜 계정이면 그 provider 와의 연결을 먼저 끊고 계정을 지운다.
 * 연결 끊기가 실패하면 계정을 지우지 않는다. (지운 뒤 끊기가 실패하면 우리 쪽 기록 없이 카카오 연결만 남음)
 */
@Service
class WithdrawalService(
    private val accounts: MemberAccountService,
    private val kakao: KakaoApiClient,
    private val properties: KakaoProperties,
    private val mapper: ObjectMapper,
) {
    /** 이미 없는 계정이어도 성공으로 본다. (재시도 · 중복 요청) */
    fun withdraw(accountId: Long) {
        val login = accounts.findLogin(accountId) ?: return
        if (login.loginIssuer == KakaoLoginService.KAKAO_LOGIN_ISSUER) unlinkKakao(login.loginSubject.toLong())
        accounts.delete(accountId)
    }

    private fun unlinkKakao(kakaoId: Long) {
        try {
            kakao.unlink("KakaoAK ${properties.adminKey}", "user_id", kakaoId)
        } catch (e: HttpClientErrorException) {
            // 이미 연결이 끊긴 사용자(-101)는 탈퇴의 목적이 이뤄진 상태라 그대로 진행한다.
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

    // 5xx 라 detail 은 응답에 나가지 않고 로그에만 남는다. 어드민 키는 넣지 않는다.
    private fun unlinkFailed(
        cause: Exception,
        detail: String,
    ) = DynamicException(AuthErrorCode.AUTH_KAKAO_UNLINK_FAILED, detail = detail, cause = cause)

    companion object {
        /** 해당 앱에 연결되지 않은 사용자 */
        private const val ALREADY_UNLINKED = -101
    }
}
