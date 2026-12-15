package com.depromeet.team2.member.config

import org.junit.jupiter.api.Test
import org.springframework.core.io.ByteArrayResource
import tools.jackson.module.kotlin.jacksonObjectMapper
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
        val catalog = DefaultAvatarCatalog(jacksonObjectMapper(), resource)

        assertEquals(listOf("fox"), catalog.selectableIds)
        assertEquals("https://images.example.invalid/otter-v2.webp", catalog.urlFor("otter"))
    }
}
