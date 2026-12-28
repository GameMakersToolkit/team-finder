package com.gmtkgamejam.routing

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.gmtkgamejam.Config
import com.gmtkgamejam.appModule
import com.gmtkgamejam.authModule
import com.gmtkgamejam.bot.DiscordBot
import com.gmtkgamejam.models.admin.BannedUser
import com.gmtkgamejam.models.auth.AuthTokenSet
import com.gmtkgamejam.models.auth.DiscordRefreshTokenResponse
import com.gmtkgamejam.models.auth.DiscordUserInfo
import com.gmtkgamejam.discord.getUserInfoAsync
import com.gmtkgamejam.discord.refreshTokenAsync
import com.gmtkgamejam.models.jams.AdminInfo
import com.gmtkgamejam.models.jams.Jam
import com.gmtkgamejam.models.jams.JamStatus
import com.gmtkgamejam.models.posts.Availability
import com.gmtkgamejam.models.posts.FavouritesList
import com.gmtkgamejam.models.posts.PostItem
import com.gmtkgamejam.models.posts.Skills
import com.gmtkgamejam.models.posts.Tools
import com.gmtkgamejam.services.*
import com.mongodb.kotlin.client.coroutine.MongoClient
import com.mongodb.kotlin.client.coroutine.MongoDatabase
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.config.*
import io.ktor.server.plugins.di.*
import io.ktor.server.testing.*
import io.mockk.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.bson.Document
import org.junit.Test
import java.util.Base64
import java.util.Date
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RouteIntegrationTest {
    private val jwtSecret = "test-secret-key"
    private val jwtIssuer = "http://0.0.0.0:8080/"
    private val jwtAudience = "http://0.0.0.0:8080/hello"

    private fun testAppConfig(uploadthingKey: String = ""): MapApplicationConfig {
        val keyBase64 = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 1).toByte() })
        return MapApplicationConfig(
            "jwt.secret" to jwtSecret,
            "jwt.issuer" to jwtIssuer,
            "jwt.audience" to jwtAudience,
            "jwt.sessionLifespanMs" to "86400000",
            "cors.allowedOrigins" to "http://localhost:3000",
            "rateLimit.postMutationsPerMinute" to "3",
            "secrets.discord.client.id" to "client-id",
            "secrets.discord.client.secret" to "client-secret",
            "secrets.database.url" to "mongodb://localhost:27017",
            "secrets.auth.encryptionKeyBase64" to keyBase64,
            "api.host" to "http://localhost:8080",
            "ui.host" to "http://localhost:3000",
            "bot.pingChannel" to "jam-team-notifs",
            "bot.token" to "invalid-token",
            "bot.userRateLimit" to "20",
            "bot.perRecipientRateLimit" to "3600",
            "uploadthingKey" to uploadthingKey,
        )
    }

    private fun signJwt(sessionId: String, jamId: String): String =
        JWT.create()
            .withAudience(jwtAudience)
            .withIssuer(jwtIssuer)
            .withClaim("id", sessionId)
            .withClaim("jamId", jamId)
            .withExpiresAt(Date(System.currentTimeMillis() + 3_600_000))
            .sign(Algorithm.HMAC256(jwtSecret))

    private fun samplePost(
        id: String = "post-1",
        jamId: String = "example-jam",
        authorId: String = "user-1",
        deletedAt: String? = null,
    ) = PostItem(
        id = id,
        jamId = jamId,
        author = "Alice",
        authorId = authorId,
        portfolioLinks = setOf("https://github.com/alice"),
        description = "Looking for a pixel artist",
        size = 2,
        skillsPossessed = setOf(Skills.CODE),
        skillsSought = setOf(Skills.ART_2D),
        preferredTools = setOf(Tools.GODOT),
        availability = Availability.FULL_TIME,
        timezoneOffsets = setOf(0, 1),
        languages = setOf("en"),
        queryCount = 0,
        fullPageViewCount = 0,
        reportCount = 0,
        unableToContactCount = 0,
        createdAt = "2026-01-01 00:00:00",
        updatedAt = "2026-01-01 00:00:00",
        deletedAt = deletedAt,
    )

    private fun sampleJam(jamId: String = "example-jam", adminIds: List<String> = listOf("admin-1")) = Jam(
        jamId = jamId,
        name = "Example Jam",
        status = JamStatus.VISIBLE,
        start = 1_000L,
        end = 9_999_999_999_999L,
        styles = mapOf("--theme-primary" to "#4A90E2"),
        adminIds = adminIds,
        guildId = "guild-1",
        channelId = "chan-1",
        guildInviteLink = "https://discord.gg/example",
        discordEnabled = true,
        deletedAt = null,
    )

    private data class TestMocks(
        val mongoClient: MongoClient = mockk(relaxed = true),
        val httpClient: HttpClient = mockk(relaxed = true),
        val authService: AuthService = mockk(relaxed = true),
        val postService: PostService = mockk(relaxed = true),
        val favouritesService: FavouritesService = mockk(relaxed = true),
        val analyticsService: AnalyticsService = mockk(relaxed = true),
        val adminService: AdminService = mockk(relaxed = true),
        val jamService: JamService = mockk(relaxed = true),
        val discordBot: DiscordBot = mockk(relaxed = true),
    )

    private fun withTestApp(
        mocks: TestMocks = TestMocks(),
        uploadthingKey: String = "",
        block: suspend ApplicationTestBuilder.(TestMocks) -> Unit,
    ) = testApplication {
        val appConfig = testAppConfig(uploadthingKey)
        environment {
            config = appConfig
        }
        application {
            dependencies {
                provide<Config> { Config(appConfig) }
                provide<HttpClient> { mocks.httpClient }
                provide<MongoClient> { mocks.mongoClient }
                provide<AuthService> { mocks.authService }
                provide<PostService> { mocks.postService }
                provide<FavouritesService> { mocks.favouritesService }
                provide<AnalyticsService> { mocks.analyticsService }
                provide<AdminService> { mocks.adminService }
                provide<JamService> { mocks.jamService }
                provide<DiscordBot> { mocks.discordBot }
            }
            authModule()
            appModule()
        }
        block(mocks)
    }

    @Test
    fun `healthcheck endpoints report live, up, and down states`() {
        val mocks = TestMocks()
        val db = mockk<MongoDatabase>()
        every { mocks.mongoClient.getDatabase("team-finder") } returns db
        coEvery { db.runCommand(any<Document>()) } returns Document("ok", 1.0)

        withTestApp(mocks) {
            val live = client.get("/health/live")
            assertEquals(HttpStatusCode.OK, live.status)
            assertTrue(live.bodyAsText().contains("alive"))

            val health = client.get("/health")
            assertEquals(HttpStatusCode.OK, health.status)
            assertTrue(health.bodyAsText().contains("\"UP\""))

            val ready = client.get("/health/ready")
            assertEquals(HttpStatusCode.OK, ready.status)
            assertTrue(ready.bodyAsText().contains("ready"))

            coEvery { db.runCommand(any<Document>()) } throws RuntimeException("db offline")
            val down = client.get("/health")
            assertEquals(HttpStatusCode.ServiceUnavailable, down.status)
            assertTrue(down.bodyAsText().contains("\"DOWN\""))

            val notReady = client.get("/health/ready")
            assertEquals(HttpStatusCode.ServiceUnavailable, notReady.status)
            assertTrue(notReady.bodyAsText().contains("not_ready"))
        }
    }

    @Test
    fun `GET posts handles valid and malformed query params and resets stale isFavourite for guests`() {
        val mocks = TestMocks()
        val post = samplePost().apply { isFavourite = true }
        val tokenSet = AuthTokenSet("sess-1", "example-jam", "user-1", "acc", "Bearer", Date(System.currentTimeMillis() + 60_000), "ref")

        coEvery { mocks.postService.getPosts(any(), any(), 1) } returns listOf(post)
        coEvery { mocks.postService.getPostCount(any()) } returns 1
        coEvery { mocks.authService.getTokenSet(any<ApplicationCall>()) } returns null

        withTestApp(mocks) {
            // Anonymous caller must never inherit stale isFavourite = true, and bad page/sortBy/enum/timezone must not 500
            val guestRes = client.get("/posts?jamId=example-jam&page=abc&sortBy=nonExistent&skillsPossessed=INVALID&availability=BOGUS&timezoneStart=-999999&timezoneEnd=999999")
            assertEquals(HttpStatusCode.OK, guestRes.status)
            val guestJson = Json.parseToJsonElement(guestRes.bodyAsText()).jsonObject["data"]!!.jsonObject
            val firstPost = guestJson["posts"]!!.jsonArray[0].jsonObject
            // Verify zero/default wire fields are ALWAYS encoded for UI compatibility
            assertEquals("false", firstPost["isFavourite"]!!.jsonPrimitive.content)
            assertEquals("0", firstPost["unableToContactCount"]!!.jsonPrimitive.content)
            assertEquals("0", firstPost["reportCount"]!!.jsonPrimitive.content)
            assertTrue(firstPost.containsKey("portfolioLinks"))
            assertTrue(firstPost.containsKey("timezoneOffsets"))

            // Authenticated caller gets favourite flag set
            coEvery { mocks.authService.getTokenSet("sess-1") } returns tokenSet
            coEvery { mocks.authService.getTokenSet(any<ApplicationCall>()) } returns tokenSet
            coEvery { mocks.favouritesService.getFavouritesByUserId("user-1") } returns FavouritesList("user-1", mutableListOf("post-1"))

            val authRes = client.get("/posts?jamId=example-jam&page=-5&skillsPossessed=CODE&sortBy=size&sortDir=asc")
            assertEquals(HttpStatusCode.OK, authRes.status)
            val authJson = Json.parseToJsonElement(authRes.bodyAsText()).jsonObject["data"]!!.jsonObject
            assertEquals("true", authJson["posts"]!!.jsonArray[0].jsonObject["isFavourite"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun `GET post by id handles found, missing, soft-deleted, and wrong-jam cleanly`() {
        val mocks = TestMocks()
        val activePost = samplePost(id = "post-1", jamId = "example-jam")
        val deletedPost = samplePost(id = "post-deleted", jamId = "example-jam", deletedAt = "2026-01-02 00:00:00")
        coEvery { mocks.postService.getPost("post-1", "example-jam") } returns activePost
        coEvery { mocks.postService.getPost("post-1", "other-jam") } returns null
        coEvery { mocks.postService.getPost("post-deleted", "example-jam") } returns deletedPost
        coEvery { mocks.postService.getPost("missing", "example-jam") } returns null
        coEvery { mocks.authService.getTokenSet(any<ApplicationCall>()) } returns null

        withTestApp(mocks) {
            val found = client.get("/posts/post-1?jamId=example-jam")
            assertEquals(HttpStatusCode.OK, found.status)
            assertTrue(found.bodyAsText().contains("Alice"))

            assertEquals(HttpStatusCode.NotFound, client.get("/posts/missing?jamId=example-jam").status)
            assertEquals(HttpStatusCode.NotFound, client.get("/posts/post-deleted?jamId=example-jam").status)
            assertEquals(HttpStatusCode.NotFound, client.get("/posts/post-1?jamId=other-jam").status)
        }
    }

    @Test
    fun `POST posts creates and returns serialized PostItem, rejects duplicates, and supports mine CRUD and rate limiting`() {
        val mocks = TestMocks()
        val tokenSet = AuthTokenSet("sess-1", "example-jam", "user-1", "acc", "Bearer", Date(System.currentTimeMillis() + 60_000), "ref")
        val jwt = signJwt("sess-1", "example-jam")
        val post = samplePost()
        val reportedPost = samplePost().apply { reportCount = 1 }

        coEvery { mocks.authService.getTokenSet("sess-1") } returns tokenSet
        coEvery { mocks.authService.getTokenSet(any<ApplicationCall>()) } returns tokenSet
        coEvery { mocks.postService.getPostByAuthorId("user-1", "example-jam", any()) } returnsMany listOf(null, post, post, post)
        every { mocks.postService.createPostFromDto(any(), "user-1") } returns post
        every { mocks.postService.applyUpdate(post, any()) } returns post
        coEvery { mocks.postService.incrementReportCount("post-1") } returns reportedPost

        val validPayload = """{"jamId":"example-jam","author":"Alice","authorId":"ignored","portfolioLinks":["https://github.com/alice"],"description":"Looking for a pixel artist","size":2,"skillsPossessed":["CODE"],"skillsSought":["ART_2D"],"preferredTools":["GODOT"],"availability":"FULL_TIME","timezoneOffsets":[0],"languages":["en"]}"""

        withTestApp(mocks) {
            // Invalid create returns 400 validation_error (doesn't consume rate limit)
            val invalidCreate = client.post("/posts") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
                contentType(ContentType.Application.Json)
                setBody("""{"jamId":"bad/id","author":"","authorId":"","portfolioLinks":[],"description":"","size":0,"skillsPossessed":[],"skillsSought":[],"preferredTools":[],"availability":"FULL_TIME","timezoneOffsets":[99],"languages":[]}""")
            }
            assertEquals(HttpStatusCode.BadRequest, invalidCreate.status)
            assertTrue(invalidCreate.bodyAsText().contains("validation_error"))

            // Valid create returns 201 with actual PostItem JSON (slot 1/3)
            val created = client.post("/posts") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
                contentType(ContentType.Application.Json)
                setBody(validPayload)
            }
            assertEquals(HttpStatusCode.Created, created.status)
            assertTrue(created.bodyAsText().contains("\"id\": \"post-1\"") || created.bodyAsText().contains("\"id\":\"post-1\""))

            // Duplicate create returns 400 duplicate_post (slot 2/3)
            val duplicate = client.post("/posts") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
                contentType(ContentType.Application.Json)
                setBody(validPayload)
            }
            assertEquals(HttpStatusCode.BadRequest, duplicate.status)
            assertTrue(duplicate.bodyAsText().contains("duplicate_post"))

            // GET /posts/mine
            assertEquals(HttpStatusCode.BadRequest, client.get("/posts/mine") { header(HttpHeaders.Authorization, "Bearer $jwt") }.status)
            assertEquals(HttpStatusCode.OK, client.get("/posts/mine?jamId=example-jam") { header(HttpHeaders.Authorization, "Bearer $jwt") }.status)

            // POST /posts/report uses atomic increment (slot 3/3)
            val report = client.post("/posts/report") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
                contentType(ContentType.Application.Json)
                setBody("""{"id":"post-1"}""")
            }
            assertEquals(HttpStatusCode.OK, report.status)
            assertTrue(report.bodyAsText().contains("\"reportCount\": 1") || report.bodyAsText().contains("\"reportCount\":1"))

            // 4th mutation within 1 minute hits rate limit (configured to 3/min)
            val rateLimited = client.post("/posts/report-unable-to-contact") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
                contentType(ContentType.Application.Json)
                setBody("""{"id":"post-1"}""")
            }
            assertEquals(HttpStatusCode.TooManyRequests, rateLimited.status)
            assertTrue(rateLimited.bodyAsText().contains("rate_limit_exceeded"))
        }
    }

    @Test
    fun `PUT and DELETE posts mine work for authenticated owner`() {
        val mocks = TestMocks()
        val tokenSet = AuthTokenSet("sess-1", "example-jam", "user-1", "acc", "Bearer", Date(System.currentTimeMillis() + 60_000), "ref")
        val jwt = signJwt("sess-1", "example-jam")
        val post = samplePost()

        coEvery { mocks.authService.getTokenSet("sess-1") } returns tokenSet
        coEvery { mocks.authService.getTokenSet(any<ApplicationCall>()) } returns tokenSet
        coEvery { mocks.postService.getPostByAuthorId("user-1", "example-jam", any()) } returns post
        every { mocks.postService.applyUpdate(post, any()) } returns post

        withTestApp(mocks) {
            val update = client.put("/posts/mine?jamId=example-jam") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
                contentType(ContentType.Application.Json)
                setBody("""{"author":"Alice Updated","portfolioLinks":["https://github.com/alice"],"description":"New desc","size":3,"skillsPossessed":["CODE"],"skillsSought":["MUSIC"],"preferredTools":["GODOT"],"availability":"FULL_TIME","timezoneOffsets":[0],"languages":["en"]}""")
            }
            assertEquals(HttpStatusCode.OK, update.status)

            val deleteMissingJam = client.delete("/posts/mine") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
            }
            assertEquals(HttpStatusCode.BadRequest, deleteMissingJam.status)

            val deleteOk = client.delete("/posts/mine?jamId=example-jam") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
            }
            assertEquals(HttpStatusCode.OK, deleteOk.status)
            coVerify(exactly = 1) { mocks.postService.deletePost(post) }
        }
    }

    @Test
    fun `favourites POST, DELETE, and GET posts favourites work for authenticated user`() {
        val mocks = TestMocks()
        val tokenSet = AuthTokenSet("sess-1", "example-jam", "user-1", "acc", "Bearer", Date(System.currentTimeMillis() + 60_000), "ref")
        val jwt = signJwt("sess-1", "example-jam")
        val favs = FavouritesList("user-1", mutableListOf("post-1"))

        coEvery { mocks.authService.getTokenSet("sess-1") } returns tokenSet
        coEvery { mocks.authService.getTokenSet(any<ApplicationCall>()) } returns tokenSet
        coEvery { mocks.favouritesService.addPostAsFavourite("user-1", any()) } returns favs
        coEvery { mocks.favouritesService.getFavouritesByUserId("user-1") } returns favs
        coEvery { mocks.favouritesService.saveFavourites(any()) } answers { firstArg() }
        coEvery { mocks.postService.getPosts(any(), any(), 1) } returns listOf(samplePost())
        coEvery { mocks.postService.getPostCount(any()) } returns 1

        withTestApp(mocks) {
            val add = client.post("/favourites") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
                contentType(ContentType.Application.Json)
                setBody("""{"postId":"post-1"}""")
            }
            assertEquals(HttpStatusCode.OK, add.status)
            assertTrue(add.bodyAsText().contains("post-1"))

            val listFavs = client.get("/posts/favourites?jamId=example-jam") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
            }
            assertEquals(HttpStatusCode.OK, listFavs.status)
            assertTrue(listFavs.bodyAsText().contains("post-1"))

            val del = client.delete("/favourites") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
                contentType(ContentType.Application.Json)
                setBody("""{"postId":"post-1"}""")
            }
            assertEquals(HttpStatusCode.OK, del.status)

            // Empty favourites returns empty posts list
            coEvery { mocks.favouritesService.getFavouritesByUserId("user-1") } returns FavouritesList("user-1", mutableListOf())
            val emptyFavs = client.get("/posts/favourites?jamId=example-jam") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
            }
            assertEquals(HttpStatusCode.OK, emptyFavs.status)
            assertTrue(emptyFavs.bodyAsText().contains("\"posts\": []") || emptyFavs.bodyAsText().contains("\"posts\":[]"))
        }
    }

    @Test
    fun `admin routes enforce jam-scoped admin auth, server-derived banningAdminId, and post jam scoping`() {
        val mocks = TestMocks()
        val jam = sampleJam(jamId = "example-jam", adminIds = listOf("admin-1"))
        val otherJam = sampleJam(jamId = "other-jam", adminIds = listOf("other-admin"))
        val adminToken = AuthTokenSet("sess-admin", "example-jam", "admin-1", "acc", "Bearer", Date(System.currentTimeMillis() + 60_000), "ref")
        val userToken = AuthTokenSet("sess-user", "example-jam", "regular-1", "acc", "Bearer", Date(System.currentTimeMillis() + 60_000), "ref")
        val post = samplePost(id = "post-1", jamId = "example-jam").apply { reportCount = 3 }
        val otherJamPost = samplePost(id = "post-other", jamId = "other-jam")

        coEvery { mocks.authService.getTokenSet("sess-admin") } returns adminToken
        coEvery { mocks.authService.getTokenSet("sess-user") } returns userToken
        coEvery { mocks.authService.getTokenSet(any<ApplicationCall>()) } returns adminToken
        coEvery { mocks.jamService.getJam("example-jam") } returns jam
        coEvery { mocks.jamService.getJam("other-jam") } returns otherJam
        coEvery { mocks.jamService.softDeleteJam("example-jam") } returns jam.copy(deletedAt = "2026-01-01 00:00:00")
        coEvery { mocks.postService.getPosts(any(), any(), 1) } returns listOf(post)
        coEvery { mocks.postService.getPost("post-1", "example-jam") } returns post
        coEvery { mocks.postService.getPost("post-other", "example-jam") } returns otherJamPost
        coEvery { mocks.postService.clearReportCount("post-1", "example-jam") } returns post.copy(reportCount = 0)
        coEvery { mocks.postService.clearReportCount("post-other", "example-jam") } returns null

        val adminJwt = signJwt("sess-admin", "example-jam")
        val userJwt = signJwt("sess-user", "example-jam")

        withTestApp(mocks) {
            // Non-admin rejected
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.get("/example-jam/admin/reports") { header(HttpHeaders.Authorization, "Bearer $userJwt") }.status
            )

            // Cross-jam admin escalation rejected!
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.delete("/other-jam/admin/jam") { header(HttpHeaders.Authorization, "Bearer $adminJwt") }.status
            )
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.put("/jams/other-jam") {
                    header(HttpHeaders.Authorization, "Bearer $adminJwt")
                    contentType(ContentType.Application.Json)
                    setBody("""{"status":"HIDDEN"}""")
                }.status
            )

            // Bot status endpoints
            assertEquals(
                HttpStatusCode.OK,
                client.get("/example-jam/admin/bot") { header(HttpHeaders.Authorization, "Bearer $adminJwt") }.status
            )
            assertEquals(
                HttpStatusCode.OK,
                client.post("/example-jam/admin/bot") { header(HttpHeaders.Authorization, "Bearer $adminJwt") }.status
            )

            // Admin gets reports and clears report for own jam, but cannot clear/delete another jam's post
            val reportsRes = client.get("/example-jam/admin/reports") {
                header(HttpHeaders.Authorization, "Bearer $adminJwt")
            }
            assertEquals(HttpStatusCode.OK, reportsRes.status)
            assertTrue(reportsRes.bodyAsText().contains("post-1"))

            assertEquals(
                HttpStatusCode.NotFound,
                client.post("/example-jam/admin/reports/clear") {
                    header(HttpHeaders.Authorization, "Bearer $adminJwt")
                    contentType(ContentType.Application.Json)
                    setBody("""{"teamId":"post-other"}""")
                }.status
            )
            assertEquals(
                HttpStatusCode.OK,
                client.post("/example-jam/admin/reports/clear") {
                    header(HttpHeaders.Authorization, "Bearer $adminJwt")
                    contentType(ContentType.Application.Json)
                    setBody("""{"teamId":"post-1"}""")
                }.status
            )

            assertEquals(
                HttpStatusCode.NotFound,
                client.delete("/example-jam/admin/post") {
                    header(HttpHeaders.Authorization, "Bearer $adminJwt")
                    contentType(ContentType.Application.Json)
                    setBody("""{"postId":"post-other"}""")
                }.status
            )
            assertEquals(
                HttpStatusCode.OK,
                client.delete("/example-jam/admin/post") {
                    header(HttpHeaders.Authorization, "Bearer $adminJwt")
                    contentType(ContentType.Application.Json)
                    setBody("""{"postId":"post-1"}""")
                }.status
            )
            coVerify(exactly = 1) { mocks.postService.deletePost(post) }

            // Admin ban derives banningAdminId from server tokenSet (ignores spoofed adminId in body)
            val banRes = client.post("/example-jam/admin/user/ban") {
                header(HttpHeaders.Authorization, "Bearer $adminJwt")
                contentType(ContentType.Application.Json)
                setBody("""{"discordId":"bad-user","adminId":"spoofed-or-jwt-token"}""")
            }
            assertEquals(HttpStatusCode.OK, banRes.status)
            coVerify(exactly = 1) {
                mocks.adminService.banUser(match<BannedUser> { it.discordId == "bad-user" && it.banningAdminId == "admin-1" })
            }

            val unbanRes = client.post("/example-jam/admin/user/unban") {
                header(HttpHeaders.Authorization, "Bearer $adminJwt")
                contentType(ContentType.Application.Json)
                setBody("""{"discordId":"bad-user"}""")
            }
            assertEquals(HttpStatusCode.OK, unbanRes.status)

            // Admin soft-deletes jam
            val delJamRes = client.delete("/example-jam/admin/jam") {
                header(HttpHeaders.Authorization, "Bearer $adminJwt")
            }
            assertEquals(HttpStatusCode.OK, delJamRes.status)
        }
    }

    @Test
    fun `discord bot DM rate limits, monitoring, hello, and logout work`() {
        val mocks = TestMocks()
        val jam = sampleJam(adminIds = listOf("user-1"))
        val tokenSet = AuthTokenSet("sess-1", "example-jam", "user-1", "acc", "Bearer", Date(System.currentTimeMillis() + 60_000), "ref")
        val jwt = signJwt("sess-1", "example-jam")

        coEvery { mocks.authService.getTokenSet("sess-1") } returns tokenSet
        coEvery { mocks.authService.getTokenSet(any<ApplicationCall>()) } returns tokenSet
        coEvery { mocks.jamService.getJam("example-jam") } returns jam
        coEvery { mocks.discordBot.createContactUserPingMessage("example-jam", "recipient-1", "user-1") } just runs

        withTestApp(mocks) {
            assertEquals(
                HttpStatusCode.OK,
                client.get("/hello") { header(HttpHeaders.Authorization, "Bearer $jwt") }.status
            )

            // Unauth userinfo returns 401; missing jam returns 404
            assertEquals(HttpStatusCode.Unauthorized, client.get("/example-jam/userinfo").status)
            coEvery { mocks.jamService.getJam("nope") } returns null
            assertEquals(
                HttpStatusCode.NotFound,
                client.get("/nope/userinfo") { header(HttpHeaders.Authorization, "Bearer $jwt") }.status
            )

            val firstDm = client.post("/example-jam/bot/dm") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
                contentType(ContentType.Application.Json)
                setBody("""{"recipientId":"recipient-1"}""")
            }
            assertEquals(HttpStatusCode.OK, firstDm.status)

            // Per-recipient rate limit
            val repeatDm = client.post("/example-jam/bot/dm") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
                contentType(ContentType.Application.Json)
                setBody("""{"recipientId":"recipient-1"}""")
            }
            assertEquals(HttpStatusCode.TooManyRequests, repeatDm.status)

            // Per-user rate limit (different recipient within 20s)
            val secondRecipientDm = client.post("/example-jam/bot/dm") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
                contentType(ContentType.Application.Json)
                setBody("""{"recipientId":"recipient-2"}""")
            }
            assertEquals(HttpStatusCode.TooManyRequests, secondRecipientDm.status)

            // Admin monitoring endpoint requires admin for THIS jam (rejects non-admin and cross-jam admin!)
            val nonAdminToken = AuthTokenSet("sess-reg", "example-jam", "regular-user", "acc", "Bearer", Date(System.currentTimeMillis() + 60_000), "ref")
            coEvery { mocks.authService.getTokenSet("sess-reg") } returns nonAdminToken
            val nonAdminJwt = signJwt("sess-reg", "example-jam")
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.get("/example-jam/bot/_monitoring") { header(HttpHeaders.Authorization, "Bearer $nonAdminJwt") }.status
            )
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.get("/other-jam/bot/_monitoring") { header(HttpHeaders.Authorization, "Bearer $jwt") }.status
            )

            val monitoring = client.get("/example-jam/bot/_monitoring") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
            }
            assertEquals(HttpStatusCode.OK, monitoring.status)
            assertTrue(monitoring.bodyAsText().contains("userTimeout"))

            val logout = client.post("/logout") {
                header(HttpHeaders.Authorization, "Bearer $jwt")
            }
            assertEquals(HttpStatusCode.OK, logout.status)
            coVerify(exactly = 1) { mocks.authService.deleteTokenSet("sess-1") }
        }
    }

    @Test
    fun `jam GET, PUT, and image upload validation work safely when uploadthing key is blank or configured`() {
        val mocks = TestMocks()
        val jam = sampleJam(adminIds = listOf("admin-1"))
        val adminToken = AuthTokenSet("sess-admin", "example-jam", "admin-1", "acc", "Bearer", Date(System.currentTimeMillis() + 60_000), "ref")

        coEvery { mocks.authService.getTokenSet("sess-admin") } returns adminToken
        coEvery { mocks.authService.getTokenSet(any<ApplicationCall>()) } returns null
        coEvery { mocks.jamService.getJams(any()) } returns listOf(jam)
        coEvery { mocks.jamService.getJam("example-jam") } returns jam
        coEvery { mocks.jamService.getJam("example-jam", any()) } returns jam
        coEvery { mocks.jamService.getJam("missing", any()) } returns null
        coEvery { mocks.jamService.updateJam(any()) } answers { firstArg() }
        coEvery { mocks.discordBot.getAdminInfo("example-jam", listOf("admin-1")) } returns mapOf("admin-1" to AdminInfo("admin-1", "AdminAlice"))

        val adminJwt = signJwt("sess-admin", "example-jam")

        // Blank uploadthing key: GET jams & GET jam return default URLs, image upload returns 503
        withTestApp(mocks, uploadthingKey = "") {
            val listRes = client.get("/jams")
            assertEquals(HttpStatusCode.OK, listRes.status)
            assertTrue(listRes.bodyAsText().contains("https://findyourjam.team/favicon.webp"))

            val oneRes = client.get("/jams/example-jam")
            assertEquals(HttpStatusCode.OK, oneRes.status)
            assertTrue(oneRes.bodyAsText().contains("AdminAlice"))

            assertEquals(HttpStatusCode.NotFound, client.get("/jams/missing").status)

            val putRes = client.put("/jams/example-jam") {
                header(HttpHeaders.Authorization, "Bearer $adminJwt")
                contentType(ContentType.Application.Json)
                setBody("""{"status":"HIDDEN","discordEnabled":false,"styles":{"--theme-primary":"#123456"}}""")
            }
            assertEquals(HttpStatusCode.OK, putRes.status)
            assertEquals(JamStatus.HIDDEN, jam.status)
            assertEquals(false, jam.discordEnabled)

            val unconfiguredUpload = client.post("/jams/example-jam/image?ctx=bg-image") {
                header(HttpHeaders.Authorization, "Bearer $adminJwt")
                setBody(MultiPartFormDataContent(formData { }))
            }
            assertEquals(HttpStatusCode.ServiceUnavailable, unconfiguredUpload.status)
        }

        // Configured uploadthing key: rejects path-traversal ctx and disallowed extensions
        withTestApp(mocks, uploadthingKey = "fake-key") {
            val traversalRes = client.post("/jams/example-jam/image?ctx=../etc/passwd") {
                header(HttpHeaders.Authorization, "Bearer $adminJwt")
                setBody(MultiPartFormDataContent(formData { }))
            }
            assertEquals(HttpStatusCode.BadRequest, traversalRes.status)
            assertTrue(traversalRes.bodyAsText().contains("invalid_ctx"))

            val badExtRes = client.post("/jams/example-jam/image?ctx=bg-image") {
                header(HttpHeaders.Authorization, "Bearer $adminJwt")
                setBody(MultiPartFormDataContent(formData {
                    append("file", "bad".toByteArray(), Headers.build {
                        append(HttpHeaders.ContentDisposition, "filename=\"evil.svg\"")
                    })
                }))
            }
            assertEquals(HttpStatusCode.BadRequest, badExtRes.status)
        }
    }

    @Test
    fun `userinfo caches per (jamId, userId) without cross-jam admin leakage and refreshes expired Discord tokens`() {
        val mocks = TestMocks()
        val jamA = sampleJam(jamId = "jam-a", adminIds = listOf("user-1"))
        val jamB = sampleJam(jamId = "jam-b", adminIds = listOf("other-admin"))
        val expiredToken = AuthTokenSet("sess-1", "jam-a", "user-1", "old-acc", "Bearer", Date(System.currentTimeMillis() - 60_000), "ref-1")
        val jwt = signJwt("sess-1", "jam-a")

        coEvery { mocks.authService.getTokenSet("sess-1") } returns expiredToken
        coEvery { mocks.jamService.getJam("jam-a") } returns jamA
        coEvery { mocks.jamService.getJam("jam-b") } returns jamB
        coEvery { mocks.discordBot.getDisplayNameForUser(any(), "user-1") } returns "Alice"
        coEvery { mocks.discordBot.doesUserHaveValidPermissions("user-1") } returns true
        coEvery { mocks.discordBot.isUserInGuild("jam-a", "user-1") } returns true
        coEvery { mocks.discordBot.isUserInGuild("jam-b", "user-1") } returns false

        mockkStatic("com.gmtkgamejam.discord.UserInfoKt")
        mockkStatic("com.gmtkgamejam.discord.RefreshTokenKt")
        try {
            coEvery { refreshTokenAsync(any(), any(), any(), "ref-1") } returns DiscordRefreshTokenResponse(
                access_token = "fresh-acc",
                token_type = "Bearer",
                expires_in = 3600L,
                refresh_token = "ref-2",
                scope = "identify",
            )
            coEvery { getUserInfoAsync(any(), "fresh-acc") } returns DiscordUserInfo(
                id = "user-1",
                username = "Alice",
                avatar = "av1",
                discriminator = "0",
                public_flags = 0L,
            )

            withTestApp(mocks) {
                val resA1 = client.get("/jam-a/userinfo") { header(HttpHeaders.Authorization, "Bearer $jwt") }
                assertEquals(HttpStatusCode.OK, resA1.status)
                val bodyA1 = Json.parseToJsonElement(resA1.bodyAsText()).jsonObject["data"]!!.jsonObject
                assertEquals("true", bodyA1["isAdmin"]!!.jsonPrimitive.content)
                assertEquals("true", bodyA1["isInDiscordServer"]!!.jsonPrimitive.content)

                // Second call to jam-a hits cache (getUserInfoAsync still only called once so far)
                val resA2 = client.get("/jam-a/userinfo") { header(HttpHeaders.Authorization, "Bearer $jwt") }
                assertEquals(HttpStatusCode.OK, resA2.status)
                coVerify(exactly = 1) { getUserInfoAsync(any(), "fresh-acc") }
                coVerify(exactly = 1) { refreshTokenAsync(any(), any(), any(), "ref-1") }

                // Call to jam-b must NOT reuse jam-a's cached isAdmin=true!
                val resB = client.get("/jam-b/userinfo") { header(HttpHeaders.Authorization, "Bearer $jwt") }
                assertEquals(HttpStatusCode.OK, resB.status)
                val bodyB = Json.parseToJsonElement(resB.bodyAsText()).jsonObject["data"]!!.jsonObject
                assertEquals("false", bodyB["isAdmin"]!!.jsonPrimitive.content)
                assertEquals("false", bodyB["isInDiscordServer"]!!.jsonPrimitive.content)
            }
        } finally {
            unmockkStatic("com.gmtkgamejam.discord.UserInfoKt")
            unmockkStatic("com.gmtkgamejam.discord.RefreshTokenKt")
        }
    }
}
