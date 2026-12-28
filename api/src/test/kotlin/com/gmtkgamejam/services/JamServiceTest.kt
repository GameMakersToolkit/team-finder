package com.gmtkgamejam.services

import com.gmtkgamejam.models.auth.AuthTokenSet
import com.gmtkgamejam.models.jams.Jam
import com.gmtkgamejam.models.jams.JamStatus
import com.gmtkgamejam.repositories.JamRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import java.util.Date
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class JamServiceTest {
    private lateinit var repository: JamRepository
    private lateinit var service: JamService

    private fun sampleJam(
        jamId: String,
        status: JamStatus = JamStatus.VISIBLE,
        adminIds: List<String> = listOf("admin-1"),
        deletedAt: String? = null,
    ) = Jam(
        jamId = jamId,
        name = "Jam $jamId",
        status = status,
        start = 1_000L,
        end = 2_000L,
        styles = mapOf("--theme-primary" to "#ffffff"),
        adminIds = adminIds,
        guildId = "guild-1",
        channelId = "channel-1",
        guildInviteLink = "https://discord.gg/test",
        discordEnabled = true,
        deletedAt = deletedAt,
    )

    private fun tokenFor(discordId: String, jamId: String) = AuthTokenSet(
        id = "sess-1",
        jamId = jamId,
        discordId = discordId,
        accessToken = "tok",
        tokenType = "Bearer",
        expiry = Date(System.currentTimeMillis() + 60_000),
        refreshToken = "ref",
    )

    @Before
    fun setup() {
        repository = mockk()
        service = JamServiceImpl(repository)
    }

    @Test
    fun `getJams returns visible non-deleted jams and hidden jams only for their own admin`() = runBlocking {
        val visible = sampleJam("visible-jam", JamStatus.VISIBLE)
        val hiddenOwn = sampleJam("hidden-own", JamStatus.HIDDEN, adminIds = listOf("admin-1"))
        val hiddenOther = sampleJam("hidden-other", JamStatus.HIDDEN, adminIds = listOf("admin-2"))
        val deleted = sampleJam("deleted-jam", JamStatus.VISIBLE, deletedAt = "2026-01-01 00:00:00")

        coEvery { repository.getJams() } returns listOf(visible, hiddenOwn, hiddenOther, deleted)

        assertEquals(listOf("visible-jam"), service.getJams(null).map { it.jamId })
        assertEquals(
            listOf("visible-jam", "hidden-own"),
            service.getJams(tokenFor("admin-1", "hidden-own")).map { it.jamId }
        )
        // Admin logged into a different jamId cannot see hidden-own
        assertEquals(
            listOf("visible-jam"),
            service.getJams(tokenFor("admin-1", "visible-jam")).map { it.jamId }
        )
    }

    @Test
    fun `getJam with tokenSet enforces visibility and soft-deletion`() = runBlocking {
        val visible = sampleJam("v1", JamStatus.VISIBLE)
        val hidden = sampleJam("h1", JamStatus.HIDDEN, adminIds = listOf("admin-1"))
        val deleted = sampleJam("d1", JamStatus.VISIBLE, deletedAt = "2026-01-01 00:00:00")

        coEvery { repository.getJam("v1") } returns visible
        coEvery { repository.getJam("h1") } returns hidden
        coEvery { repository.getJam("d1") } returns deleted
        coEvery { repository.getJam("missing") } returns null

        assertEquals(visible, service.getJam("v1", null))
        assertNull(service.getJam("h1", null))
        assertEquals(hidden, service.getJam("h1", tokenFor("admin-1", "h1")))
        assertNull(service.getJam("h1", tokenFor("other-user", "h1")))
        assertNull(service.getJam("d1", tokenFor("admin-1", "d1")))
        assertNull(service.getJam("missing", null))
    }

    @Test
    fun `softDeleteJam sets deletedAt and persists update`() = runBlocking {
        val jam = sampleJam("jam-del")
        coEvery { repository.getJam("jam-del") } returns jam
        coEvery { repository.updateJam(jam) } returns jam
        coEvery { repository.getJam("missing") } returns null

        val result = service.softDeleteJam("jam-del")
        assertNotNull(result)
        assertNotNull(result.deletedAt)
        coVerify(exactly = 1) { repository.updateJam(jam) }

        assertNull(service.softDeleteJam("missing"))
    }
}
