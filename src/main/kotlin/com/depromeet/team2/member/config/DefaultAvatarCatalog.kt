package com.depromeet.team2.member.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.Resource
import org.springframework.stereotype.Component
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.ObjectMapper
import java.net.URI

@Component
class DefaultAvatarCatalog(
    mapper: ObjectMapper,
    @Value("classpath:default-avatars.json") resource: Resource,
    @Value("\${app.member.default-avatar-base-url}") imageBaseUrl: URI,
) {
    private val avatarsById: Map<String, Avatar> =
        resource.inputStream.use { input ->
            val avatars = mapper.readValue(input, object : TypeReference<List<Avatar>>() {})
            val byId =
                avatars.associate { avatar ->
                    avatar.avatarId to avatar.copy(avatarUrl = imageBaseUrl.resolve(avatar.avatarUrl))
                }
            require(byId.size == avatars.size) { "Default avatar IDs must be unique" }
            byId.values.forEach { avatar ->
                require(AVATAR_ID.matches(avatar.avatarId) && !avatar.avatarId.startsWith("upload_")) {
                    "Invalid default avatar ID"
                }
                val url = avatar.avatarUrl
                require(url.scheme == "https" && url.host != null && url.userInfo == null) {
                    "Default avatar URLs must be absolute HTTPS URLs without user credentials"
                }
            }
            byId
        }

    val selectableIds: List<String> =
        avatarsById.values.filter { it.selectable }.map { it.avatarId }.also {
            require(it.isNotEmpty()) { "At least one default avatar must be selectable" }
        }

    val initialAvatarId: String = selectableIds.first()

    fun urlFor(avatarId: String): String {
        val avatar = checkNotNull(avatarsById[avatarId]) { "Stored avatar is missing from the default avatar catalog" }
        return avatar.avatarUrl.toString()
    }

    private data class Avatar(
        val avatarId: String,
        val avatarUrl: URI,
        val selectable: Boolean = true,
    )

    companion object {
        private val AVATAR_ID = Regex("[a-z0-9][a-z0-9_-]*")
    }
}
