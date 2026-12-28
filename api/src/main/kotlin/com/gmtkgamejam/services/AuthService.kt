package com.gmtkgamejam.services

import com.gmtkgamejam.Config
import com.gmtkgamejam.buildJWTVerifier
import com.gmtkgamejam.models.auth.AuthTokenSet
import com.gmtkgamejam.models.auth.StoredAuthTokenSet
import com.mongodb.client.model.Filters
import com.mongodb.client.model.IndexOptions
import com.mongodb.client.model.Indexes
import com.mongodb.client.model.ReplaceOptions
import com.mongodb.kotlin.client.coroutine.MongoClient
import com.mongodb.kotlin.client.coroutine.MongoCollection
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.request.*
import kotlinx.coroutines.flow.firstOrNull
import org.bson.Document
import java.util.Date
import java.util.concurrent.TimeUnit

interface AuthService {
    suspend fun initialize() {}
    suspend fun storeTokenSet(tokenSet: AuthTokenSet)
    suspend fun getTokenSet(id: String): AuthTokenSet?
    suspend fun getTokenSet(call: ApplicationCall): AuthTokenSet?
    suspend fun updateTokenSet(tokenSet: AuthTokenSet)
    suspend fun deleteTokenSet(id: String)
}

class AuthServiceImpl(
    client: MongoClient,
    private val authTokenEncryptionService: AuthTokenEncryptionService,
    config: Config,
) : AuthService {
    private val jwtVerifier = buildJWTVerifier(config)
    private val col: MongoCollection<StoredAuthTokenSet> = client
        .getDatabase("team-finder")
        .getCollection("auth")
    private val rawCollection: MongoCollection<Document> = client
        .getDatabase("team-finder")
        .getCollection("auth")

    override suspend fun initialize() {
        // Migrate legacy plaintext documents first so multiple legacy docs without idHash/discordIdHash
        // do not violate the unique indexes created below.
        migrateLegacyAuthDocuments()

        // Ensure lookups and expiry are consistent even if seed scripts were skipped.
        runCatching { col.dropIndex("expiry_1") }
        col.createIndex(Indexes.ascending(StoredAuthTokenSet::idHash.name), IndexOptions().unique(true))
        col.createIndex(Indexes.ascending(StoredAuthTokenSet::discordIdHash.name), IndexOptions().unique(true))
        col.createIndex(
            Indexes.ascending(StoredAuthTokenSet::createdAt.name),
            IndexOptions().expireAfter(7L, TimeUnit.DAYS)
        )
    }

    override suspend fun storeTokenSet(tokenSet: AuthTokenSet) {
        val encrypted = authTokenEncryptionService.encrypt(tokenSet)
        col.replaceOne(
            Filters.eq(StoredAuthTokenSet::discordIdHash.name, encrypted.discordIdHash),
            encrypted,
            ReplaceOptions().upsert(true)
        )
    }

    override suspend fun getTokenSet(id: String): AuthTokenSet? {
        val idHash = authTokenEncryptionService.hashIdentifier(id)
        return col.find(Filters.eq(StoredAuthTokenSet::idHash.name, idHash)).firstOrNull()
            ?.let { runCatching { authTokenEncryptionService.decrypt(it) }.getOrNull() }
    }

    override suspend fun getTokenSet(call: ApplicationCall): AuthTokenSet? {
        val principal: JWTPrincipal? = call.principal<JWTPrincipal>()

        if (principal != null) {
            val id = principal.payload.getClaim("id").asString()
            return getTokenSet(id)
        }

        // Fallback attempt if the current request isn't in an `authenticate("auth-jwt")` route.
        // Always verify signature, issuer, audience, and expiry before trusting claims.
        val authHeader = call.request.header("Authorization") ?: return null
        if (!authHeader.startsWith("Bearer ", ignoreCase = true)) return null
        val rawToken = authHeader.substring(7).trim()
        if (rawToken.isEmpty()) return null

        val id = runCatching { jwtVerifier.verify(rawToken).getClaim("id").asString() }
            .getOrNull()

        return id?.let { getTokenSet(it) }
    }

    override suspend fun updateTokenSet(tokenSet: AuthTokenSet) {
        val encrypted = authTokenEncryptionService.encrypt(tokenSet)
        col.replaceOne(Filters.eq(StoredAuthTokenSet::idHash.name, encrypted.idHash), encrypted)
    }

    override suspend fun deleteTokenSet(id: String) {
        val idHash = authTokenEncryptionService.hashIdentifier(id)
        col.deleteOne(Filters.eq(StoredAuthTokenSet::idHash.name, idHash))
    }

    private suspend fun migrateLegacyAuthDocuments() {
        val legacyFilter = Document("accessToken", Document("\$exists", true))
        rawCollection.find(legacyFilter).collect { doc ->
            val legacyTokenSet = legacyDocumentToTokenSet(doc) ?: return@collect
            storeTokenSet(legacyTokenSet)
            doc["_id"]?.let { rawCollection.deleteOne(Document("_id", it)) }
        }
    }

    private fun legacyDocumentToTokenSet(doc: Document): AuthTokenSet? {
        val id = doc.getString("id") ?: return null
        val jamId = doc.getString("jamId") ?: return null
        val discordId = doc.getString("discordId") ?: return null
        val accessToken = doc.getString("accessToken") ?: return null
        val tokenType = doc.getString("tokenType") ?: return null
        val expiry = doc.getDate("expiry") ?: return null
        val refreshToken = doc.getString("refreshToken")

        return AuthTokenSet(
            id = id,
            jamId = jamId,
            discordId = discordId,
            accessToken = accessToken,
            tokenType = tokenType,
            expiry = expiry,
            refreshToken = refreshToken,
            createdAt = doc.getDate("createdAt") ?: Date(),
        )
    }
}
