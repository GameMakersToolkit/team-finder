package com.gmtkgamejam.repositories

import com.gmtkgamejam.models.posts.FavouritesList
import com.mongodb.client.model.Filters
import com.mongodb.client.model.ReplaceOptions
import com.mongodb.kotlin.client.coroutine.MongoClient
import com.mongodb.kotlin.client.coroutine.MongoCollection
import kotlinx.coroutines.flow.firstOrNull

interface FavouritesRepository {
    suspend fun getFavouritesByUserId(discordId: String): FavouritesList?
    suspend fun saveFavourites(favouritesToSave: FavouritesList)
}

open class FavouritesRepositoryImpl(client: MongoClient) : FavouritesRepository {
    protected val col: MongoCollection<FavouritesList> = client
        .getDatabase("team-finder")
        .getCollection("favourites")

    override suspend fun getFavouritesByUserId(discordId: String): FavouritesList? {
        return col.find(Filters.eq(FavouritesList::discordId.name, discordId)).firstOrNull()
    }

    override suspend fun saveFavourites(favouritesToSave: FavouritesList) {
        col.replaceOne(
            Filters.eq(FavouritesList::discordId.name, favouritesToSave.discordId),
            favouritesToSave,
            ReplaceOptions().upsert(true)
        )
    }
}
