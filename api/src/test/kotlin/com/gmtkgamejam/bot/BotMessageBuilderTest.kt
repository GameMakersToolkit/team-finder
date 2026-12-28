package com.gmtkgamejam.bot

import com.gmtkgamejam.models.jams.Jam
import com.gmtkgamejam.models.jams.JamStatus
import com.gmtkgamejam.models.posts.Availability
import com.gmtkgamejam.models.posts.PostItem
import com.gmtkgamejam.models.posts.Skills
import com.gmtkgamejam.models.posts.Tools
import com.gmtkgamejam.services.JamService
import com.gmtkgamejam.services.PostService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.javacord.api.entity.user.User
import org.junit.Before
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BotMessageBuilderTest {
    private lateinit var postService: PostService
    private lateinit var jamService: JamService
    private lateinit var builder: BotMessageBuilder

    private val jam = Jam(
        jamId = "example-jam",
        name = "Example Jam",
        status = JamStatus.VISIBLE,
        start = 1_000L,
        end = 2_000L,
        styles = emptyMap(),
        adminIds = emptyList(),
        guildId = "g1",
        channelId = "c1",
        guildInviteLink = null,
    )

    private val post = PostItem(
        id = "post-1",
        jamId = "example-jam",
        author = "Alice",
        authorId = "100",
        portfolioLinks = emptySet(),
        description = "x".repeat(300),
        size = 2,
        skillsPossessed = setOf(Skills.CODE),
        skillsSought = setOf(Skills.ART_2D),
        preferredTools = setOf(Tools.GODOT),
        availability = Availability.FULL_TIME,
        timezoneOffsets = setOf(-5, 2),
        languages = setOf("en"),
        queryCount = 0,
        fullPageViewCount = 0,
        reportCount = 0,
        unableToContactCount = 0,
        createdAt = "2026-01-01 00:00:00",
        updatedAt = "2026-01-01 00:00:00",
        deletedAt = null,
    )

    @Before
    fun setup() {
        postService = mockk()
        jamService = mockk()
        builder = BotMessageBuilder(postService, jamService)
    }

    @Test
    fun `canBuildEmbedFromUser checks whether sender has a post in the jam`() = runBlocking {
        val sender = mockk<User> {
            every { id } returns 100L
        }
        coEvery { postService.getPostByAuthorId("100", "example-jam") } returns post
        coEvery { postService.getPostByAuthorId("100", "other-jam") } returns null

        assertTrue(builder.canBuildEmbedFromUser(sender, "example-jam"))
        assertFalse(builder.canBuildEmbedFromUser(sender, "other-jam"))
    }

    @Test
    fun `basicMessage mentions recipient, sender, and jam name`() = runBlocking {
        val sender = mockk<User> {
            every { mentionTag } returns "<@100>"
        }
        val recipient = mockk<User> {
            every { mentionTag } returns "<@200>"
        }
        coEvery { jamService.getJam("example-jam") } returns jam

        val message = builder.basicMessage(recipient, sender, "example-jam")
        assertTrue(message.contains("<@200>"))
        assertTrue(message.contains("<@100>"))
        assertTrue(message.contains("Example Jam"))
    }

    @Test
    fun `embedMessage builds embed for sender with post`() = runBlocking {
        val sender = mockk<User> {
            every { id } returns 100L
            every { name } returns "Alice"
        }
        val recipient = mockk<User> {
            every { name } returns "Bob"
        }
        coEvery { postService.getPostByAuthorId("100", "example-jam") } returns post
        coEvery { jamService.getJam("example-jam") } returns jam

        val embed = builder.embedMessage(recipient, sender, "example-jam")
        assertTrue(embed.toString().isNotBlank())
        val delegate = embed.javaClass.getDeclaredField("delegate").apply { isAccessible = true }.get(embed)
        @Suppress("UNCHECKED_CAST")
        val fields = delegate.javaClass.getDeclaredField("fields").apply { isAccessible = true }.get(delegate) as List<org.javacord.api.entity.message.embed.EmbedField>
        val tzFieldValue = fields.first { it.name == "Timezone(s)" }.value
        assertTrue(tzFieldValue.contains("UTC-5"), "Expected UTC-5 in timezone field: $tzFieldValue")
        assertFalse(tzFieldValue.contains("UTC--5"), "Unexpected double-minus UTC--5 in timezone field: $tzFieldValue")
    }
}
