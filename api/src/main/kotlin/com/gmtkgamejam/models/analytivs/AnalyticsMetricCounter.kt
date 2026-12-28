package com.gmtkgamejam.models.analytivs

import kotlinx.serialization.Serializable

@Serializable
data class AnalyticsMetricCounter(
    val id: String,
    val jamId: String,
    val metric: String,
    val label: String = "",
    var count: Long = 0,
)
