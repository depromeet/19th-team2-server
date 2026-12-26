package com.depromeet.team2.auth.service

import com.depromeet.team2.auth.client.KakaoApiClient
import com.depromeet.team2.auth.config.KakaoProperties
import com.depromeet.team2.auth.dto.SocialLoginResponse
import com.depromeet.team2.auth.exception.AuthErrorCode
import com.depromeet.team2.auth.exception.KakaoAppMismatchException
import com.depromeet.team2.auth.exception.KakaoInvalidTokenException
import com.depromeet.team2.global.exception.DynamicException
import com.depromeet.team2.member.service.MemberAccountService
import com.depromeet.team2.member.service.MemberProfileService
import net.logstash.logback.argument.StructuredArguments.kv
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClientException
import tools.jackson.databind.ObjectMapper

@Service
class KakaoLoginService(
    private val kakao: KakaoApiClient,
    private val properties: KakaoProperties,
    private val accounts: MemberAccountService,
    private val profiles: MemberProfileService,
    private val tokens: AuthTokenService,
    private val mapper: ObjectMapper,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun login(kakaoAccessToken: String): SocialLoginResponse {
        val kakaoId = verify(kakaoAccessToken)
        val accountId = accounts.findOrCreateAccountId(KAKAO_LOGIN_ISSUER, kakaoId.toString())
        val hasProfile = profiles.exists(accountId)
        val response = SocialLoginResponse(tokens.issue(accountId), hasProfile)
        log.info("카카오 로그인 완료 {} {}", kv("accountId", accountId), kv("hasProfile", hasProfile))
        return response
    }

    private fun verify(kakaoAccessToken: String): Long {
        val info =
            try {
                kakao.getAccessTokenInfo("Bearer $kakaoAccessToken")
                    ?: throw kakaoUnavailable(null, "카카오 토큰 정보 응답 본문 없음")
            } catch (e: HttpClientErrorException) {
                if (isInvalidToken(e)) throw KakaoInvalidTokenException
                throw kakaoUnavailable(e, "카카오 응답 ${e.statusCode.value()} code=${kakaoErrorCode(e)}")
            } catch (e: RestClientException) {
                throw kakaoUnavailable(e, "카카오 토큰 정보 조회 실패")
            }
        val kakaoId = info.id?.takeIf { it > 0 }
        val appId = info.appId ?: throw kakaoUnavailable(null, "카카오 토큰 정보에 app_id 없음")
        if (appId != properties.appId) throw KakaoAppMismatchException
        return kakaoId ?: throw kakaoUnavailable(null, "카카오 토큰 정보에 회원번호 없음")
    }

    // 카카오는 내부 장애(-1) · 점검(-7) · 쿼터 초과(-10)도 HTTP 400 으로 준다. 토큰 문제는 401(-401) · 형식 오류(-2)뿐이다.
    private fun isInvalidToken(e: HttpClientErrorException): Boolean =
        e.statusCode == HttpStatus.UNAUTHORIZED || kakaoErrorCode(e) in INVALID_TOKEN_CODES

    private fun kakaoErrorCode(e: HttpClientErrorException): Int? =
        runCatching { mapper.readTree(e.responseBodyAsString).path("code") }
            .getOrNull()
            ?.takeIf { it.isInt }
            ?.asInt()

    private fun kakaoUnavailable(
        cause: Exception?,
        detail: String,
    ) = DynamicException(AuthErrorCode.AUTH_KAKAO_UNAVAILABLE, detail = detail, cause = cause)

    companion object {
        const val KAKAO_LOGIN_ISSUER = "kakao"

        private val INVALID_TOKEN_CODES = setOf(-401, -2)
    }
}
