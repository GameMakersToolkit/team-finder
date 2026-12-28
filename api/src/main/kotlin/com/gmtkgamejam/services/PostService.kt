package com.gmtkgamejam.services

import com.gmtkgamejam.models.posts.PostItem
import com.gmtkgamejam.models.posts.dtos.PostItemCreateDto
import com.gmtkgamejam.models.posts.dtos.PostItemUpdateDto
import com.gmtkgamejam.repositories.PostRepository
import org.bson.conversions.Bson
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.min

interface PostService {
    suspend fun createPost(postItem: PostItem)
    suspend fun getPosts(filter: Bson, sort: Bson, page: Int): List<PostItem>
    suspend fun getPost(id: String, jamId: String? = null): PostItem?
    suspend fun getPostByAuthorId(authorId: String, jamId: String, ignoreDeletion: Boolean = false): PostItem?
    suspend fun getPostCount(filter: Bson): Int
    suspend fun updatePost(postItem: PostItem)
    suspend fun deletePost(postItem: PostItem)
    suspend fun addQueryView(postItem: PostItem)
    suspend fun addFullPageView(postItem: PostItem)
    suspend fun incrementReportCount(id: String): PostItem?
    suspend fun incrementUnableToContactCount(id: String): PostItem?
    suspend fun clearReportCount(id: String, jamId: String): PostItem?
    fun createPostFromDto(dto: PostItemCreateDto, authorId: String): PostItem
    fun applyUpdate(post: PostItem, dto: PostItemUpdateDto): PostItem
}

class PostServiceImpl(private val repository: PostRepository) : PostService {

    override suspend fun createPost(postItem: PostItem) {
        repository.createPost(postItem)
    }

    // Un-paginated version should be used for Admin endpoints
    override suspend fun getPosts(filter: Bson, sort: Bson, page: Int): List<PostItem> {
        return repository.getPosts(filter, sort, page)
    }

    override suspend fun getPost(id: String, jamId: String?): PostItem? {
        return repository.getPost(id, jamId)
    }

    override suspend fun getPostByAuthorId(authorId: String, jamId: String, ignoreDeletion: Boolean): PostItem? {
        return repository.getPostByAuthorId(authorId, jamId, ignoreDeletion)
    }

    override suspend fun getPostCount(filter: Bson): Int {
        return repository.getPostCount(filter)
    }

    override suspend fun updatePost(postItem: PostItem) {
        repository.updatePost(postItem)
    }

    override suspend fun deletePost(postItem: PostItem) {
        repository.deletePost(postItem)
    }

    override suspend fun addQueryView(postItem: PostItem) {
        repository.addQueryView(postItem)
    }

    override suspend fun addFullPageView(postItem: PostItem) {
        repository.addFullPageView(postItem)
    }

    override suspend fun incrementReportCount(id: String): PostItem? {
        return repository.incrementReportCount(id)
    }

    override suspend fun incrementUnableToContactCount(id: String): PostItem? {
        return repository.incrementUnableToContactCount(id)
    }

    override suspend fun clearReportCount(id: String, jamId: String): PostItem? {
        return repository.clearReportCount(id, jamId)
    }

    override fun createPostFromDto(dto: PostItemCreateDto, authorId: String): PostItem {
        dto.authorId = authorId
        dto.timezoneOffsets = dto.timezoneOffsets.filter { tz -> tz >= -12 && tz <= 12 }.toSet()
        dto.size = min(dto.size, 100)
        return PostItem.fromCreateDto(dto)
    }

    override fun applyUpdate(post: PostItem, dto: PostItemUpdateDto): PostItem {
        dto.author?.also { post.author = it }
        dto.portfolioLinks?.also { post.portfolioLinks = it }
        dto.description?.also { post.description = it }
        dto.size?.also { post.size = min(it, 100) }
        dto.skillsPossessed?.also { post.skillsPossessed = it }
        dto.skillsSought?.also { post.skillsSought = it }
        dto.preferredTools?.also { post.preferredTools = it }
        dto.languages?.also { post.languages = it }
        dto.availability?.also { post.availability = it }
        dto.timezoneOffsets?.also { post.timezoneOffsets = it.filter { tz -> tz >= -12 && tz <= 12 }.toSet() }

        post.updatedAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        return post
    }
}
