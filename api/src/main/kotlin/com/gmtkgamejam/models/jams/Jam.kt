package com.gmtkgamejam.models.jams

import kotlinx.serialization.Serializable

@Serializable
data class Jam(
    val jamId: String,
    val name: String,
    var status: JamStatus,
    var start: Long,
    var end: Long,
    var styles: Map<String, String> = emptyMap(),
    val adminIds: List<String> = emptyList(),
    var guildId: String,
    var channelId: String,
    var guildInviteLink: String? = null,
    var discordEnabled: Boolean = true,
    var deletedAt: String? = null,
    var adminInfo: Map<String, AdminInfo> = emptyMap(),
    var bgImageUrl: String = "",
    var logoLargeUrl: String = "",
    var logoStackedUrl: String = "",
    var faviconUrl: String = "",
)
