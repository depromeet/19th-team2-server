package com.depromeet.team2.auth.service

import com.depromeet.team2.auth.client.AppleApiClient
import com.depromeet.team2.auth.client.AppleIdTokenDecoder
import com.depromeet.team2.auth.config.AppleProperties
import com.depromeet.team2.auth.dto.SocialLoginResponse
import com.depromeet.team2.auth.exception.AppleInvalidCodeException
import com.depromeet.team2.auth.exception.AppleInvalidTokenException
import com.depromeet.team2.auth.exception.AuthErrorCode
import com.depromeet.team2.auth.repository.AppleCredentialRepository
import com.depromeet.team2.global.exception.DynamicException
import com.depromeet.team2.member.service.MemberAccountService
import com.depromeet.team2.member.service.MemberProfileService
import net.logstash.logback.argument.StructuredArguments.kv
import org.slf4j.LoggerFactory
import org.springframework.security.oauth2.jwt.BadJwtException
import org.springframework.security.oauth2.jwt.JwtException
import org.springframework.stereotype.Service
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClientException
import tools.jackson.databind.ObjectMapper

@Service
class AppleLoginService(
    private val apple: AppleApiClient,
    private val idTokens: AppleIdTokenDecoder,
    private val clientSecrets: AppleClientSecretFactory,
    private val properties: AppleProperties,
    private val credentials: AppleCredentialRepository,
    private val accounts: MemberAccountService,
    private val profiles: MemberProfileService,
    private val tokens: AuthTokenService,
    private val mapper: ObjectMapper,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun login(
        identityToken: String,
        authorizationCode: String,
    ): SocialLoginResponse {
        val appleId = verify(identityToken)
        // 탈퇴할 때 Apple 토큰을 revoke 하려면 refresh token 이 있어야 한다. authorization code 는 5분 · 1회용이라 지금 바꿔 둔다.
        val appleRefreshToken = exchange(authorizationCode, appleId)
        val accountId = accounts.findOrCreateAccountId(APPLE_LOGIN_ISSUER, appleId)
        credentials.save(accountId, appleRefreshToken)
        val hasProfile = profiles.exists(accountId)
        val response = SocialLoginResponse(tokens.issue(accountId), hasProfile)
        log.info("Apple 로그인 완료 {} {}", kv("accountId", accountId), kv("hasProfile", hasProfile))
        return response
    }

    private fun verify(identityToken: String): String =
        try {
            idTokens.decode(identityToken).subject ?: throw AppleInvalidTokenException
        } catch (_: BadJwtException) {
            throw AppleInvalidTokenException
        } catch (e: JwtException) {
            throw appleUnavailable(e, "Apple 공개키 조회 실패")
        }

    private fun exchange(
        authorizationCode: String,
        appleId: String,
    ): String {
        val response =
            try {
                apple.token(properties.clientId, clientSecrets.create(), authorizationCode, "authorization_code")
            } catch (e: HttpClientErrorException) {
                if (appleError(e) == INVALID_GRANT) throw AppleInvalidCodeException
                throw appleUnavailable(e, "Apple 응답 ${e.statusCode.value()} error=${appleError(e)}")
            } catch (e: RestClientException) {
                throw appleUnavailable(e, "Apple 토큰 교환 실패")
            }
        val exchangedAppleId =
            response?.idToken?.let { runCatching { idTokens.decode(it).subject }.getOrNull() }
                ?: throw appleUnavailable(null, "Apple 토큰 응답의 id_token 검증 실패")
        // 다른 사용자의 code 를 받으면 그 사용자의 Apple refresh token 이 이 계정에 저장된다.
        if (exchangedAppleId != appleId) throw AppleInvalidCodeException
        return response.refreshToken?.takeIf { it.isNotBlank() }
            ?: throw appleUnavailable(null, "Apple 토큰 응답에 refresh_token 없음")
    }

    private fun appleError(e: HttpClientErrorException): String? =
        runCatching { mapper.readTree(e.responseBodyAsString).path("error").asString() }.getOrNull()

    private fun appleUnavailable(
        cause: Exception?,
        detail: String,
    ) = DynamicException(AuthErrorCode.AUTH_APPLE_UNAVAILABLE, detail = detail, cause = cause)

    companion object {
        const val APPLE_LOGIN_ISSUER = "apple"
        const val INVALID_GRANT = "invalid_grant"
    }
}
