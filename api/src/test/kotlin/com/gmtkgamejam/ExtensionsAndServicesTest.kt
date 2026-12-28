package com.gmtkgamejam

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.gmtkgamejam.errors.*
import com.gmtkgamejam.models.auth.AuthTokenSet
import com.gmtkgamejam.models.auth.DiscordRefreshTokenResponse
import com.gmtkgamejam.models.posts.Availability
import com.gmtkgamejam.models.posts.PostItem
import com.gmtkgamejam.models.posts.Skills
import com.gmtkgamejam.repositories.AnalyticsRepository
import com.gmtkgamejam.services.AnalyticsServiceImpl
import com.gmtkgamejam.services.AuthServiceImpl
import com.gmtkgamejam.services.AuthTokenEncryptionService
import com.gmtkgamejam.services.PostService
import com.mongodb.kotlin.client.coroutine.MongoClient
import dev.siri.uploadthing.dto.responses.UploadThingFileResponse
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.config.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.request.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import io.mockk.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Test
import java.time.LocalDateTime
import java.util.Base64
import java.util.Date
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExtensionsAndServicesTest {

    @Test
    fun `toJsonElement converts nested lists, maps, primitives, enums, dates, and rejects unknown types`() {
        val now = LocalDateTime.of(2026, 7, 1, 12, 30, 0)
        val map = mapOf(
            "str" to "hello",
            "num" to 42,
            "bool" to true,
            "nil" to null,
            "enum" to Skills.CODE,
            "date" to now,
            "list" to listOf("a", 1, false, null, Skills.MUSIC, mapOf("k" to "v")),
            "nested" to mapOf("x" to 2),
        )

        val element = map.toJsonElement().jsonObject
        assertEquals("hello", element["str"]?.jsonPrimitive?.content)
        assertEquals(42, element["num"]?.jsonPrimitive?.int)
        assertEquals(true, element["bool"]?.jsonPrimitive?.boolean)
        assertEquals(JsonNull, element["nil"])
        assertEquals("Code", element["enum"]?.jsonPrimitive?.content)
        assertEquals(now.toString(), element["date"]?.jsonPrimitive?.content)
        assertEquals(6, element["list"]?.jsonArray?.size)
        assertEquals(2, element["nested"]?.jsonObject?.get("x")?.jsonPrimitive?.int)

        assertFailsWith<IllegalStateException> {
            listOf(Any()).toJsonElement()
        }
        assertFailsWith<IllegalStateException> {
            mapOf("bad" to Any()).toJsonElement()
        }
    }

    @Test
    fun `enumFromStringSafe matches case-insensitively and returns null for unknown values`() {
        assertEquals(Skills.ART_2D, enumFromStringSafe<Skills>("art_2d"))
        assertEquals(Availability.FULL_TIME, enumFromStringSafe<Availability>("FULL_TIME"))
        assertNull(enumFromStringSafe<Skills>("DOES_NOT_EXIST"))
    }

    @Test
    fun `getImageUrlOrDefault returns uploadthing url or default host url`() {
        assertEquals("https://findyourjam.team/favicon.webp", (null as UploadThingFileResponse?).getImageUrlOrDefault("favicon.webp"))
        val fileResp = mockk<UploadThingFileResponse> {
            every { key } returns "abc123"
        }
        assertEquals("https://faks48l4an.ufs.sh/f/abc123", fileResp.getImageUrlOrDefault("favicon.webp"))
    }

    @Test
    fun `AuthTokenSet refresh converts expires_in seconds to milliseconds`() {
        val before = System.currentTimeMillis()
        val tokenSet = AuthTokenSet("id", "jam", "discord", "old", "Bearer", Date(before), "old-ref")
        tokenSet.refresh(
            DiscordRefreshTokenResponse(
                access_token = "new-access",
                token_type = "Bearer",
                expires_in = 3600L,
                refresh_token = "new-ref",
                scope = "identify",
            )
        )
        assertEquals("new-access", tokenSet.accessToken)
        assertEquals("new-ref", tokenSet.refreshToken)
        val deltaMs = tokenSet.expiry.time - before
        assertTrue(deltaMs >= 3_599_000L && deltaMs <= 3_605_000L, "Expected ~3600s in ms, got $deltaMs")
    }

    @Test
    fun `AnalyticsServiceImpl delegates all tracking methods`() = runBlocking {
        val repo = mockk<AnalyticsRepository>(relaxed = true)
        val postService = mockk<PostService>(relaxed = true)
        val service = AnalyticsServiceImpl(repo, postService)
        val post = mockk<PostItem>()

        service.trackQueryView(post)
        service.trackFullPageView(post)
        service.trackQuery("jam-1", mapOf("description" to listOf("godot")))
        service.trackLogin("jam-1")
        service.trackHomepageView("jam-1", "viewer-1")
        service.trackPostMutation("jam-1", "created")

        coVerify(exactly = 1) { postService.addQueryView(post) }
        coVerify(exactly = 1) { postService.addFullPageView(post) }
        coVerify(exactly = 1) { repo.trackQuery("jam-1", any()) }
        coVerify(exactly = 1) { repo.trackLogin("jam-1") }
        coVerify(exactly = 1) { repo.trackHomepageView("jam-1", "viewer-1") }
        coVerify(exactly = 1) { repo.trackPostMutation("jam-1", "created") }
    }

    @Test
    fun `error handling maps all ApiException subclasses to expected status codes`() = testApplication {
        application {
            install(ContentNegotiation) { json(Json { prettyPrint = false }) }
            configureErrorHandling()
            routing {
                get("/unauth") { throw UnauthorizedException("No token") }
                get("/forbid") { throw ForbiddenException("No access") }
                get("/missing") { throw NotFoundException("Gone") }
                get("/banned") { throw BannedUserException("u-1") }
            }
        }

        assertEquals(HttpStatusCode.Unauthorized, client.get("/unauth").status)
        assertEquals(HttpStatusCode.Forbidden, client.get("/forbid").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/missing").status)
        val banned = client.get("/banned")
        assertEquals(HttpStatusCode.Forbidden, banned.status)
        assertTrue(banned.bodyAsText().contains("banned_user"))
    }

    @Test
    fun `AuthServiceImpl getTokenSet(call) rejects forged JWTs and malformed Authorization headers`() = runBlocking {
        val keyBase64 = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 3).toByte() })
        val config = Config(
            MapApplicationConfig(
                "secrets.auth.encryptionKeyBase64" to keyBase64,
                "jwt.secret" to "real-secret",
                "jwt.issuer" to "http://0.0.0.0:8080/",
                "jwt.audience" to "http://0.0.0.0:8080/hello",
            )
        )
        val mongo = mockk<MongoClient>(relaxed = true)
        val authService = AuthServiceImpl(mongo, AuthTokenEncryptionService(config), config)

        val forgedJwt = JWT.create()
            .withIssuer("http://0.0.0.0:8080/")
            .withAudience("http://0.0.0.0:8080/hello")
            .withClaim("id", "victim-session")
            .sign(Algorithm.HMAC256("wrong-secret"))

        for (badHeader in listOf(null, "", "Bear", "Basic abc", "Bearer ", "Bearer $forgedJwt")) {
            val call = mockk<ApplicationCall>(relaxed = true)
            every { call.request.headers["Authorization"] } returns badHeader
            every { call.attributes.getOrNull<Any>(any()) } returns null
            assertNull(authService.getTokenSet(call), "Expected null for Authorization header: $badHeader")
        }
    }
}
