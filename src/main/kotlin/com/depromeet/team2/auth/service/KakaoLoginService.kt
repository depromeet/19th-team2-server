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
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClientException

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
) {
    fun login(kakaoAccessToken: String): KakaoLoginResponse {
        val kakaoId = verify(kakaoAccessToken)
        val accountId = accounts.findOrCreateAccountId(KAKAO_LOGIN_ISSUER, kakaoId.toString())
        return KakaoLoginResponse(tokens.issue(accountId), hasProfile = profiles.exists(accountId))
    }

    private fun verify(kakaoAccessToken: String): Long {
        val info =
            try {
                kakao.getAccessTokenInfo("Bearer $kakaoAccessToken")
            } catch (_: HttpClientErrorException) {
                throw KakaoInvalidTokenException
            } catch (e: RestClientException) {
                // 카카오 장애 · 시간 초과는 원인을 로그에 남기려고 cause 를 담는다. (5xx 라 응답에는 공통 메시지만 나감)
                throw DynamicException(AuthErrorCode.AUTH_KAKAO_UNAVAILABLE, detail = "카카오 토큰 정보 조회 실패", cause = e)
            }
        // 다른 카카오 앱에서 발급받은 토큰을 가져와 로그인하는 것을 막는다.
        if (info.appId != properties.appId) {
            throw KakaoAppMismatchException
        }
        return info.id
    }

    companion object {
        const val KAKAO_LOGIN_ISSUER = "kakao"
    }
}
