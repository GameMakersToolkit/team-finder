package com.gmtkgamejam.repositories

import com.gmtkgamejam.Config
import com.gmtkgamejam.errors.BannedUserException
import com.gmtkgamejam.models.admin.BannedUser
import com.gmtkgamejam.models.auth.AuthTokenSet
import com.gmtkgamejam.models.jams.JamStatus
import com.gmtkgamejam.models.posts.Availability
import com.gmtkgamejam.models.posts.FavouritesList
import com.gmtkgamejam.models.posts.PostItem
import com.gmtkgamejam.models.posts.Skills
import com.gmtkgamejam.models.posts.Tools
import com.gmtkgamejam.routing.getFilterFromParameters
import com.gmtkgamejam.routing.getSortFromParameters
import com.gmtkgamejam.services.AuthServiceImpl
import com.gmtkgamejam.services.AuthTokenEncryptionService
import com.mongodb.client.model.Filters
import com.mongodb.kotlin.client.coroutine.MongoClient
import de.flapdoodle.embed.mongo.distribution.Version
import de.flapdoodle.embed.mongo.transitions.Mongod
import de.flapdoodle.embed.mongo.transitions.RunningMongodProcess
import de.flapdoodle.reverse.TransitionWalker
import io.ktor.http.parametersOf
import io.ktor.server.config.MapApplicationConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.bson.BsonArray
import org.bson.Document
import org.junit.AfterClass
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.util.Base64
import java.util.Date
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MongoRepositoriesIntegrationTest {
    companion object {
        private lateinit var mongod: TransitionWalker.ReachedState<RunningMongodProcess>
        private lateinit var client: MongoClient

        @BeforeClass
        @JvmStatic
        fun startMongo() {
            mongod = Mongod.instance().start(Version.Main.V8_0)
            val addr = mongod.current().serverAddress
            client = MongoClient.create("mongodb://${addr.host}:${addr.port}")
        }

        @AfterClass
        @JvmStatic
        fun stopMongo() {
            if (::client.isInitialized) {
                client.close()
            }
            if (::mongod.isInitialized) {
                mongod.close()
            }
        }
    }

    @Before
    fun resetDb() = runBlocking {
        client.getDatabase("team-finder").drop()
    }

    private fun samplePost(
        id: String = "post-1",
        jamId: String = "example-jam",
        authorId: String = "user-1",
        description: String = "Looking for Godot 2D artist",
        size: Int = 2,
        skillsPossessed: Set<Skills> = setOf(Skills.CODE),
        skillsSought: Set<Skills> = setOf(Skills.ART_2D),
        tools: Set<Tools> = setOf(Tools.GODOT),
        availability: Availability = Availability.FULL_TIME,
        timezones: Set<Int> = setOf(0, 1),
        languages: Set<String> = setOf("en"),
    ) = PostItem(
        id = id,
        jamId = jamId,
        author = "Author $id",
        authorId = authorId,
        portfolioLinks = setOf("https://github.com/test"),
        description = description,
        size = size,
        skillsPossessed = skillsPossessed,
        skillsSought = skillsSought,
        preferredTools = tools,
        availability = availability,
        timezoneOffsets = timezones,
        languages = languages,
        queryCount = 0,
        fullPageViewCount = 0,
        reportCount = 0,
        unableToContactCount = 0,
        createdAt = "2026-01-01 00:00:00",
        updatedAt = "2026-01-01 00:00:00",
        deletedAt = null,
    )

    @Test
    fun `post repository CRUD, filtering, sorting, view counters, soft delete, and ban enforcement`(): Unit = runBlocking {
        val postRepo = PostRepositoryImpl(client)
        val adminRepo = AdminRepositoryImpl(client)

        val p1 = samplePost(id = "p1", authorId = "u1", size = 1, timezones = setOf(-11), languages = setOf("en"))
        val p2 = samplePost(
            id = "p2",
            authorId = "u2",
            description = "Unity 3D musician needed",
            size = 4,
            skillsPossessed = setOf(Skills.MUSIC, Skills.SFX),
            skillsSought = setOf(Skills.ART_3D),
            tools = setOf(Tools.UNITY),
            availability = Availability.PART_TIME,
            timezones = setOf(10),
            languages = setOf("fr"),
        )
        postRepo.createPost(p1)
        postRepo.createPost(p2)

        assertEquals("p1", postRepo.getPost("p1")?.id)
        assertEquals("p2", postRepo.getPostByAuthorId("u2", "example-jam")?.id)

        // Jam-scoped getPost, views, updates, and deletes disambiguate identical IDs across jams
        val sameIdOtherJam = samplePost(id = "p1", jamId = "other-jam", authorId = "u-other", description = "Other jam post")
        postRepo.createPost(sameIdOtherJam)
        assertEquals("example-jam", postRepo.getPost("p1", "example-jam")?.jamId)
        assertEquals("other-jam", postRepo.getPost("p1", "other-jam")?.jamId)
        assertEquals("Other jam post", postRepo.getPost("p1", "other-jam")?.description)
        assertNull(postRepo.getPost("p1", "missing-jam"))

        postRepo.addQueryView(sameIdOtherJam)
        postRepo.addFullPageView(sameIdOtherJam)
        sameIdOtherJam.description = "Other jam updated"
        postRepo.updatePost(sameIdOtherJam)
        postRepo.deletePost(sameIdOtherJam)

        val p1Untouched = postRepo.getPost("p1", "example-jam")!!
        assertEquals(0, p1Untouched.queryCount)
        assertEquals(0, p1Untouched.fullPageViewCount)
        assertEquals("Looking for Godot 2D artist", p1Untouched.description)
        assertNull(p1Untouched.deletedAt)

        val otherJamReloaded = postRepo.getPost("p1", "other-jam")!!
        assertEquals(1, otherJamReloaded.queryCount)
        assertEquals(1, otherJamReloaded.fullPageViewCount)
        assertEquals("Other jam updated", otherJamReloaded.description)
        assertNotNull(otherJamReloaded.deletedAt)

        // Filter by keyword + skill + tool
        val unityFilter = Filters.and(
            getFilterFromParameters(
                parametersOf(
                    "jamId" to listOf("example-jam"),
                    "description" to listOf("musician"),
                    "skillsPossessed" to listOf("MUSIC"),
                    "tools" to listOf("UNITY"),
                )
            )
        )
        assertEquals(listOf("p2"), postRepo.getPosts(unityFilter, getSortFromParameters(parametersOf()), 1).map { it.id })
        assertEquals(1, postRepo.getPostCount(unityFilter))

        // Wrap-around timezone filter: UTC+9 -> UTC-9 includes both 10 and -11
        val tzWrapFilter = Filters.and(
            getFilterFromParameters(
                parametersOf(
                    "jamId" to listOf("example-jam"),
                    "timezoneStart" to listOf("9"),
                    "timezoneEnd" to listOf("-9"),
                )
            )
        )
        assertEquals(2, postRepo.getPostCount(tzWrapFilter))

        // Sort ascending by size
        val allFilter = Filters.and(getFilterFromParameters(parametersOf("jamId" to listOf("example-jam"))))
        val sortedAsc = postRepo.getPosts(
            allFilter,
            getSortFromParameters(parametersOf("sortBy" to listOf("size"), "sortDir" to listOf("asc"))),
            1
        )
        assertEquals(listOf("p1", "p2"), sortedAsc.map { it.id })

        // Atomic view counters
        postRepo.addQueryView(p1)
        postRepo.addFullPageView(p1)
        val reloaded = postRepo.getPost("p1")!!
        assertEquals(1, reloaded.queryCount)
        assertEquals(1, reloaded.fullPageViewCount)

        // Unknown legacy fields AND concurrent atomic counters survive updatePost
        val db = client.getDatabase("team-finder")
        db.getCollection<Document>("posts").updateOne(
            Filters.eq("id", "p2"),
            Document("\$set", Document("itchAccountIds", "legacy-itch-user"))
        )
        postRepo.addQueryView(p2.copy())
        val reportedBeforeEdit = postRepo.incrementReportCount("p2")
        assertEquals(1, reportedBeforeEdit?.reportCount)
        p2.description = "Updated description"
        postRepo.updatePost(p2)
        val rawP2 = db.getCollection<Document>("posts").find(Filters.eq("id", "p2")).first()
        assertEquals("legacy-itch-user", rawP2["itchAccountIds"])
        val reloadedP2 = postRepo.getPost("p2")!!
        assertEquals("Updated description", reloadedP2.description)
        assertEquals(1, reloadedP2.queryCount)
        assertEquals(1, reloadedP2.reportCount)

        // Atomic unable-to-contact counter and jam-scoped clearReportCount
        val brokenDm = postRepo.incrementUnableToContactCount("p2")
        assertEquals(1, brokenDm?.unableToContactCount)
        assertNull(postRepo.clearReportCount("p2", "wrong-jam"))
        val cleared = postRepo.clearReportCount("p2", "example-jam")
        assertEquals(0, cleared?.reportCount)

        // Soft delete hides from getPostByAuthorId unless ignoreDeletion=true
        postRepo.deletePost(p1)
        assertNull(postRepo.getPostByAuthorId("u1", "example-jam", ignoreDeletion = false))
        assertNotNull(postRepo.getPostByAuthorId("u1", "example-jam", ignoreDeletion = true)?.deletedAt)
        assertEquals(1, postRepo.getPostCount(allFilter))

        // Ban blocks create and update; unban restores ability
        val banned = BannedUser("banned-user", "admin-1", null)
        adminRepo.banUser(banned)
        assertFailsWith<BannedUserException> {
            postRepo.createPost(samplePost(id = "p-banned", authorId = "banned-user"))
        }
        adminRepo.unbanUser(banned)
        postRepo.createPost(samplePost(id = "p-unbanned", authorId = "banned-user"))
        assertNotNull(postRepo.getPost("p-unbanned"))
    }

    @Test
    fun `jam, favourites, analytics, and auth persistence work end-to-end`(): Unit = runBlocking {
        // Jam repository (including update without initializing transient fields!)
        val jamRepo = JamRepositoryImpl(client)
        val db = client.getDatabase("team-finder")
        val jamDoc = Document.parse(
            """
            {
              "jamId": "seed-jam",
              "name": "Seed Jam",
              "status": "VISIBLE",
              "start": 1700000000000,
              "end": 1900000000000,
              "styles": {"--theme-primary": "#FEAE00"},
              "adminIds": ["admin-1"],
              "guildId": "g1",
              "channelId": "c1",
              "legacyExtraField": "keep-me"
            }
            """.trimIndent()
        )
        db.getCollection<Document>("jams").insertOne(jamDoc)

        val fetchedJam = jamRepo.getJam("seed-jam")
        assertNotNull(fetchedJam)
        assertEquals("Seed Jam", fetchedJam.name)
        assertEquals(1, jamRepo.getJams().size)

        fetchedJam.status = JamStatus.HIDDEN
        jamRepo.updateJam(fetchedJam)
        assertEquals(JamStatus.HIDDEN, jamRepo.getJam("seed-jam")?.status)
        val rawJam = db.getCollection<Document>("jams").find(Filters.eq("jamId", "seed-jam")).first()
        assertEquals("keep-me", rawJam["legacyExtraField"])

        // Favourites repository
        val favRepo = FavouritesRepositoryImpl(client)
        assertNull(favRepo.getFavouritesByUserId("u1"))
        favRepo.saveFavourites(FavouritesList("u1", mutableListOf("p1", "p2")))
        assertEquals(listOf("p1", "p2"), favRepo.getFavouritesByUserId("u1")?.postIds?.toList())

        // Analytics repository
        val analyticsRepo = AnalyticsRepositoryImpl(client)
        analyticsRepo.trackQuery("seed-jam", mapOf("description" to listOf("godot"), "tools" to listOf("GODOT")))
        analyticsRepo.trackLogin("seed-jam")
        analyticsRepo.trackPostMutation("seed-jam", "created")
        analyticsRepo.trackHomepageView("seed-jam", "viewer-1")
        analyticsRepo.trackHomepageView("seed-jam", "viewer-1")
        analyticsRepo.trackHomepageView("seed-jam", "viewer-2")

        val totalById = db.getCollection<Document>("analytics-metric-counters")
            .find(Document("id", "seed-jam|homepage_view|scope=total")).first()
        val uniqueById = db.getCollection<Document>("analytics-metric-counters")
            .find(Document("id", "seed-jam|homepage_view|scope=unique")).first()
        assertEquals(3L, (totalById["count"] as Number).toLong())
        assertEquals(2L, (uniqueById["count"] as Number).toLong())

        // Auth service: encryption at rest, BSON Date TTL field, TTL index, and legacy migration
        val keyBase64 = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 7).toByte() })
        val authConfig = Config(
            MapApplicationConfig(
                "secrets.auth.encryptionKeyBase64" to keyBase64,
                "jwt.secret" to "test-secret",
                "jwt.issuer" to "http://0.0.0.0:8080/",
                "jwt.audience" to "http://0.0.0.0:8080/hello",
            )
        )
        val encService = AuthTokenEncryptionService(authConfig)

        // Seed TWO legacy plaintext auth docs to verify migration runs BEFORE unique index creation (no E11000)
        db.getCollection<Document>("auth").insertOne(
            Document(
                mapOf(
                    "id" to "legacy-session-1",
                    "jamId" to "seed-jam",
                    "discordId" to "legacy-discord-1",
                    "accessToken" to "plain-access-1",
                    "tokenType" to "Bearer",
                    "expiry" to Date(System.currentTimeMillis() + 60_000),
                    "refreshToken" to "plain-refresh-1",
                    "createdAt" to Date(),
                )
            )
        )
        db.getCollection<Document>("auth").insertOne(
            Document(
                mapOf(
                    "id" to "legacy-session-2",
                    "jamId" to "seed-jam",
                    "discordId" to "legacy-discord-2",
                    "accessToken" to "plain-access-2",
                    "tokenType" to "Bearer",
                    "expiry" to Date(System.currentTimeMillis() + 60_000),
                    "refreshToken" to "plain-refresh-2",
                    "createdAt" to Date(),
                )
            )
        )

        val authService = AuthServiceImpl(client, encService, authConfig)
        authService.initialize()
        val migrated1 = authService.getTokenSet("legacy-session-1")
        val migrated2 = authService.getTokenSet("legacy-session-2")
        assertNotNull(migrated1)
        assertNotNull(migrated2)
        assertEquals("plain-access-1", migrated1.accessToken)
        assertEquals("plain-access-2", migrated2.accessToken)
        assertEquals(0L, db.getCollection<Document>("auth").countDocuments(Document("accessToken", Document("\$exists", true))))

        // Verify stored createdAt is a genuine BSON Date (required for MongoDB TTL expiration)
        val rawStored = db.getCollection<Document>("auth").find().firstOrNull()
        assertNotNull(rawStored)
        assertTrue(rawStored["createdAt"] is Date, "createdAt must be stored as a native BSON Date for TTL index")

        // Verify 7-day TTL index exists
        val indexes = db.getCollection<Document>("auth").listIndexes().toList()
        val ttlIndex = indexes.firstOrNull { (it["key"] as? Document)?.containsKey("createdAt") == true }
        assertNotNull(ttlIndex)
        assertEquals(604_800L, (ttlIndex["expireAfterSeconds"] as Number).toLong())

        val fresh = AuthTokenSet("new-sess", "seed-jam", "discord-2", "tok-2", "Bearer", Date(System.currentTimeMillis() + 60_000), "ref-2")
        authService.storeTokenSet(fresh)
        assertEquals("tok-2", authService.getTokenSet("new-sess")?.accessToken)

        fresh.accessToken = "tok-2-updated"
        authService.updateTokenSet(fresh)
        assertEquals("tok-2-updated", authService.getTokenSet("new-sess")?.accessToken)

        authService.deleteTokenSet("new-sess")
        assertNull(authService.getTokenSet("new-sess"))
    }

    @Test
    fun `legacy seed jams json documents deserialize cleanly`(): Unit = runBlocking {
        val db = client.getDatabase("team-finder")
        val jamsFile = File("../db/seed/jams.json")
        if (jamsFile.exists()) {
            val rawArray = BsonArray.parse(jamsFile.readText())
            rawArray.forEach { elem ->
                db.getCollection<Document>("jams").insertOne(Document.parse(elem.asDocument().toJson()))
            }
            val jamRepo = JamRepositoryImpl(client)
            val jams = jamRepo.getJams()
            assertTrue(jams.any { it.jamId == "gmtk" })
            assertTrue(jams.any { it.jamId == "example-jam" })
        }
    }

    @Test
    fun `legacy seed posts json documents with extra and missing fields deserialize cleanly`(): Unit = runBlocking {
        val db = client.getDatabase("team-finder")
        val postsFile = File("../db/seed/data.json")
        if (postsFile.exists()) {
            val rawArray = BsonArray.parse(postsFile.readText())
            rawArray.forEach { elem ->
                db.getCollection<Document>("posts").insertOne(Document.parse(elem.asDocument().toJson()))
            }
            val postRepo = PostRepositoryImpl(client)
            val filter = Filters.and(getFilterFromParameters(parametersOf("jamId" to listOf("gmtk"))))
            val posts = postRepo.getPosts(filter, getSortFromParameters(parametersOf()), 1)
            assertTrue(posts.isNotEmpty())
        }
    }
}
