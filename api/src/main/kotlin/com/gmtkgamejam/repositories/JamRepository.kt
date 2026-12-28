package com.gmtkgamejam.repositories

import com.gmtkgamejam.models.jams.Jam
import com.mongodb.client.model.Filters
import com.mongodb.kotlin.client.coroutine.MongoClient
import com.mongodb.kotlin.client.coroutine.MongoCollection
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.toList
import org.bson.Document

interface JamRepository {
    suspend fun getJams(): Collection<Jam>
    suspend fun updateJam(jam: Jam): Jam
    suspend fun getJam(jamId: String): Jam?
}

open class JamRepositoryImpl(client: MongoClient) : JamRepository {
    private val col: MongoCollection<Jam> = client
        .getDatabase("team-finder")
        .getCollection("jams")

    override suspend fun getJams(): Collection<Jam> {
        return col.find().toList()
    }

    override suspend fun updateJam(jam: Jam): Jam {
        col.updateOne(Filters.eq(Jam::jamId.name, jam.jamId), Document("\$set", jam))
        return jam
    }

    override suspend fun getJam(jamId: String): Jam? {
        return col.find(Filters.eq(Jam::jamId.name, jamId)).firstOrNull()
    }
}
