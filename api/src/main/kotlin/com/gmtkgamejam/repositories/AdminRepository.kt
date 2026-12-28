package com.gmtkgamejam.repositories

import com.gmtkgamejam.models.admin.BannedUser
import com.mongodb.client.model.Filters
import com.mongodb.kotlin.client.coroutine.MongoClient
import com.mongodb.kotlin.client.coroutine.MongoCollection
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

interface AdminRepository {
    suspend fun banUser(bannedUser: BannedUser)
    suspend fun unbanUser(bannedUser: BannedUser)
}

class AdminRepositoryImpl(client: MongoClient) : AdminRepository {
    private val bannedUserCol: MongoCollection<BannedUser> = client
        .getDatabase("team-finder")
        .getCollection("banned-users")

    override suspend fun banUser(bannedUser: BannedUser) {
        bannedUser.bannedAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        bannedUserCol.insertOne(bannedUser)
    }

    override suspend fun unbanUser(bannedUser: BannedUser) {
        bannedUserCol.deleteMany(Filters.eq(BannedUser::discordId.name, bannedUser.discordId))
    }
}
