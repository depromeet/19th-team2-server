package com.depromeet.team2.member.config

import org.junit.jupiter.api.Test
import org.springframework.core.io.ByteArrayResource
import org.springframework.core.io.ClassPathResource
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.net.URI
import kotlin.test.assertEquals

class DefaultAvatarCatalogTest {
    @Test
    fun `새 선택에서 제외된 이미지의 URL을 기존 프로필에 제공한다`() {
        val resource =
            ByteArrayResource(
                """
                [
                  {"avatarId":"fox","avatarUrl":"https://images.example.invalid/fox-v1.webp"},
                  {"avatarId":"otter","avatarUrl":"https://images.example.invalid/otter-v2.webp","selectable":false}
                ]
                """.trimIndent().toByteArray(),
            )
        val catalog = DefaultAvatarCatalog(jacksonObjectMapper(), resource, URI("https://images.example.invalid"))

        assertEquals(listOf("fox"), catalog.selectableIds)
        assertEquals("fox", catalog.initialAvatarId)
        assertEquals("https://images.example.invalid/otter-v2.webp", catalog.urlFor("otter"))
    }

    @Test
    fun `기본 이미지를 배정하고 기존 예시 이미지 ID도 같은 URL로 조회한다`() {
        val catalog =
            DefaultAvatarCatalog(
                jacksonObjectMapper(),
                ClassPathResource("default-avatars.json"),
                URI("https://cdn.example.invalid"),
            )

        assertEquals("default", catalog.initialAvatarId)
        val url = "https://cdn.example.invalid/avatars/defaults/default-v1.webp"
        assertEquals(url, catalog.urlFor("default"))
        assertEquals(url, catalog.urlFor("example_avatar"))
        assertEquals(url, catalog.urlFor("example_avatar_alt"))
    }
}
