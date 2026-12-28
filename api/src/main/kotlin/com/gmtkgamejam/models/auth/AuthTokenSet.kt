package com.gmtkgamejam.models.auth

import java.util.*

data class AuthTokenSet(
    val id: String,
    val jamId: String,
    val discordId: String,
    var accessToken: String,
    val tokenType: String,
    var expiry: Date,
    var refreshToken: String?,
    val createdAt: Date = Date(),
) {
    fun refresh(refreshedTokenSet: DiscordRefreshTokenResponse) {
        this.accessToken = refreshedTokenSet.access_token
        this.expiry = Date(System.currentTimeMillis() + refreshedTokenSet.expires_in * 1000L)
        this.refreshToken = refreshedTokenSet.refresh_token
    }
}
