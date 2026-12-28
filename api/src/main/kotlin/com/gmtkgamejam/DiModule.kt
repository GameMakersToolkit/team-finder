package com.gmtkgamejam

import com.gmtkgamejam.bot.DiscordBot
import com.gmtkgamejam.discord.discordHttpClient
import com.gmtkgamejam.repositories.*
import com.gmtkgamejam.services.*
import com.mongodb.kotlin.client.coroutine.MongoClient
import io.ktor.client.*
import io.ktor.server.application.*
import io.ktor.server.plugins.di.*

@Suppress("unused")
fun Application.diModule() {
    val appConfig = environment.config
    dependencies {
        provide<Config> { Config(appConfig) }
        provide<HttpClient> { discordHttpClient() }
        provide<MongoClient> {
            val config: Config = resolve()
            MongoClient.create(config.getString("secrets.database.url"))
        }

        provide<AdminRepository> { AdminRepositoryImpl(resolve()) }
        provide<AnalyticsRepository> { AnalyticsRepositoryImpl(resolve()) }
        provide<FavouritesRepository> { FavouritesRepositoryImpl(resolve()) }
        provide<JamRepository> { JamRepositoryImpl(resolve()) }
        provide<PostRepository> { PostRepositoryImpl(resolve()) }

        provide<AuthTokenEncryptionService> { AuthTokenEncryptionService(resolve()) }
        provide<AuthService> { AuthServiceImpl(resolve(), resolve(), resolve()) }
        provide<AdminService> { AdminServiceImpl(resolve()) }
        provide<FavouritesService> { FavouritesServiceImpl(resolve()) }
        provide<JamService> { JamServiceImpl(resolve()) }
        provide<PostService> { PostServiceImpl(resolve()) }
        provide<AnalyticsService> { AnalyticsServiceImpl(resolve(), resolve()) }

        provide<DiscordBot> { DiscordBot(resolve(), resolve(), resolve()) }
    }
}
