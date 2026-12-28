package com.gmtkgamejam.routing

import com.gmtkgamejam.Config
import com.gmtkgamejam.bot.DiscordBot
import com.gmtkgamejam.discord.getUserInfoAsync
import com.gmtkgamejam.discord.refreshTokenAsync
import com.gmtkgamejam.models.auth.UserInfo
import com.gmtkgamejam.respondData
import com.gmtkgamejam.respondJSON
import com.gmtkgamejam.services.AnalyticsService
import com.gmtkgamejam.services.AuthService
import com.gmtkgamejam.services.JamService
import io.ktor.client.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.plugins.di.*
import io.ktor.server.routing.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

private const val USER_INFO_CACHE_TTL_SECONDS = 300L

fun Application.configureUserInfoRouting() {

    val config: Config by dependencies
    val analyticsService: AnalyticsService by dependencies
    val jamService: JamService by dependencies
    val service: AuthService by dependencies
    val bot: DiscordBot by dependencies
    val httpClient: HttpClient by dependencies

    // Keyed by (jamId, discordId) with fixed expiry so per-jam permissions never bleed across jams or live forever
    val shortLiveCache = ConcurrentHashMap<Pair<String, String>, Pair<Instant, UserInfo>>()
    val refreshLocks = ConcurrentHashMap<String, Mutex>()
    val lastPruneEpochSecond = AtomicLong(0L)

    routing {
        authenticate("auth-jwt") { // These routes go through the authentication middleware defined in AuthModule.kt
            get("/hello") {
                val principal = call.principal<JWTPrincipal>()
                val id = principal?.payload?.getClaim("id")?.asString()
                val expiresAt = principal?.expiresAt?.time?.minus(System.currentTimeMillis())

                call.respondData(mapOf("message" to "Hello, id: $id and expires at: $expiresAt"))
            }

            get("/{jamId}/userinfo") {
                val jamId = call.parameters["jamId"]
                    ?: return@get call.respondJSON("Missing jamId", HttpStatusCode.BadRequest, "missing_jam_id")
                val jam = jamService.getJam(jamId)
                    ?: return@get call.respondJSON("Jam not found", HttpStatusCode.NotFound, "jam_not_found")

                val now = Instant.now()
                val principal = call.principal<JWTPrincipal>()
                val id = principal?.payload?.getClaim("id")?.asString()
                    ?: return@get call.respondJSON("Invalid token", HttpStatusCode.Unauthorized, "invalid_token")

                service.getTokenSet(id)?.let { initialTokenSet ->
                    val cacheKey = jam.jamId to initialTokenSet.discordId
                    val cachedEntry = shortLiveCache[cacheKey]
                    if (cachedEntry != null) {
                        val (cacheSetTime, cachedUserInfo) = cachedEntry
                        if (now.isBefore(cacheSetTime.plusSeconds(USER_INFO_CACHE_TTL_SECONDS))) {
                            return@get call.respondData(cachedUserInfo)
                        } else {
                            shortLiveCache.remove(cacheKey, cachedEntry)
                        }
                    }

                    val lastPrune = lastPruneEpochSecond.get()
                    if (shortLiveCache.size > 500 && now.epochSecond - lastPrune >= USER_INFO_CACHE_TTL_SECONDS && lastPruneEpochSecond.compareAndSet(lastPrune, now.epochSecond)) {
                        val cutoff = now.minusSeconds(USER_INFO_CACHE_TTL_SECONDS)
                        shortLiveCache.entries.removeIf { it.value.first.isBefore(cutoff) }
                    }

                    // Serialize Discord token refresh per session so concurrent requests don't consume the same refresh token twice
                    val accessToken = if (initialTokenSet.expiry <= Date(System.currentTimeMillis())) {
                        val lock = refreshLocks.computeIfAbsent(initialTokenSet.id) { Mutex() }
                        lock.withLock {
                            val latest = service.getTokenSet(initialTokenSet.id) ?: initialTokenSet
                            if (latest.expiry <= Date(System.currentTimeMillis())) {
                                val refreshedTokenSet = refreshTokenAsync(
                                    httpClient,
                                    config.getString("secrets.discord.client.id"),
                                    config.getString("secrets.discord.client.secret"),
                                    latest.refreshToken.toString()
                                )
                                latest.refresh(refreshedTokenSet)
                                service.updateTokenSet(latest)
                                refreshedTokenSet.access_token
                            } else {
                                latest.accessToken
                            }
                        }
                    } else {
                        initialTokenSet.accessToken
                    }

                    val user = getUserInfoAsync(httpClient, accessToken)

                    launch {
                        analyticsService.trackLogin(jamId)
                    }

                    val displayName = bot.getDisplayNameForUser(jam.jamId, user.id)
                    val hasPermissions = bot.doesUserHaveValidPermissions(user.id)
                    val isUserInGuild = bot.isUserInGuild(jam.jamId, user.id)
                    val isAdmin = jam.adminIds.contains(user.id)

                    val userInfo = UserInfo(user, displayName, isUserInGuild, hasPermissions, isAdmin)
                    shortLiveCache[cacheKey] = Instant.now() to userInfo
                    return@get call.respondData(userInfo)
                }

                call.respondJSON("Couldn't load token set from DB", status = HttpStatusCode.NotFound, code = "token_set_not_found")
            }
        }
    }
}
