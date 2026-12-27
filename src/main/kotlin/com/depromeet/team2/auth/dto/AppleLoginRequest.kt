package com.depromeet.team2.auth.dto

import com.depromeet.team2.global.config.StrictStringDeserializer
import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import tools.jackson.databind.annotation.JsonDeserialize

class AppleLoginRequest(
    @field:Schema(description = "Apple 로그인으로 받은 identityToken (JWT)")
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictStringDeserializer::class)
    @field:NotBlank
    val identityToken: String,
    @field:Schema(description = "Apple 로그인으로 받은 authorizationCode (5분 · 1회용)")
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictStringDeserializer::class)
    @field:NotBlank
    val authorizationCode: String,
)
