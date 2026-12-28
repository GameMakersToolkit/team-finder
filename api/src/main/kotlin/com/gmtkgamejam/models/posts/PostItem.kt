package com.gmtkgamejam.models.posts

import com.gmtkgamejam.models.posts.dtos.PostItemCreateDto
import kotlinx.serialization.Serializable
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

@Serializable
data class PostItem (
    val id: String,
    val jamId: String,

    var author: String,
    var authorId: String,
    var portfolioLinks: Set<String> = emptySet(),

    var description: String,
    var size: Int,

    var skillsPossessed: Set<Skills>? = null,
    var skillsSought: Set<Skills>? = null,

    var preferredTools: Set<Tools>? = null,
    var availability: Availability,
    var timezoneOffsets: Set<Int> = emptySet(),
    var languages: Set<String> = emptySet(),

    var queryCount: Int = 0,
    var fullPageViewCount: Int = 0,

    // Reported by the flag icon for inappropriate content
    var reportCount: Int = 0,

    // Optional flag for users to report the linked profile as
    // unabled to be contacted by discord CTA
    var unableToContactCount: Int = 0,

    // Managed by DB
    val createdAt: String,
    var updatedAt: String,
    var deletedAt: String? = null,
) {
    var isFavourite: Boolean = false
    companion object {
        fun fromCreateDto(dto: PostItemCreateDto): PostItem {
            // TODO: Standardise datetime format
            val currentDatetime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
            return PostItem(
                UUID.randomUUID().toString(),
                dto.jamId,
                dto.author,
                dto.authorId,
                dto.portfolioLinks,
                dto.description.take(2000),
                dto.size,
                dto.skillsPossessed,
                dto.skillsSought,
                dto.preferredTools,
                dto.availability,
                dto.timezoneOffsets.filter { it >= -12 && it <= 12 }.toSet(),
                dto.languages,
                0,
                0,
                0,
                0,
                currentDatetime,
                currentDatetime,
                null
            )
        }
    }
}
