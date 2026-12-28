package com.gmtkgamejam

import com.gmtkgamejam.routing.*
import com.gmtkgamejam.services.AuthService
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.plugins.di.*
import kotlinx.serialization.json.Json
import java.net.URI

fun main(args: Array<String>): Unit = io.ktor.server.netty.EngineMain.main(args)

@Suppress("unused")
suspend fun Application.appModule() {
    val authService: AuthService by dependencies
    authService.initialize()

    configureHealthcheckRouting()
    configureRequestHandling()
    configureErrorHandling()
    configureUserInfoRouting()
    configureAuthRouting()
    configureAdminRouting()
    configureJamRouting()
    configurePostRouting()
    configureFavouritesRouting()
    configureDiscordBotRouting()
}

fun Application.configureRequestHandling() {
    val config: Config by dependencies

    install(ContentNegotiation) {
        json(Json {
            prettyPrint = true
            isLenient = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        })
    }

    install(CORS) {
        val configuredOrigins = config.getList("cors.allowedOrigins")
            .map(String::trim)
            .filter(String::isNotBlank)

        configuredOrigins.forEach { origin ->
            val uri = URI(origin)
            val scheme = uri.scheme?.lowercase() ?: return@forEach
            val host = uri.authority ?: return@forEach

            allowHost(host, schemes = listOf(scheme))
        }

        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Head)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Patch)
        allowMethod(HttpMethod.Delete)

        allowHeader(HttpHeaders.XForwardedProto)
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        allowCredentials = true
    }
}
