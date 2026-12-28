package com.gmtkgamejam.routing

import com.gmtkgamejam.Config
import com.gmtkgamejam.bot.DiscordBot
import com.gmtkgamejam.getImageUrlOrDefault
import com.gmtkgamejam.models.jams.JamUpdateDto
import com.gmtkgamejam.respondData
import com.gmtkgamejam.respondJSON
import com.gmtkgamejam.services.AuthService
import com.gmtkgamejam.services.JamService
import dev.siri.uploadthing.UploadThing
import dev.siri.uploadthing.dto.responses.UploadThingFileResponse
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.di.*
import io.ktor.server.request.*
import io.ktor.server.routing.*
import io.ktor.util.cio.*
import io.ktor.utils.io.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime

private val SAFE_IMAGE_CTX_REGEX = Regex("^[a-zA-Z0-9_-]{1,64}$")

private object UploaderFileCache {
    @Volatile
    private var files: List<UploadThingFileResponse>? = null
    private val mutex = Mutex()

    suspend fun getCachedFiles(uploader: UploadThing?): List<UploadThingFileResponse> {
        if (uploader == null) return emptyList()
        files?.let { return it }
        return mutex.withLock {
            files?.let { return@withLock it }
            val fetched = withContext(Dispatchers.IO) {
                runCatching { uploader.listFiles().get().files }.getOrNull()
            } ?: return@withLock emptyList()
            files = fetched
            fetched
        }
    }

    suspend fun refresh(uploader: UploadThing) {
        mutex.withLock {
            files = withContext(Dispatchers.IO) { uploader.listFiles().get().files }
        }
    }

    suspend fun findJamFile(uploader: UploadThing?, jamId: String, suffix: String): UploadThingFileResponse? =
        getCachedFiles(uploader).firstOrNull { it.name.startsWith("${jamId}:$suffix") }
}

