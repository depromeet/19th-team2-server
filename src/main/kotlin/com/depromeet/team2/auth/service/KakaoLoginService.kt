package com.depromeet.team2.auth.service

import com.depromeet.team2.auth.client.KakaoApiClient
import com.depromeet.team2.auth.config.KakaoProperties
import com.depromeet.team2.auth.dto.KakaoLoginResponse
import com.depromeet.team2.auth.exception.AuthErrorCode
import com.depromeet.team2.auth.exception.KakaoAppMismatchException
import com.depromeet.team2.auth.exception.KakaoInvalidTokenException
import com.depromeet.team2.global.exception.DynamicException
import com.depromeet.team2.member.service.MemberAccountService
import com.depromeet.team2.member.service.MemberProfileService
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClientException
import tools.jackson.databind.ObjectMapper

/**
 * 앱이 카카오 SDK 로그인으로 받은 "카카오" access token 으로 로그인하고, 우리 서버의 access · refresh token(JWT)을 발급한다.
 * 카카오 토큰은 회원번호 확인에만 쓰고 저장하지 않는다. 이후 API 는 우리 서버 토큰으로만 호출한다.
 * 처음 로그인하면 계정만 만들고, 가입 완료는 프로필 생성이다.
 */
@Service
class KakaoLoginService(
    private val kakao: KakaoApiClient,
    private val properties: KakaoProperties,
    private val accounts: MemberAccountService,
    private val profiles: MemberProfileService,
    private val tokens: AuthTokenService,
    private val mapper: ObjectMapper,
) {
    fun login(kakaoAccessToken: String): KakaoLoginResponse {
        val kakaoId = verify(kakaoAccessToken)
        val accountId = accounts.findOrCreateAccountId(KAKAO_LOGIN_ISSUER, kakaoId.toString())
        // 조회가 실패하면 토큰을 발급하지 않도록 먼저 계산한다. (발급 후 실패하면 쓰지 않는 refresh token 이 남음)
        val hasProfile = profiles.exists(accountId)
        return KakaoLoginResponse(tokens.issue(accountId), hasProfile)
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
        // 다른 카카오 앱에서 발급받은 토큰을 가져와 로그인하는 것을 막는다.
        if (appId != properties.appId) throw KakaoAppMismatchException
        return kakaoId ?: throw kakaoUnavailable(null, "카카오 토큰 정보에 회원번호 없음")
    }

    /**
     * 카카오는 내부 장애(-1) · 점검(-7) · 쿼터 초과(-10)도 HTTP 400 으로 준다.
     * 토큰 문제는 401(-401)과 형식 오류(-2)뿐이고, 나머지는 사용자를 다시 로그인시켜도 해결되지 않으므로 장애로 본다.
     * https://developers.kakao.com/docs/ko/rest-api/error-code
     */
    private fun isInvalidToken(e: HttpClientErrorException): Boolean =
        e.statusCode == HttpStatus.UNAUTHORIZED || kakaoErrorCode(e) in INVALID_TOKEN_CODES

    /** 응답 본문 `{"code": -1, "msg": "..."}` 의 code. msg 는 바뀔 수 있어 code 로만 판단한다. */
    private fun kakaoErrorCode(e: HttpClientErrorException): Int? =
        runCatching { mapper.readTree(e.responseBodyAsString).path("code") }
            .getOrNull()
            ?.takeIf { it.isInt }
            ?.asInt()

    // 카카오 장애 · 시간 초과는 원인을 로그에 남기려고 cause 를 담는다. (5xx 라 응답에는 공통 메시지만 나감)
    private fun kakaoUnavailable(
        cause: Exception?,
        detail: String,
    ) = DynamicException(AuthErrorCode.AUTH_KAKAO_UNAVAILABLE, detail = detail, cause = cause)

    companion object {
        const val KAKAO_LOGIN_ISSUER = "kakao"

        /** -401: 유효하지 않은 앱 키 · 토큰, -2: 인자 형식 오류(토큰 형식이 잘못됨) */
        private val INVALID_TOKEN_CODES = setOf(-401, -2)
    }
}
