package com.depromeet.team2.auth.client

import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import java.net.URI
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KakaoApiClientTest {
    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val client = KakaoApiClient.create(builder, URI.create("https://kapi.kakao.com"))

    @Test
    fun `토큰 정보 보기를 Bearer 토큰으로 호출하고 회원번호와 앱 ID 를 읽는다`() {
        server
            .expect(requestTo("https://kapi.kakao.com/v1/user/access_token_info"))
            .andExpect(method(HttpMethod.GET))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer kakao-token"))
            .andRespond(
                withSuccess("""{"id":4242,"expires_in":7199,"app_id":1234}""", MediaType.APPLICATION_JSON),
            )

        val info = assertNotNull(client.getAccessTokenInfo("Bearer kakao-token"))

        assertEquals(4242, info.id)
        assertEquals(1234, info.appId)
        server.verify()
    }

    @Test
    fun `카카오가 401 을 주면 HttpClientErrorException 을 던진다`() {
        server
            .expect(requestTo("https://kapi.kakao.com/v1/user/access_token_info"))
            .andRespond(
                withStatus(HttpStatus.UNAUTHORIZED)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("""{"msg":"this access token does not exist","code":-401}"""),
            )

        assertFailsWith<HttpClientErrorException.Unauthorized> { client.getAccessTokenInfo("Bearer expired") }
    }

    @Test
    fun `카카오가 400 으로 내부 장애를 주면 응답 본문의 code 를 읽을 수 있다`() {
        server
            .expect(requestTo("https://kapi.kakao.com/v1/user/access_token_info"))
            .andRespond(
                withStatus(HttpStatus.BAD_REQUEST)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("""{"msg":"internal error","code":-1}"""),
            )

        val error = assertFailsWith<HttpClientErrorException.BadRequest> { client.getAccessTokenInfo("Bearer token") }
        assertTrue(error.responseBodyAsString.contains("\"code\":-1"))
    }

    @Test
    fun `응답에 회원번호가 빠지면 0 이 아니라 null 로 읽는다`() {
        server
            .expect(requestTo("https://kapi.kakao.com/v1/user/access_token_info"))
            .andRespond(withSuccess("""{"expires_in":7199,"app_id":1234}""", MediaType.APPLICATION_JSON))

        val info = assertNotNull(client.getAccessTokenInfo("Bearer kakao-token"))

        assertNull(info.id)
    }

    @Test
    fun `연결 끊기는 어드민 키와 회원번호를 폼으로 POST 한다`() {
        server
            .expect(requestTo("https://kapi.kakao.com/v1/user/unlink"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "KakaoAK admin-key"))
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
            .andExpect(content().formDataContains(mapOf("target_id_type" to "user_id", "target_id" to "4242")))
            .andRespond(withSuccess("""{"id":4242}""", MediaType.APPLICATION_JSON))

        val response = assertNotNull(client.unlink("KakaoAK admin-key", "user_id", 4242))

        assertEquals(4242, response.id)
        server.verify()
    }
}
