package com.depromeet.team2.auth.client

import com.fasterxml.jackson.annotation.JsonProperty
import org.springframework.http.HttpHeaders
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.client.RestClient
import org.springframework.web.client.support.RestClientAdapter
import org.springframework.web.service.annotation.GetExchange
import org.springframework.web.service.annotation.HttpExchange
import org.springframework.web.service.invoker.HttpServiceProxyFactory
import java.net.URI

/** 카카오 API (https://kapi.kakao.com). 실패하면 RestClient 예외(HttpClientErrorException 등)를 그대로 던진다. */
@HttpExchange
interface KakaoApiClient {
    /** 토큰 정보 보기. 토큰을 발급한 앱 ID 와 카카오 회원번호를 돌려준다. 본문이 비어 있으면 null */
    @GetExchange("/v1/user/access_token_info")
    fun getAccessTokenInfo(
        @RequestHeader(HttpHeaders.AUTHORIZATION) authorization: String,
    ): KakaoAccessTokenInfo?

    companion object {
        fun create(
            builder: RestClient.Builder,
            baseUrl: URI,
        ): KakaoApiClient {
            val client = builder.baseUrl(baseUrl.toString()).build()
            return HttpServiceProxyFactory
                .builderFor(RestClientAdapter.create(client))
                .build()
                .createClient(KakaoApiClient::class.java)
        }
    }
}

/** 응답에 값이 빠져도 0 으로 바뀌지 않도록 nullable 로 받고, 서비스에서 검사한다. */
class KakaoAccessTokenInfo(
    /** 카카오 회원번호 */
    @param:JsonProperty("id")
    val id: Long?,
    @param:JsonProperty("app_id")
    val appId: Long?,
)
