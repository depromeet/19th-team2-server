package com.depromeet.team2.auth.config

import com.depromeet.team2.auth.client.AppleApiClient
import com.depromeet.team2.auth.client.AppleIdTokenDecoder
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestTemplate
import java.net.http.HttpClient
import java.time.Duration

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AppleProperties::class)
class AppleClientConfiguration {
    @Bean
    fun appleApiClient(properties: AppleProperties): AppleApiClient =
        AppleApiClient.create(RestClient.builder().requestFactory(requestFactory()), properties.baseUrl)

    @Bean
    fun appleIdTokenDecoder(properties: AppleProperties): AppleIdTokenDecoder {
        val decoder =
            NimbusJwtDecoder
                .withJwkSetUri("${properties.baseUrl.toString().trimEnd('/')}/auth/keys")
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .restOperations(RestTemplate(requestFactory()))
                .build()
        decoder.setJwtValidator(AppleIdTokenDecoder.validator(properties))
        return AppleIdTokenDecoder(decoder)
    }

    private fun requestFactory() =
        JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build())
            .apply { setReadTimeout(READ_TIMEOUT) }

    companion object {
        private val CONNECT_TIMEOUT = Duration.ofSeconds(3)
        private val READ_TIMEOUT = Duration.ofSeconds(5)
    }
}
