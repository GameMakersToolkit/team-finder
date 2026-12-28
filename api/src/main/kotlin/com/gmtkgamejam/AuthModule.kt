package com.gmtkgamejam

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import com.gmtkgamejam.services.AuthService
import com.gmtkgamejam.services.JamService
import io.ktor.client.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.plugins.di.*
import java.net.URLEncoder

private const val STATE_JAM_DELIMITER = ".jamId."
private val JAM_ID_REGEX = Regex("^[a-zA-Z0-9-]{1,64}$")

fun appendJamIdToOAuthState(state: String?, jamId: String?): String? {
    if (state.isNullOrBlank() || jamId.isNullOrBlank()) return null
    if (!JAM_ID_REGEX.matches(jamId)) return null

    return "$state$STATE_JAM_DELIMITER$jamId"
}

fun extractJamIdFromOAuthState(state: String?): String? {
    if (state.isNullOrBlank()) return null
    val delimiterIndex = state.lastIndexOf(STATE_JAM_DELIMITER)
    if (delimiterIndex == -1) return null

    val jamId = state.substring(delimiterIndex + STATE_JAM_DELIMITER.length)
    return if (JAM_ID_REGEX.matches(jamId)) jamId else null
}

@Suppress("unused")
fun Application.authModule() {
    val config: Config by dependencies
    val authService: AuthService by dependencies
    val jamService: JamService by dependencies
    val httpClient: HttpClient by dependencies

    install(Authentication) {
        oauth("auth-oauth-discord") {
            urlProvider = { config.getString("api.host") + "/callback" }
            providerLookup = {
                val queryParams = this.request.queryParameters
                val jamId = this.parameters["jamId"]

                // If the auth fails and redirects back to the API, we need to exit out back to the UI
                // Otherwise we'll infinitely loop against Discord
                val authAlreadyFailed = queryParams.contains("error")
                if (authAlreadyFailed) {
                    val uiHost = config.getString("ui.host")
                    val error = queryParams["error"]
                    val description = URLEncoder.encode(queryParams["error_description"], "UTF-8")

                    // Grim-but-functional way to kick the user back to the UI instead of getting stuck in a loop
                    OAuthServerSettings.OAuth2ServerSettings(
                        name = "authorisation-failure",
                        authorizeUrl = "$uiHost/?error=$error&error_description=$description",
                        accessTokenUrl = "",
                        clientId = "",
                        clientSecret = "",
                    )
                } else {
                    OAuthServerSettings.OAuth2ServerSettings(
                        name = "discord",
                        authorizeUrl = "https://discord.com/api/oauth2/authorize",
                        accessTokenUrl = "https://discord.com/api/oauth2/token",
                        requestMethod = HttpMethod.Post,
                        clientId = config.getString("secrets.discord.client.id"),
                        clientSecret = config.getString("secrets.discord.client.secret"),
                        defaultScopes = listOf("identify", "guilds.members.read"),
                        authorizeUrlInterceptor = {
                            appendJamIdToOAuthState(this.parameters["state"], jamId)
                                ?.let { this.parameters["state"] = it }
                        }
                    )
                }
            }
            client = httpClient
        }
        jwt("auth-jwt") {
            verifier(buildJWTVerifier(config))
            validate {
                val id = it.payload.getClaim("id").asString()
                val tokenSet = authService.getTokenSet(id)

                // We deliberately aren't checking `expiry` here (which is for the Discord access token only),
                // just that the auth record exists; storage TTL removes auth records after seven days.
                return@validate if (tokenSet != null) JWTPrincipal(it.payload) else null
            }
        }
        jwt("auth-jwt-admin") {
            verifier(buildJWTVerifier(config))
            validate {
                val id = it.payload.getClaim("id").asString()
                val tokenSet = authService.getTokenSet(id)

                val jamId = it.payload.getClaim("jamId").asString()
                val pathJamId = parameters["jamId"]
                if (pathJamId != null && pathJamId != jamId) {
                    return@validate null
                }

                val jam = jamService.getJam(jamId)
                val adminDiscordIds = jam?.adminIds

                if (tokenSet == null || adminDiscordIds == null) {
                    return@validate null
                }

                return@validate if (adminDiscordIds.contains(tokenSet.discordId)) JWTPrincipal(it.payload) else null
            }
        }
    }
}

fun buildJWTVerifier(config: Config): JWTVerifier {
    val secret = config.getString("jwt.secret")
    val issuer = config.getString("jwt.issuer")
    val audience = config.getString("jwt.audience")

    return JWT
        .require(Algorithm.HMAC256(secret))
        .withAudience(audience)
        .withIssuer(issuer)
        .build()
}
