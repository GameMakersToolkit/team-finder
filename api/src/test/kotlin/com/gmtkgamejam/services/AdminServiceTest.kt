package com.gmtkgamejam.services

import com.gmtkgamejam.models.admin.BannedUser
import com.gmtkgamejam.repositories.AdminRepository
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import kotlin.test.assertContentEquals

class TestAdminRepository : AdminRepository {
    val bannedUsers = mutableListOf<BannedUser>()

    override suspend fun banUser(bannedUser: BannedUser) {
        bannedUsers.add(bannedUser)
    }

    override suspend fun unbanUser(bannedUser: BannedUser) {
        bannedUsers.removeIf { it == bannedUser }
    }
}

class AdminServiceTest {
    private lateinit var repository: TestAdminRepository
    private lateinit var service: AdminService

    @Before
    fun beforeEach() {
        repository = TestAdminRepository()
        service = AdminServiceImpl(repository)
    }

    @Test
    fun `should ban a user`() = runBlocking {
        val u = BannedUser("discordId-1", "admin", "just now")
        service.banUser(u)

        assertContentEquals(
            listOf(u),
            repository.bannedUsers
        )
    }

    @Test
    fun `should unban a banned user`() = runBlocking {
        val u = BannedUser("discordId-1", "admin", "just now")
        service.banUser(u)
        service.unbanUser(u)

        assertContentEquals(
            listOf(),
            repository.bannedUsers
        )
    }
}