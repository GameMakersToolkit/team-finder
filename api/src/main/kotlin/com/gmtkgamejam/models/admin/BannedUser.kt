package com.gmtkgamejam.models.admin

import kotlinx.serialization.Serializable

@Serializable
data class BannedUser(
    val discordId: String,
    val banningAdminId: String,
    var bannedAt: String? = null,
)
