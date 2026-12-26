package com.depromeet.team2.auth.config

import com.depromeet.team2.auth.exception.AuthErrorCode
import com.depromeet.team2.global.payload.ErrorResponse
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.security.config.Customizer
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.SecurityFilterChain
import tools.jackson.databind.ObjectMapper

internal const val TEMPORARY_LOGIN_PATH = "/api/v1/auth/temporary-login"
internal const val KAKAO_LOGIN_PATH = "/api/v1/auth/login/kakao"
internal const val APPLE_LOGIN_PATH = "/api/v1/auth/login/apple"
internal const val REISSUE_PATH = "/api/v1/auth/reissue"
internal const val LOGOUT_PATH = "/api/v1/auth/logout"

private val PUBLIC_PATHS = arrayOf(TEMPORARY_LOGIN_PATH, KAKAO_LOGIN_PATH, APPLE_LOGIN_PATH, REISSUE_PATH, LOGOUT_PATH)

@Configuration(proxyBeanMethods = false)
class SecurityConfiguration(
    private val mapper: ObjectMapper,
) {
    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        val entryPoint = authenticationEntryPoint()
        val bearerTokens = DefaultBearerTokenResolver()

        return http
            .securityMatcher("/api/v1/**")
            .cors(Customizer.withDefaults())
            .csrf { it.disable() }
            .requestCache { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests {
                it.requestMatchers(*PUBLIC_PATHS).permitAll()
                it.anyRequest().authenticated()
            }.exceptionHandling { it.authenticationEntryPoint(entryPoint) }
            .oauth2ResourceServer {
                it.bearerTokenResolver { request ->
                    if (request.requestURI.removePrefix(request.contextPath) in PUBLIC_PATHS) {
                        null
                    } else {
                        bearerTokens.resolve(request)
                    }
                }
                it.jwt(Customizer.withDefaults())
                it.authenticationEntryPoint(entryPoint)
            }.addFilterAfter(UserIdMdcFilter(), BearerTokenAuthenticationFilter::class.java)
            .build()
    }

    private fun authenticationEntryPoint() =
        AuthenticationEntryPoint { _, response, _ ->
            val code = AuthErrorCode.AUTH_UNAUTHENTICATED
            response.status = code.status.value()
            response.contentType = MediaType.APPLICATION_JSON_VALUE
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
            mapper.writeValue(response.outputStream, ErrorResponse.of(code))
        }
}
