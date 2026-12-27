package com.depromeet.team2.auth.config

import com.depromeet.team2.auth.client.KakaoApiClient
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.RestClient
import java.net.http.HttpClient
import java.time.Duration

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(KakaoProperties::class)
class KakaoClientConfiguration {
    @Bean
    fun kakaoApiClient(properties: KakaoProperties): KakaoApiClient {
        val httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build()
        val requestFactory = JdkClientHttpRequestFactory(httpClient).apply { setReadTimeout(READ_TIMEOUT) }
        return KakaoApiClient.create(RestClient.builder().requestFactory(requestFactory), properties.baseUrl)
    }

    companion object {
        private val CONNECT_TIMEOUT = Duration.ofSeconds(3)
        private val READ_TIMEOUT = Duration.ofSeconds(5)
    }
}
