package com.gmtkgamejam

import com.gmtkgamejam.bot.DiscordBot
import com.gmtkgamejam.services.*
import de.flapdoodle.embed.mongo.distribution.Version
import de.flapdoodle.embed.mongo.transitions.Mongod
import de.flapdoodle.embed.mongo.transitions.RunningMongodProcess
import de.flapdoodle.reverse.TransitionWalker
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.config.*
import io.ktor.server.plugins.di.*
import io.ktor.server.testing.*
import org.junit.AfterClass
import org.junit.BeforeClass
import org.junit.Test
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class DiModuleTest {
    companion object {
        private lateinit var mongod: TransitionWalker.ReachedState<RunningMongodProcess>
        private lateinit var mongoUrl: String

        @BeforeClass
        @JvmStatic
        fun startMongo() {
            mongod = Mongod.instance().start(Version.Main.V8_0)
            val addr = mongod.current().serverAddress
            mongoUrl = "mongodb://${addr.host}:${addr.port}"
        }

        @AfterClass
        @JvmStatic
        fun stopMongo() {
            if (::mongod.isInitialized) {
                mongod.close()
            }
        }
    }

    @Test
    fun `production diModule, authModule, and appModule boot cleanly with isolated MongoDB`() = testApplication {
        val keyBase64 = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 1).toByte() })
        environment {
            config = MapApplicationConfig(
                "jwt.secret" to "test-secret",
                "jwt.issuer" to "http://0.0.0.0:8080/",
                "jwt.audience" to "http://0.0.0.0:8080/hello",
                "jwt.sessionLifespanMs" to "86400000",
                "cors.allowedOrigins" to "http://localhost:3000",
                "rateLimit.postMutationsPerMinute" to "30",
                "secrets.discord.client.id" to "id",
                "secrets.discord.client.secret" to "secret",
                "secrets.database.url" to mongoUrl,
                "secrets.auth.encryptionKeyBase64" to keyBase64,
                "api.host" to "http://localhost:8080",
                "ui.host" to "http://localhost:3000",
                "bot.token" to "invalid-token",
                "bot.userRateLimit" to "20",
                "bot.perRecipientRateLimit" to "3600",
                "uploadthingKey" to "test-key",
            )
        }
        application {
            diModule()
            authModule()
            appModule()

            assertNotNull(dependencies.resolve<Config>())
            assertNotNull(dependencies.resolve<AuthTokenEncryptionService>())
            assertNotNull(dependencies.resolve<AuthService>())
            assertNotNull(dependencies.resolve<PostService>())
            assertNotNull(dependencies.resolve<JamService>())
            assertNotNull(dependencies.resolve<FavouritesService>())
            assertNotNull(dependencies.resolve<AdminService>())
            assertNotNull(dependencies.resolve<AnalyticsService>())
            assertNotNull(dependencies.resolve<DiscordBot>())
        }

        val health = client.get("/health")
        assertEquals(HttpStatusCode.OK, health.status)
    }
}
