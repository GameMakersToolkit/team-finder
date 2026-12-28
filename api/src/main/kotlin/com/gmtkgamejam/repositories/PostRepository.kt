package com.gmtkgamejam.repositories

import com.gmtkgamejam.errors.BannedUserException
import com.gmtkgamejam.models.admin.BannedUser
import com.gmtkgamejam.models.posts.PostItem
import com.mongodb.client.model.Filters
import com.mongodb.client.model.FindOneAndUpdateOptions
import com.mongodb.client.model.ReturnDocument
import com.mongodb.client.model.Updates
import com.mongodb.kotlin.client.coroutine.MongoClient
import com.mongodb.kotlin.client.coroutine.MongoCollection
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.toList
import org.bson.conversions.Bson
import org.slf4j.LoggerFactory
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

interface PostRepository {
    suspend fun createPost(postItem: PostItem)
    suspend fun getPosts(filter: Bson, sort: Bson, page: Int): List<PostItem>
    suspend fun getPost(id: String, jamId: String? = null): PostItem?
    suspend fun getPostByAuthorId(authorId: String, jamId: String, ignoreDeletion: Boolean = false): PostItem?
    suspend fun updatePost(postItem: PostItem)
    suspend fun deletePost(postItem: PostItem)
    suspend fun addQueryView(postItem: PostItem)
    suspend fun addFullPageView(postItem: PostItem)
    suspend fun incrementReportCount(id: String): PostItem?
    suspend fun incrementUnableToContactCount(id: String): PostItem?
    suspend fun clearReportCount(id: String, jamId: String): PostItem?
    suspend fun getPostCount(filter: Bson): Int

    companion object {
        const val PAGE_SIZE = 36
    }
}

open class PostRepositoryImpl(client: MongoClient) : PostRepository {
    private val logger = LoggerFactory.getLogger(javaClass)

    private val col: MongoCollection<PostItem> = client
        .getDatabase("team-finder")
        .getCollection("posts")

    private val bannedUsersCol: MongoCollection<BannedUser> = client
        .getDatabase("team-finder")
        .getCollection("banned-users")

    private suspend fun isBanned(discordId: String): Boolean =
        bannedUsersCol.find(Filters.eq(BannedUser::discordId.name, discordId)).firstOrNull() != null

    override suspend fun createPost(postItem: PostItem) {
        if (isBanned(postItem.authorId)) {
            logger.warn("Blocked createPost for banned user {}", postItem.authorId)
            throw BannedUserException(postItem.authorId)
        }

        logger.info("Inserting post {} for user {} in jam {}", postItem.id, postItem.authorId, postItem.jamId)
        col.insertOne(postItem)
    }

    // Un-paginated version should be used for Admin endpoints
    override suspend fun getPosts(filter: Bson, sort: Bson, page: Int): List<PostItem> {
        val pageSize = PostRepository.PAGE_SIZE
        val safePage = page.coerceAtLeast(1)
        val skip = ((safePage.toLong() - 1L) * pageSize).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return col.find(filter).sort(sort).limit(pageSize).skip(skip).toList()
    }

    override suspend fun getPost(id: String, jamId: String?): PostItem? {
        val filter = if (jamId != null) {
            Filters.and(Filters.eq(PostItem::id.name, id), Filters.eq(PostItem::jamId.name, jamId))
        } else {
            Filters.eq(PostItem::id.name, id)
        }
        return col.find(filter).firstOrNull()
    }

    override suspend fun getPostByAuthorId(authorId: String, jamId: String, ignoreDeletion: Boolean): PostItem? {
        var filter: Bson = Filters.and(
            Filters.eq(PostItem::authorId.name, authorId),
            Filters.eq(PostItem::jamId.name, jamId),
        )
        if (!ignoreDeletion) {
            filter = Filters.and(filter, Filters.eq(PostItem::deletedAt.name, null))
        }
        return col.find(filter).firstOrNull()
    }

