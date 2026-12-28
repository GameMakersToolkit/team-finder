package com.gmtkgamejam.repositories

import com.gmtkgamejam.models.analytivs.AnalyticsCommonEvents
import com.gmtkgamejam.models.analytivs.AnalyticsMetricCounter
import com.gmtkgamejam.models.analytivs.AnalyticsViewEvent
import com.mongodb.client.model.Filters
import com.mongodb.client.model.UpdateOptions
import com.mongodb.client.model.Updates.combine
import com.mongodb.client.model.Updates.inc
import com.mongodb.client.model.Updates.setOnInsert
import com.mongodb.kotlin.client.coroutine.MongoClient
import com.mongodb.kotlin.client.coroutine.MongoCollection
import org.bson.Document

interface AnalyticsRepository {
    suspend fun trackQuery(jamId: String, queryParams: Map<String, List<String>>)
    suspend fun trackLogin(jamId: String)
    suspend fun trackPostMutation(jamId: String, action: String)
    suspend fun trackHomepageView(jamId: String, viewerKey: String)
}

open class AnalyticsRepositoryImpl(client: MongoClient) : AnalyticsRepository {
    protected val col: MongoCollection<AnalyticsCommonEvents> = client
        .getDatabase("team-finder")
        .getCollection("analytics-events")

    protected val viewCol: MongoCollection<AnalyticsViewEvent> = client
        .getDatabase("team-finder")
        .getCollection("analytics-view-events")

    protected val metricCol: MongoCollection<AnalyticsMetricCounter> = client
        .getDatabase("team-finder")
        .getCollection("analytics-metric-counters")

    protected val uniqueHomepageViewCol: MongoCollection<Document> = client
        .getDatabase("team-finder")
        .getCollection("analytics-homepage-unique-views")

    override suspend fun trackQuery(jamId: String, queryParams: Map<String, List<String>>) {
        val normalizedJamId = jamId.ifBlank { "unknown" }
        val key = queryParams.toString()

        viewCol.updateOne(
            Filters.eq(AnalyticsViewEvent::query.name, key),
            combine(
                setOnInsert(AnalyticsViewEvent::query.name, key),
                inc(AnalyticsViewEvent::count.name, 1),
            ),
            UpdateOptions().upsert(true)
        )

        queryParams["description"]
            ?.flatMap { it.split(',') }
            ?.map { it.trim().lowercase() }
            ?.filter { it.isNotBlank() }
            ?.forEach { incrementCounter(normalizedJamId, "search_term", "term=$it") }

        val filterKeys = setOf(
            "skillsPossessed",
            "skillsSought",
            "tools",
            "languages",
            "availability",
            "timezoneStart",
            "timezoneEnd",
        )

        queryParams
            .filter { (key, _) -> key in filterKeys }
            .forEach { (key, values) ->
                values
                    .flatMap { it.split(',') }
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .forEach { value -> incrementCounter(normalizedJamId, "search_filter", "filter=$key,value=$value") }
            }

        if (queryParams.none { (key, values) -> key in filterKeys || (key == "description" && values.any { it.isNotBlank() }) }) {
            incrementCounter(normalizedJamId, "search_filter", "filter=none,value=none")
        }
    }

    override suspend fun trackLogin(jamId: String) {
        col.updateOne(
            Filters.eq(AnalyticsCommonEvents::id.name, "events"),
            combine(
                setOnInsert(AnalyticsCommonEvents::id.name, "events"),
                inc(AnalyticsCommonEvents::loginCount.name, 1),
            ),
            UpdateOptions().upsert(true)
        )
        incrementCounter(jamId.ifBlank { "unknown" }, "login", "source=userinfo")
    }

    override suspend fun trackPostMutation(jamId: String, action: String) {
        incrementCounter(jamId.ifBlank { "unknown" }, "post_mutation", "action=$action")
    }

    override suspend fun trackHomepageView(jamId: String, viewerKey: String) {
        val normalizedJamId = jamId.ifBlank { "unknown" }
        incrementCounter(normalizedJamId, "homepage_view", "scope=total")

        val uniqueKey = "${normalizedJamId}|$viewerKey"
        val uniqueInsertResult = uniqueHomepageViewCol.updateOne(
            Filters.eq("_id", uniqueKey),
            combine(
                setOnInsert("_id", uniqueKey),
                setOnInsert("jamId", normalizedJamId),
                setOnInsert("viewerKey", viewerKey),
            ),
            UpdateOptions().upsert(true)
        )

        if (uniqueInsertResult.upsertedId != null) {
            incrementCounter(normalizedJamId, "homepage_view", "scope=unique")
        }
    }

    private suspend fun incrementCounter(jamId: String, metric: String, label: String) {
        val counterId = "${jamId}|${metric}|${label}"
        metricCol.updateOne(
            Filters.eq(AnalyticsMetricCounter::id.name, counterId),
            combine(
                setOnInsert(AnalyticsMetricCounter::id.name, counterId),
                setOnInsert(AnalyticsMetricCounter::jamId.name, jamId),
                setOnInsert(AnalyticsMetricCounter::metric.name, metric),
                setOnInsert(AnalyticsMetricCounter::label.name, label),
                inc(AnalyticsMetricCounter::count.name, 1),
            ),
            UpdateOptions().upsert(true)
        )
    }
}
