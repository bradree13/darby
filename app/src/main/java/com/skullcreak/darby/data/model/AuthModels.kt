package com.skullcreak.darby.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AuthStatusDto(
    @SerialName("enabled") val enabled: Boolean = false,
    @SerialName("has_password") val hasPassword: Boolean = false,
    @SerialName("authenticated") val authenticated: Boolean = false
)

@Serializable
data class LoginRequest(
    @SerialName("password") val password: String
)
