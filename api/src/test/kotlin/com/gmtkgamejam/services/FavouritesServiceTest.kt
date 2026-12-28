package com.gmtkgamejam.services

import com.gmtkgamejam.models.posts.dtos.FavouritePostDto
import com.gmtkgamejam.models.posts.FavouritesList
import com.gmtkgamejam.repositories.FavouritesRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals

class FavouritesServiceTest {
    private lateinit var repository: FavouritesRepository
    private lateinit var service: FavouritesService

    @Before
    fun beforeEach() {
        repository = mockk()
        service = FavouritesServiceImpl(repository)
    }

    @Test
    fun `should add to existing list`() = runBlocking {
        val discordId = "existing-user"
        coEvery { repository.getFavouritesByUserId(discordId) } returns FavouritesList(discordId, mutableListOf("post1"))
        coEvery { repository.saveFavourites(any()) } just runs

        val result = service.addPostAsFavourite(discordId, FavouritePostDto("post2"))
        assertEquals(2, result.postIds.size)
        assertTrue(result.postIds.contains("post2"))

        val captured = slot<FavouritesList>()
        coVerify(exactly = 1) { repository.saveFavourites(capture(captured)) }
        assertTrue(captured.captured.postIds.contains("post1"))
        assertTrue(captured.captured.postIds.contains("post2"))
    }

    @Test
    fun `should create new list if added for new user`() = runBlocking {
        val discordId = "new-user"

        coEvery { repository.getFavouritesByUserId(discordId) } returns null
        coEvery { repository.saveFavourites(any()) } just runs

        val result = service.addPostAsFavourite(discordId, FavouritePostDto("post1"))
        assertEquals(discordId, result.discordId)
        assertEquals(1, result.postIds.size)
        assertTrue(result.postIds.contains("post1"))

        coVerify(exactly = 1) { repository.getFavouritesByUserId(discordId) }
        val captured = slot<FavouritesList>()
        coVerify(exactly = 1) { repository.saveFavourites(capture(captured)) }
        assertEquals(discordId, captured.captured.discordId)
        assertTrue(captured.captured.postIds.contains("post1"))
    }
}