package com.depromeet.team2.auth.config

import com.depromeet.team2.TEST_APPLE_KEY_PAIR
import com.depromeet.team2.TEST_APPLE_PRIVATE_KEY_PEM
import com.depromeet.team2.TEST_APPLE_TOKEN_ENCRYPTION_KEY
import org.junit.jupiter.api.Test
import java.net.URI
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ApplePropertiesTest {
    private val body = Base64.getEncoder().encodeToString(TEST_APPLE_KEY_PAIR.private.encoded)

    @Test
    fun `p8 은 PEM 그대로, 본문 한 줄, 줄바꿈을 문자 그대로 적은 값 모두 읽는다`() {
        val inputs =
            listOf(
                TEST_APPLE_PRIVATE_KEY_PEM,
                body,
                TEST_APPLE_PRIVATE_KEY_PEM.replace("\n", "\\n"),
            )
        inputs.forEach { assertEquals(TEST_APPLE_KEY_PAIR.private, properties(it).signingKey) }
    }

    @Test
    fun `키 · ID 형식이 틀리면 시작하지 않는다`() {
        assertFailsWith<IllegalArgumentException> { properties("REPLACE_ME") }
        assertFailsWith<IllegalArgumentException> { properties(body, teamId = "REPLACE_ME") }
        assertFailsWith<IllegalArgumentException> { properties(body, keyId = "short") }
        assertFailsWith<IllegalArgumentException> { properties(body, tokenKey = "") }
        assertFailsWith<IllegalArgumentException> { properties(body, tokenKey = "c2hvcnQ=") }
    }

    private fun properties(
        privateKey: String,
        teamId: String = "TEAMID1234",
        keyId: String = "KEYID12345",
        tokenKey: String = TEST_APPLE_TOKEN_ENCRYPTION_KEY,
    ) = AppleProperties("cloud.pauz.app", teamId, keyId, privateKey, tokenKey, URI.create("https://appleid.apple.com"))
}
