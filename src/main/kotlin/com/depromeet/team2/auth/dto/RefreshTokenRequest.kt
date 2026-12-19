package com.depromeet.team2.auth.dto

import com.depromeet.team2.global.config.StrictStringDeserializer
import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import jakarta.validation.constraints.NotBlank
import tools.jackson.databind.annotation.JsonDeserialize

class RefreshTokenRequest(
    @param:JsonSetter(nulls = Nulls.FAIL)
    @param:JsonDeserialize(using = StrictStringDeserializer::class)
    @field:NotBlank
    val refreshToken: String,
)
