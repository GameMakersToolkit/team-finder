package com.gmtkgamejam.models.analytivs

import kotlinx.serialization.Serializable

@Serializable
data class AnalyticsViewEvent(
    val query: String,
    var count: Int = 0
)
