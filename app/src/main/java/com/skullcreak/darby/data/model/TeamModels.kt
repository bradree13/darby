package com.skullcreak.darby.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TeamDto(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String,
    @SerialName("mission") val mission: String = "",
    @SerialName("logo_svg") val logoSvg: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null
)

@Serializable
data class AgentDto(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String,
    @SerialName("job_title") val jobTitle: String = "",
    @SerialName("personality") val personality: String = "",
    @SerialName("avatar_svg") val avatarSvg: String? = null,
    @SerialName("avatar_bg_color") val avatarBgColor: String? = null,
    @SerialName("theme_color") val themeColor: String? = null
)
