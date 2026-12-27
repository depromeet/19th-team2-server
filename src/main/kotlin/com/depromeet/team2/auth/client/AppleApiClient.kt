package com.depromeet.team2.auth.client

import com.fasterxml.jackson.annotation.JsonProperty
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.client.RestClient
import org.springframework.web.client.support.RestClientAdapter
import org.springframework.web.service.annotation.HttpExchange
import org.springframework.web.service.annotation.PostExchange
import org.springframework.web.service.invoker.HttpServiceProxyFactory
import java.net.URI

@HttpExchange
interface AppleApiClient {
    @PostExchange("/auth/token", contentType = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    fun token(
        @RequestParam("client_id") clientId: String,
        @RequestParam("client_secret") clientSecret: String,
        @RequestParam("code") code: String,
        @RequestParam("grant_type") grantType: String,
    ): AppleTokenResponse?

    @PostExchange("/auth/revoke", contentType = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    fun revoke(
        @RequestParam("client_id") clientId: String,
        @RequestParam("client_secret") clientSecret: String,
        @RequestParam("token") token: String,
        @RequestParam("token_type_hint") tokenTypeHint: String,
    )

    companion object {
        fun create(
            builder: RestClient.Builder,
            baseUrl: URI,
        ): AppleApiClient {
            val client = builder.baseUrl(baseUrl.toString()).build()
            return HttpServiceProxyFactory
                .builderFor(RestClientAdapter.create(client))
                .build()
                .createClient(AppleApiClient::class.java)
        }
    }
}

class AppleTokenResponse(
    @param:JsonProperty("refresh_token")
    val refreshToken: String?,
    @param:JsonProperty("id_token")
    val idToken: String?,
)
