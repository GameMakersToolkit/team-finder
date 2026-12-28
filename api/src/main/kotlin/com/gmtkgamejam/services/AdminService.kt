package com.gmtkgamejam.services

import com.gmtkgamejam.models.admin.BannedUser
import com.gmtkgamejam.repositories.AdminRepository

interface AdminService {
    suspend fun banUser(bannedUser: BannedUser)
    suspend fun unbanUser(bannedUser: BannedUser)
}

class AdminServiceImpl(private val repository: AdminRepository) : AdminService {
    override suspend fun banUser(bannedUser: BannedUser) {
        repository.banUser(bannedUser)
    }

    override suspend fun unbanUser(bannedUser: BannedUser) {
        repository.unbanUser(bannedUser)
    }
}
