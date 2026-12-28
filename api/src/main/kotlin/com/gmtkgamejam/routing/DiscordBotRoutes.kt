package com.gmtkgamejam.routing

import com.gmtkgamejam.Config
import com.gmtkgamejam.bot.DiscordBot
import com.gmtkgamejam.models.bot.dtos.BotDmDto
import com.gmtkgamejam.respondData
import com.gmtkgamejam.respondJSON
import com.gmtkgamejam.services.AuthService
import com.gmtkgamejam.toJsonElement
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.di.*
import io.ktor.server.request.*
import io.ktor.server.routing.*
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

fun Application.configureDiscordBotRouting() {

    val config: Config by dependencies
    val logger: Logger = LoggerFactory.getLogger(javaClass)

    val authService: AuthService by dependencies
    val bot: DiscordBot by dependencies

    // Keyed by "$jamId:$userId" and "$jamId:($senderId, $recipientId)" so monitoring stays jam-scoped
    val userIdMessageTimes = ConcurrentHashMap<String, LocalDateTime>()
    val userIdPerUserMessageTimes = ConcurrentHashMap<String, LocalDateTime>()
    val senderLocks = ConcurrentHashMap<String, Any>()

    // User A needs to wait X seconds between messaging User B and User C
    val userRateLimitTimeOutInSeconds = config.getString("bot.userRateLimit").toLong()

    // User A can't ping User B more than once per X seconds
    val perUserTimeoutInSeconds = config.getString("bot.perRecipientRateLimit").toLong()

    routing {
        authenticate("auth-jwt") {
            route("/{jamId}/bot") {
                post("/dm") {
                    val jamId = call.parameters["jamId"]
                        ?: return@post call.respondJSON("Missing jamId", HttpStatusCode.BadRequest, "missing_jam_id")
                    val data = call.receive<BotDmDto>()

                    val tokenSet = authService.getTokenSet(call) ?: return@post call.respondJSON(
                        "Your request couldn't be authorised",
                        status = HttpStatusCode.Unauthorized
                    )

                    val senderId = tokenSet.discordId
                    val recipientId = data.recipientId
                    val senderKey = "$jamId:$senderId"
                    val pairKey = "$jamId:${Pair(senderId, recipientId)}"
                    val sendTime = LocalDateTime.now()

                    val senderLock = senderLocks.computeIfAbsent(senderKey) { Any() }
                    var previousSenderTime: LocalDateTime? = null
                    var previousPairTime: LocalDateTime? = null
                    val rateLimitError: String? = synchronized(senderLock) {
                        val lastPairTime = userIdPerUserMessageTimes[pairKey]
                        if (lastPairTime != null && !sendTime.isAfter(lastPairTime.plusSeconds(perUserTimeoutInSeconds))) {
                            return@synchronized "You can't message a single user again so quickly"
                        }
                        val lastSenderTime = userIdMessageTimes[senderKey]
                        if (lastSenderTime != null && !sendTime.isAfter(lastSenderTime.plusSeconds(userRateLimitTimeOutInSeconds))) {
                            return@synchronized "You are sending too many messages - please wait a few minutes and try again"
                        }
                        previousSenderTime = lastSenderTime
                        previousPairTime = lastPairTime
                        userIdMessageTimes[senderKey] = sendTime
                        userIdPerUserMessageTimes[pairKey] = sendTime
                        null
                    }

                    if (rateLimitError != null) {
                        return@post call.respondJSON(rateLimitError, status = HttpStatusCode.TooManyRequests)
                    }

                    try {
                        bot.createContactUserPingMessage(jamId, recipientId, senderId)
                        logger.info("Sender [$senderId] pinged recipient [$recipientId] at [$sendTime]")
                        return@post call.respondData(
                            mapOf("message" to "Sender [$senderId] has pinged Recipient [$recipientId] at [$sendTime]"),
                            status = HttpStatusCode.OK,
                        )
                    } catch (ex: Exception) {
                        // Roll back reserved cooldown slot if sending failed
                        synchronized(senderLock) {
                            if (userIdMessageTimes[senderKey] == sendTime) {
                                val prev = previousSenderTime
                                if (prev != null) userIdMessageTimes[senderKey] = prev
                                else userIdMessageTimes.remove(senderKey)
                            }
                            if (userIdPerUserMessageTimes[pairKey] == sendTime) {
                                val prev = previousPairTime
                                if (prev != null) userIdPerUserMessageTimes[pairKey] = prev
                                else userIdPerUserMessageTimes.remove(pairKey)
                            }
                        }
                        logger.error("Could not create ping message: $ex")
                        return@post call.respondJSON(
                            "This message could not be sent, please inform the Team Finder Support group in Discord",
                            status = HttpStatusCode.NotAcceptable
                        )
                    }
                }
            }
        }

        // Separate authenticate block so auth-jwt never satisfies auth-jwt-admin via FirstSuccessful
        authenticate("auth-jwt-admin") {
            get("/{jamId}/bot/_monitoring") {
                val jamId = call.parameters["jamId"]
                    ?: return@get call.respondJSON("Missing jamId", HttpStatusCode.BadRequest, "missing_jam_id")
                val prefix = "$jamId:"
                val data = mapOf(
                    "userTimeout" to userRateLimitTimeOutInSeconds,
                    "perRecipientTimeout" to perUserTimeoutInSeconds,
                    "userIdMessageTimes" to userIdMessageTimes
                        .filterKeys { it.startsWith(prefix) }
                        .mapKeys { it.key.removePrefix(prefix) },
                    "userIdPerUserMessageTimes" to userIdPerUserMessageTimes
                        .filterKeys { it.startsWith(prefix) }
                        .mapKeys { it.key.removePrefix(prefix) },
                )

                return@get call.respondData(data.toJsonElement())
            }
        }
    }
}
