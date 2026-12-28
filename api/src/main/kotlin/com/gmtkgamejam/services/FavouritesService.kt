package com.gmtkgamejam.services

import com.gmtkgamejam.models.posts.FavouritesList
import com.gmtkgamejam.models.posts.dtos.FavouritePostDto
import com.gmtkgamejam.repositories.FavouritesRepository

interface FavouritesService {
    suspend fun getFavouritesByUserId(discordId: String): FavouritesList
    suspend fun saveFavourites(favourites: FavouritesList): FavouritesList
    suspend fun addPostAsFavourite(discordId: String, post: FavouritePostDto): FavouritesList
}

class FavouritesServiceImpl(private val repository: FavouritesRepository) : FavouritesService {
    override suspend fun getFavouritesByUserId(discordId: String): FavouritesList {
        return repository.getFavouritesByUserId(discordId) ?: FavouritesList(discordId)
    }

    override suspend fun saveFavourites(favourites: FavouritesList): FavouritesList {
        repository.saveFavourites(favourites)
        return favourites
    }

    override suspend fun addPostAsFavourite(discordId: String, post: FavouritePostDto) =
        this.saveFavourites((repository.getFavouritesByUserId(discordId) ?: FavouritesList(discordId))
            .also {
                it.postIds.add(post.postId)
            }
        )
}