    override suspend fun getPostCount(filter: Bson): Int {
        return col.countDocuments(Filters.and(filter, Filters.eq(PostItem::deletedAt.name, null))).toInt()
    }

    override suspend fun updatePost(postItem: PostItem) {
        if (isBanned(postItem.authorId)) {
            logger.warn("Blocked updatePost for banned user {}", postItem.authorId)
            throw BannedUserException(postItem.authorId)
        }

        logger.info("Updating post {} for user {}", postItem.id, postItem.authorId)
        val updates = Updates.combine(
            Updates.set(PostItem::author.name, postItem.author),
            Updates.set(PostItem::portfolioLinks.name, postItem.portfolioLinks.toList()),
            Updates.set(PostItem::description.name, postItem.description),
            Updates.set(PostItem::size.name, postItem.size),
            Updates.set(PostItem::skillsPossessed.name, postItem.skillsPossessed?.map { it.name }),
            Updates.set(PostItem::skillsSought.name, postItem.skillsSought?.map { it.name }),
            Updates.set(PostItem::preferredTools.name, postItem.preferredTools?.map { it.name }),
            Updates.set(PostItem::availability.name, postItem.availability.name),
            Updates.set(PostItem::timezoneOffsets.name, postItem.timezoneOffsets.toList()),
            Updates.set(PostItem::languages.name, postItem.languages.toList()),
            Updates.set(PostItem::updatedAt.name, postItem.updatedAt),
        )
        col.updateOne(
            Filters.and(
                Filters.eq(PostItem::id.name, postItem.id),
                Filters.eq(PostItem::jamId.name, postItem.jamId),
                Filters.eq(PostItem::deletedAt.name, null),
            ),
            updates
        )
    }

    override suspend fun deletePost(postItem: PostItem) {
        val deletedAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        postItem.deletedAt = deletedAt
        logger.info("Soft deleting post {} for user {}", postItem.id, postItem.authorId)
        col.updateOne(
            Filters.and(
                Filters.eq(PostItem::id.name, postItem.id),
                Filters.eq(PostItem::jamId.name, postItem.jamId),
            ),
            Updates.set(PostItem::deletedAt.name, deletedAt)
        )
    }

    override suspend fun addQueryView(postItem: PostItem) {
        postItem.queryCount += 1
        col.updateOne(
            Filters.and(
                Filters.eq(PostItem::id.name, postItem.id),
                Filters.eq(PostItem::jamId.name, postItem.jamId),
            ),
            Updates.inc(PostItem::queryCount.name, 1)
        )
    }

    override suspend fun addFullPageView(postItem: PostItem) {
        postItem.fullPageViewCount += 1
        col.updateOne(
            Filters.and(
                Filters.eq(PostItem::id.name, postItem.id),
                Filters.eq(PostItem::jamId.name, postItem.jamId),
            ),
            Updates.inc(PostItem::fullPageViewCount.name, 1)
        )
    }

    override suspend fun incrementReportCount(id: String): PostItem? {
        return col.findOneAndUpdate(
            Filters.and(Filters.eq(PostItem::id.name, id), Filters.eq(PostItem::deletedAt.name, null)),
            Updates.inc(PostItem::reportCount.name, 1),
            FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER)
        )
    }

    override suspend fun incrementUnableToContactCount(id: String): PostItem? {
        return col.findOneAndUpdate(
            Filters.and(Filters.eq(PostItem::id.name, id), Filters.eq(PostItem::deletedAt.name, null)),
            Updates.inc(PostItem::unableToContactCount.name, 1),
            FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER)
        )
    }

    override suspend fun clearReportCount(id: String, jamId: String): PostItem? {
        return col.findOneAndUpdate(
            Filters.and(Filters.eq(PostItem::id.name, id), Filters.eq(PostItem::jamId.name, jamId)),
            Updates.set(PostItem::reportCount.name, 0),
            FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER)
        )
    }
}