fun Application.configureJamRouting() {
    val logger = LoggerFactory.getLogger("JamRoutes")
    val config: Config by dependencies
    val authService: AuthService by dependencies
    val jamService: JamService by dependencies
    val discordBot: DiscordBot by dependencies
    val uploadThingKey = config.getStringOrNull("uploadthingKey")?.takeIf(String::isNotBlank)
    val uploader = uploadThingKey?.let { UploadThing(it) }

    routing {
        route("/jams") {
            get {
                val tokenSet = authService.getTokenSet(call)
                val jams = jamService.getJams(tokenSet)

                jams.forEach {
                    it.adminInfo = emptyMap()
                    it.bgImageUrl = UploaderFileCache.findJamFile(uploader, it.jamId, "bg-image")
                        .getImageUrlOrDefault("background-image.png")
                    it.logoLargeUrl = UploaderFileCache.findJamFile(uploader, it.jamId, "logo-large")
                        .getImageUrlOrDefault("background-image.png")
                    it.logoStackedUrl = UploaderFileCache.findJamFile(uploader, it.jamId, "logo-stacked")
                        .getImageUrlOrDefault("background-image.png")
                    it.faviconUrl = UploaderFileCache.findJamFile(uploader, it.jamId, "favicon")
                        .getImageUrlOrDefault("favicon.webp")
                }

                return@get call.respondData(jams)
            }
        }

        route("/jams/{jamId}") {
            get {
                val jamId = call.parameters["jamId"]
                    ?: return@get call.respondJSON("Missing jam ID", HttpStatusCode.BadRequest)
                val tokenSet = authService.getTokenSet(call)
                val jam = jamService.getJam(jamId, tokenSet)
                    ?: return@get call.respondJSON("No jam matched ID of $jamId", HttpStatusCode.NotFound)

                jam.adminInfo = discordBot.getAdminInfo(jam.jamId, jam.adminIds)
                jam.bgImageUrl = UploaderFileCache.findJamFile(uploader, jam.jamId, "bg-image")
                    .getImageUrlOrDefault("background-image.png")
                jam.logoLargeUrl = UploaderFileCache.findJamFile(uploader, jam.jamId, "logo-large")
                    .getImageUrlOrDefault("background-image.png")
                jam.logoStackedUrl = UploaderFileCache.findJamFile(uploader, jam.jamId, "logo-stacked")
                    .getImageUrlOrDefault("background-image.png")
                jam.faviconUrl = UploaderFileCache.findJamFile(uploader, jam.jamId, "favicon")
                    .getImageUrlOrDefault("favicon.webp")

                return@get call.respondData(jam)
            }

            authenticate("auth-jwt-admin") {
                put {
                    val jamId = call.parameters["jamId"] ?: return@put call.respondJSON("Missing jamId", HttpStatusCode.BadRequest)
                    val jam = jamService.getJam(jamId)
                        ?: return@put call.respondJSON("No jam matched ID of $jamId", HttpStatusCode.NotFound)

                    val update = call.receive<JamUpdateDto>()

                    jam.status = update.status ?: jam.status
                    jam.start = update.start ?: jam.start
                    jam.end = update.end ?: jam.end
                    jam.bgImageUrl = update.bgImageUrl ?: jam.bgImageUrl
                    jam.logoLargeUrl = update.logoLargeUrl ?: jam.logoLargeUrl
                    jam.logoStackedUrl = update.logoStackedUrl ?: jam.logoStackedUrl
                    jam.faviconUrl = update.faviconUrl ?: jam.faviconUrl
                    jam.styles = if (!update.styles.isNullOrEmpty()) update.styles else jam.styles
                    jam.adminInfo = emptyMap()

                    jam.discordEnabled = update.discordEnabled ?: jam.discordEnabled
                    jam.guildInviteLink = update.guildInviteLink ?: jam.guildInviteLink
                    jam.guildId = update.guildId ?: jam.guildId
                    jam.channelId = update.channelId ?: jam.channelId

                    val updatedJam = jamService.updateJam(jam)
                    return@put call.respondData(updatedJam)
                }

                post("/image") {
                    val jamId = call.parameters["jamId"] ?: return@post call.respondJSON("Missing jamId", HttpStatusCode.BadRequest)
                    val jam = jamService.getJam(jamId)
                        ?: return@post call.respondJSON("No jam matched ID of $jamId", HttpStatusCode.NotFound)

                    if (uploader == null) {
                        return@post call.respondJSON("Image uploads are not configured", HttpStatusCode.ServiceUnavailable, "uploads_unconfigured")
                    }

                    val fileCtx = call.queryParameters["ctx"] ?: "unknown"
                    if (!SAFE_IMAGE_CTX_REGEX.matches(fileCtx)) {
                        return@post call.respondJSON("Invalid image context parameter", HttpStatusCode.BadRequest, "invalid_ctx")
                    }

                    val multipartData = call.receiveMultipart(formFieldLimit = 1024 * 1024 * 3) // 3MB limit
                    var handledFile = false

                    multipartData.forEachPart { part ->
                        if (part is PartData.FileItem && !handledFile) {
                            handledFile = true
                            val extension = File(part.originalFileName ?: "").extension.lowercase()

                            if (extension !in validImageExtensions) {
                                part.dispose()
                                call.respondJSON("Error uploading file - invalid file type", HttpStatusCode.BadRequest)
                                return@forEachPart
                            }

                            val tempDir = withContext(Dispatchers.IO) { Files.createTempDirectory("jam-upload-").toFile() }
                            val filename = "${jam.jamId}:$fileCtx.$extension"
                            val file = File(tempDir, filename)
                            try {
                                val writeChannel = file.writeChannel()
                                try {
                                    part.provider().copyTo(writeChannel)
                                } finally {
                                    writeChannel.flushAndClose()
                                    part.dispose()
                                }

                                val existingFileKey = UploaderFileCache.findJamFile(uploader, jam.jamId, fileCtx)?.key
                                withContext(Dispatchers.IO) {
                                    if (existingFileKey != null) {
                                        try {
                                            uploader.deleteFile(existingFileKey).get()
                                            logger.info("Deleted existing file {} (key={})", filename, existingFileKey)
                                        } catch (e: Exception) {
                                            logger.warn("Delete file warning: {}", e.message)
                                        }
                                    }

                                    val uploadedFile = uploader.uploadFile(file).get()
                                    logger.info("File uploaded: {}", uploadedFile)
                                }

                                UploaderFileCache.refresh(uploader)
                                call.respondData(mapOf("message" to "File uploaded at ${LocalDateTime.now()}"), HttpStatusCode.OK)
                            } catch (e: Exception) {
                                logger.error("Error uploading file: {}", e.message)
                                call.respondJSON("Error uploading file: ${e.message}", HttpStatusCode.InternalServerError)
                            } finally {
                                file.delete()
                                tempDir.delete()
                            }
                        } else {
                            part.dispose()
                        }
                    }

                    if (!handledFile) {
                        call.respondJSON("No file uploaded", HttpStatusCode.BadRequest, "missing_file")
                    }
                }
            }
        }
    }
}

val validImageExtensions = setOf(
    "png",
    "jpg",
    "jpeg",
    "webp",
    "gif",
    "ico",
    "bmp",
    "avif",
    "jfif",
    "heic",
    "heif",
)
