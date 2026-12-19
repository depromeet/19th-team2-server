package com.depromeet.team2.auth.client

import com.fasterxml.jackson.annotation.JsonProperty
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.client.RestClient
import org.springframework.web.client.support.RestClientAdapter
import org.springframework.web.service.annotation.GetExchange
import org.springframework.web.service.annotation.HttpExchange
import org.springframework.web.service.annotation.PostExchange
import org.springframework.web.service.invoker.HttpServiceProxyFactory
import java.net.URI

@HttpExchange
interface KakaoApiClient {
    @GetExchange("/v1/user/access_token_info")
    fun getAccessTokenInfo(
        @RequestHeader(HttpHeaders.AUTHORIZATION) authorization: String,
    ): KakaoAccessTokenInfo?

    @PostExchange("/v1/user/unlink", contentType = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    fun unlink(
        @RequestHeader(HttpHeaders.AUTHORIZATION) authorization: String,
        @RequestParam("target_id_type") targetIdType: String,
        @RequestParam("target_id") targetId: Long,
    ): KakaoUnlinkResponse?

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

class KakaoAccessTokenInfo(
    @param:JsonProperty("id")
    val id: Long?,
    @param:JsonProperty("app_id")
    val appId: Long?,
)

class KakaoUnlinkResponse(
    @param:JsonProperty("id")
    val id: Long?,
)
