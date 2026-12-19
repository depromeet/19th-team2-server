package com.depromeet.team2.auth.dto

import com.depromeet.team2.global.config.StrictStringDeserializer
import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import tools.jackson.databind.annotation.JsonDeserialize

class KakaoLoginRequest(
    @field:Schema(description = "앱이 카카오 SDK 로그인으로 받은 access token")
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictStringDeserializer::class)
    @field:NotBlank
    val accessToken: String,
)
