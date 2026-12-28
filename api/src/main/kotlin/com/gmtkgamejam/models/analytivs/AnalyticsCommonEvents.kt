package com.gmtkgamejam.models.analytivs

import kotlinx.serialization.Serializable

// There will only be one of these in the DB
@Serializable
data class AnalyticsCommonEvents(
    val id: String = "events",
    var loginCount: Int = 0,
)
