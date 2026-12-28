package com.gmtkgamejam.services

import com.gmtkgamejam.models.posts.PostItem
import com.gmtkgamejam.repositories.AnalyticsRepository

interface AnalyticsService {
    suspend fun trackQueryView(post: PostItem)
    suspend fun trackFullPageView(post: PostItem)
    suspend fun trackQuery(jamId: String, queryParams: Map<String, List<String>>)
    suspend fun trackLogin(jamId: String)
    suspend fun trackHomepageView(jamId: String, viewerKey: String)
    suspend fun trackPostMutation(jamId: String, action: String)
}

class AnalyticsServiceImpl(
    private val repository: AnalyticsRepository,
    private val postService: PostService,
) : AnalyticsService {
    override suspend fun trackQueryView(post: PostItem) {
        postService.addQueryView(post)
    }

    override suspend fun trackFullPageView(post: PostItem) {
        postService.addFullPageView(post)
    }

    override suspend fun trackQuery(jamId: String, queryParams: Map<String, List<String>>) {
        repository.trackQuery(jamId, queryParams)
    }

    override suspend fun trackLogin(jamId: String) {
        repository.trackLogin(jamId)
    }

    override suspend fun trackHomepageView(jamId: String, viewerKey: String) {
        repository.trackHomepageView(jamId, viewerKey)
    }

    override suspend fun trackPostMutation(jamId: String, action: String) {
        repository.trackPostMutation(jamId, action)
    }
}
