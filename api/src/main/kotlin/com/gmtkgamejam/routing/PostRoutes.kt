package com.gmtkgamejam.routing

import com.gmtkgamejam.enumFromStringSafe
import com.gmtkgamejam.models.posts.Availability
import com.gmtkgamejam.models.posts.PostItem
import com.gmtkgamejam.models.posts.Skills
import com.gmtkgamejam.models.posts.Tools
import com.gmtkgamejam.models.posts.dtos.*
import com.gmtkgamejam.repositories.PostRepository
import com.gmtkgamejam.respondData
import com.gmtkgamejam.respondJSON
import com.gmtkgamejam.services.AnalyticsService
import com.gmtkgamejam.services.AuthService
import com.gmtkgamejam.services.FavouritesService
import com.gmtkgamejam.services.InMemoryRateLimiter
import com.gmtkgamejam.services.PostService
import com.gmtkgamejam.validation.PostDtoValidator
import com.mongodb.client.model.Filters
import com.mongodb.client.model.Sorts
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.util.*
import kotlinx.coroutines.launch
import org.bson.conversions.Bson
import io.ktor.server.plugins.di.*
import org.slf4j.LoggerFactory
import java.net.URI
import java.time.LocalDateTime
import kotlin.math.ceil
import kotlin.text.Regex.Companion.escape

private val ALLOWED_SORT_FIELDS = setOf("createdAt", "updatedAt", "size")

fun Application.configurePostRouting() {
    val logger = LoggerFactory.getLogger("PostRoutes")

    val analyticsService: AnalyticsService by dependencies
    val config: com.gmtkgamejam.Config by dependencies
    val authService: AuthService by dependencies
    val service: PostService by dependencies
    val favouritesService: FavouritesService by dependencies

    val mutationRateLimiter = InMemoryRateLimiter(
        maxRequests = config.getString("rateLimit.postMutationsPerMinute").toIntOrNull() ?: 30,
        windowSeconds = 60,
    )

    fun mutationRateLimitKey(discordId: String, remoteHost: String): String = "$discordId:$remoteHost"
    fun requestRemoteHost(call: ApplicationCall): String =
        call.request.headers[HttpHeaders.XForwardedFor]
            ?.substringBefore(',')
            ?.trim()
            ?.takeIf(String::isNotBlank)
            ?: call.request.local.remoteHost

    routing {
        route("/posts") {
            get {
                val start = LocalDateTime.now()
                val params = call.parameters
                val page = params["page"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val filter = Filters.and(getFilterFromParameters(params))
                val jamId = params["jamId"] ?: "unknown"

                val posts = service.getPosts(
                    filter,
                    getSortFromParameters(params),
                    page
                )
                val filteredCount = service.getPostCount(filter)
                val totalCount = service.getPostCount(
                    Filters.and(
                        listOfNotNull(
                            Filters.eq(PostItem::deletedAt.name, null),
                            params["jamId"]?.let { Filters.eq(PostItem::jamId.name, it) },
                        )
                    )
                )
                val queryEnd = LocalDateTime.now()

                val tokenSet = authService.getTokenSet(call)

                // Always set isFavourite per request (defaulting to false) so legacy stored values never leak
                val favouriteIds = tokenSet
                    ?.let { favouritesService.getFavouritesByUserId(it.discordId).postIds.toSet() }
                    ?: emptySet()
                posts.forEach { it.isFavourite = favouriteIds.contains(it.id) }

                val pagination = Pagination(
                    page,
                    ceil(filteredCount / PostRepository.PAGE_SIZE.toDouble()).toInt(),
                    filteredCount,
                    totalCount,
                )

                val startResponse = LocalDateTime.now()
                call.respondData(
                    PostsDTO(
                        posts,
                        pagination
                    )
                )
                val endResponse = LocalDateTime.now()
                if (params["debug"] == "true") {
                    log.info("TIMINGS CHECK: start ${start}, queryEnd ${queryEnd}, startResponse: ${startResponse}, endResponse: ${endResponse}")
                }

                launch {
                    analyticsService.trackQuery(jamId, params.toMap().toSortedMap())
                    analyticsService.trackHomepageView(
                        jamId = jamId,
                        viewerKey = tokenSet?.discordId ?: requestRemoteHost(call),
                    )
                    posts.forEach { analyticsService.trackQueryView(it) }
                }
            }

            get("{id}") {
                val jamId = call.parameters["jamId"]
                val post: PostItem? = call.parameters["id"]?.let { service.getPost(it, jamId) }

                // Simple filter for full page post views
                val postBelongsToCurrentJam = jamId == null || post?.jamId == jamId

                if (post == null || post.deletedAt != null || !postBelongsToCurrentJam) {
                    return@get call.respondJSON("Post not found", status = HttpStatusCode.NotFound)
                }

                // Always compute isFavourite for the current caller (default false)
                post.isFavourite = authService.getTokenSet(call)
                    ?.let { favouritesService.getFavouritesByUserId(it.discordId).postIds.contains(post.id) }
                    ?: false

                launch { analyticsService.trackFullPageView(post) }
                return@get call.respondData(post)
            }

            authenticate("auth-jwt") {

                post {
                    val data = call.receive<PostItemCreateDto>()
                    val jamId = data.jamId

                    val validationErrors = PostDtoValidator.validateCreate(data)
                    if (validationErrors.isNotEmpty()) {
                        logger.info("Rejected post create payload for jam {} due to validation errors: {}", jamId, validationErrors.keys)
                        return@post call.respondJSON(
                            text = "Invalid create payload",
                            status = HttpStatusCode.BadRequest,
                            code = "validation_error",
                            details = validationErrors,
                        )
                    }

                    authService.getTokenSet(call)
                        ?.let {
                            val remoteHost = requestRemoteHost(call)
                            val limiterKey = mutationRateLimitKey(it.discordId, remoteHost)
                            if (!mutationRateLimiter.isAllowed(limiterKey)) {
                                logger.warn("Rate limit exceeded for post create by user {} from {}", it.discordId, remoteHost)
                                return@post call.respondJSON(
                                    text = "Rate limit exceeded",
                                    status = HttpStatusCode.TooManyRequests,
                                    code = "rate_limit_exceeded",
                                )
                            }

                            if (service.getPostByAuthorId(it.discordId, jamId) != null) {
                                logger.info("Rejected duplicate post create for user {} in jam {}", it.discordId, jamId)
                                return@post call.respondJSON(
                                    "Cannot have duplicate posts",
                                    status = HttpStatusCode.BadRequest,
                                    code = "duplicate_post",
                                )
                            }
                            it
                        }
                        ?.let { service.createPostFromDto(data, it.discordId) }
                        ?.also {
                            logger.info("Creating post {} for user {} in jam {}", it.id, it.authorId, it.jamId)
                            service.createPost(it)
                            launch { analyticsService.trackPostMutation(it.jamId, "created") }
                        }
                        ?.let { return@post call.respondData(it, HttpStatusCode.Created) }

                    call.respondJSON("Post could not be created", status = HttpStatusCode.NotFound, code = "create_failed")
                }

                get("favourites") {
                    val params = call.parameters
                    val page = params["page"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1

                    val favourites = authService.getTokenSet(call)
                        ?.let { favouritesService.getFavouritesByUserId(it.discordId) }

                    if (favourites == null || favourites.postIds.isEmpty()) {
                        return@get call.respondData(
                            PostsDTO(
                                emptyList(),
                                Pagination(1, 1, 0, 0)
                            )
                        )
                    }

                    val favouritesFilters = favourites.postIds.map {
                        Filters.and(
                            Filters.eq(PostItem::id.name, it),
                            Filters.eq(PostItem::deletedAt.name, null),
                        )
                    }

                    val posts = service.getPosts(
                        Filters.and(
                            Filters.or(favouritesFilters),
                            Filters.and(getFilterFromParameters(params))
                        ),
                        getSortFromParameters(params),
                        page
                    )
                    posts.map { post -> post.isFavourite = true }

                    val filteredCount = service.getPostCount(
                        Filters.and(
                            Filters.or(favouritesFilters),
                            Filters.and(getFilterFromParameters(params))
                        )
                    )
                    val totalCount = service.getPostCount(Filters.or(favouritesFilters))


                    val pagination = Pagination(
                        page,
                        ceil(filteredCount / PostRepository.PAGE_SIZE.toDouble()).toInt(),
                        filteredCount,
                        totalCount,
                    )

                    call.respondData(PostsDTO(posts, pagination))
                }

                route("/mine") {
                    get {
                        val jamId = call.parameters["jamId"]
                        if (jamId == null) {
                            return@get call.respondJSON("Missing required query parameter: jamId", status = HttpStatusCode.BadRequest)
                        }
                        authService.getTokenSet(call)
                            ?.let { service.getPostByAuthorId(it.discordId, jamId) }
                            ?.let { return@get call.respondData(it) }

                        call.respondJSON("Post not found", status = HttpStatusCode.NotFound)
                    }

                    put {
                        val jamId = call.parameters["jamId"]
                        if (jamId == null) {
                            return@put call.respondJSON("Missing required query parameter: jamId", status = HttpStatusCode.BadRequest)
                        }
                        val data = call.receive<PostItemUpdateDto>()

                        val validationErrors = PostDtoValidator.validateUpdate(data)
                        if (validationErrors.isNotEmpty()) {
                            logger.info("Rejected post update payload for jam {} due to validation errors: {}", jamId, validationErrors.keys)
                            return@put call.respondJSON(
                                text = "Invalid update payload",
                                status = HttpStatusCode.BadRequest,
                                code = "validation_error",
                                details = validationErrors,
                            )
                        }

                        authService.getTokenSet(call)
                            ?.let {
                                val remoteHost = requestRemoteHost(call)
                                val limiterKey = mutationRateLimitKey(it.discordId, remoteHost)
                                if (!mutationRateLimiter.isAllowed(limiterKey)) {
                                    logger.warn("Rate limit exceeded for post update by user {} from {}", it.discordId, remoteHost)
                                    return@put call.respondJSON(
                                        text = "Rate limit exceeded",
                                        status = HttpStatusCode.TooManyRequests,
                                        code = "rate_limit_exceeded",
                                    )
                                }

                                service.getPostByAuthorId(it.discordId, jamId)
                            }
                            ?.let { post ->
                                val updated = service.applyUpdate(post, data)
                                logger.info("Updating post {} for user {} in jam {}", updated.id, updated.authorId, jamId)
                                service.updatePost(updated)
                                launch { analyticsService.trackPostMutation(jamId, "updated") }
                                return@put call.respondData(updated)
                            }

                        // TODO: Replace BadRequest with contextual response
                        call.respondJSON("Could not update Post", status = HttpStatusCode.BadRequest)
                    }

                    delete {
                        val jamId = call.parameters["jamId"]
                        if (jamId == null) {
                            return@delete call.respondJSON("Missing required query parameter: jamId", status = HttpStatusCode.BadRequest)
                        }
                        authService.getTokenSet(call)
                            ?.let {
                                val remoteHost = requestRemoteHost(call)
                                val limiterKey = mutationRateLimitKey(it.discordId, remoteHost)
                                if (!mutationRateLimiter.isAllowed(limiterKey)) {
                                    logger.warn("Rate limit exceeded for post delete by user {} from {}", it.discordId, remoteHost)
                                    return@delete call.respondJSON(
                                        text = "Rate limit exceeded",
                                        status = HttpStatusCode.TooManyRequests,
                                        code = "rate_limit_exceeded",
                                    )
                                }

                                service.getPostByAuthorId(it.discordId, jamId)
                            }
                            ?.let {
                                logger.info("Soft deleting post {} for user {} in jam {}", it.id, it.authorId, jamId)
                                service.deletePost(it)
                                launch { analyticsService.trackPostMutation(jamId, "deleted") }
                                return@delete call.respondData(mapOf("message" to "Post deleted"), HttpStatusCode.OK)
                            }

                        // TODO: Replace BadRequest with contextual response
                        call.respondJSON("Could not delete Post", status = HttpStatusCode.BadRequest)
                    }
                }

                route("/report")
                {
                    post {
                        val data = call.receive<PostItemReportDto>()

                        val tokenSet = authService.getTokenSet(call)
                            ?: return@post call.respondJSON("Unauthorized", HttpStatusCode.Unauthorized, "unauthorized")
                        val remoteHost = requestRemoteHost(call)
                        val limiterKey = mutationRateLimitKey(tokenSet.discordId, remoteHost)
                        if (!mutationRateLimiter.isAllowed(limiterKey)) {
                            logger.warn("Rate limit exceeded for report endpoint by user {} from {}", tokenSet.discordId, remoteHost)
                            return@post call.respondJSON(
                                text = "Rate limit exceeded",
                                status = HttpStatusCode.TooManyRequests,
                                code = "rate_limit_exceeded",
                            )
                        }

                        service.incrementReportCount(data.id)?.let {
                            logger.info("Incremented report count for post {} by reporter {}", it.id, tokenSet.discordId)
                            return@post call.respondData(it)
                        }

                        call.respondJSON("Post not found", status = HttpStatusCode.NotFound)
                    }
                }

                route("/report-unable-to-contact")
                {
                    post {
                        val data = call.receive<PostItemUnableToContactReportDto>()

                        val tokenSet = authService.getTokenSet(call)
                            ?: return@post call.respondJSON("Unauthorized", HttpStatusCode.Unauthorized, "unauthorized")
                        val remoteHost = requestRemoteHost(call)
                        val limiterKey = mutationRateLimitKey(tokenSet.discordId, remoteHost)
                        if (!mutationRateLimiter.isAllowed(limiterKey)) {
                            logger.warn("Rate limit exceeded for unable-to-contact report by user {} from {}", tokenSet.discordId, remoteHost)
                            return@post call.respondJSON(
                                text = "Rate limit exceeded",
                                status = HttpStatusCode.TooManyRequests,
                                code = "rate_limit_exceeded",
                            )
                        }

                        service.incrementUnableToContactCount(data.id)?.let {
                            logger.info("Incremented unable-to-contact count for post {} by reporter {}", it.id, tokenSet.discordId)
                            return@post call.respondData(it)
                        }

                        call.respondJSON("Post not found", status = HttpStatusCode.NotFound)
                    }
                }
            }
        }
    }
}

fun getFilterFromParameters(params: Parameters): List<Bson> {
    val filters = mutableListOf<Bson>(Filters.eq(PostItem::deletedAt.name, null))

    params["jamId"]?.also { filters.add(Filters.eq(PostItem::jamId.name, it)) }

    params["description"]?.split(',')
        ?.filter(String::isNotBlank) // Filter out empty `&description=`
        ?.map { it.trim() }
        // The regex is the easiest way to check if a description contains a given substring
        ?.forEach { filters.add(Filters.regex(PostItem::description.name, escape(it), "i")) }

    val skillsPossessedSearchMode = params["skillsPossessedSearchMode"] ?: "and"
    params["skillsPossessed"]?.split(',')
        ?.filter(String::isNotBlank) // Filter out empty `&skillsPossessed=`
        ?.mapNotNull { enumFromStringSafe<Skills>(it) }
        ?.map { Filters.eq(PostItem::skillsPossessed.name, it.name) }
        ?.takeIf { it.isNotEmpty() }
        ?.let { if (skillsPossessedSearchMode == "and") Filters.and(it) else Filters.or(it) }
        ?.let(filters::add)

    val skillsSoughtSearchMode = params["skillsSoughtSearchMode"] ?: "and"
    params["skillsSought"]?.split(',')
        ?.filter(String::isNotBlank) // Filter out empty `&skillsSought=`
        ?.mapNotNull { enumFromStringSafe<Skills>(it) }
        ?.map { Filters.eq(PostItem::skillsSought.name, it.name) }
        ?.takeIf { it.isNotEmpty() }
        ?.let { if (skillsSoughtSearchMode == "and") Filters.and(it) else Filters.or(it) }
        ?.let(filters::add)

    params["tools"]?.split(',')
        ?.filter(String::isNotBlank) // Filter out empty `&tools=`
        ?.mapNotNull { enumFromStringSafe<Tools>(it) }
        ?.map { Filters.eq(PostItem::preferredTools.name, it.name) }
        ?.let(filters::addAll)

    params["languages"]?.split(',')
        ?.filter(String::isNotBlank) // Filter out empty `&languages=`
        ?.map { Filters.eq(PostItem::languages.name, it) }
        ?.takeIf { it.isNotEmpty() }
        ?.let { filters.add(Filters.or(it)) }

    params["availability"]?.split(',')
        ?.filter(String::isNotBlank) // Filter out empty `&availability=`
        ?.mapNotNull { enumFromStringSafe<Availability>(it) }
        ?.map { Filters.eq(PostItem::availability.name, it.name) }
        ?.takeIf { it.isNotEmpty() }
        // Availabilities are mutually exclusive, so treat it as inclusion search
        ?.let { filters.add(Filters.or(it)) }

    // If no timezones sent, lack of filters will search all timezones
    if (params["timezoneStart"] != null && params["timezoneEnd"] != null) {
        val timezoneStart = params["timezoneStart"]?.toIntOrNull()
        val timezoneEnd = params["timezoneEnd"]?.toIntOrNull()

        if (timezoneStart == null || timezoneEnd == null || timezoneStart !in -12..12 || timezoneEnd !in -12..12) {
            return filters
        }

        val timezones: MutableList<Int> = mutableListOf()
        if (timezoneStart == timezoneEnd) {
            timezones.add(timezoneStart)
        } else if (timezoneStart < timezoneEnd) {
            // UTC-2 -> UTC+2 should be: [-2, -1, 0, 1, 2]
            timezones.addAll((timezoneStart..timezoneEnd))
        } else {
            // UTC+9 -> UTC-9 should be: [9, 10, 11, 12, -12, -11, -10, -9]
            timezones.addAll((timezoneStart..12))
            timezones.addAll((-12..timezoneEnd))
        }

        // Add all timezone searches as eq checks
        // It's brute force, but easier to confirm
        timezones
            .map { Filters.eq(PostItem::timezoneOffsets.name, it) }
            .takeIf { it.isNotEmpty() }
            ?.let { filters.add(Filters.or(it)) }
    }

    return filters
}

fun getSortFromParameters(params: Parameters): Bson {
    val sortByFieldName = params["sortBy"]?.takeIf { it in ALLOWED_SORT_FIELDS } ?: "createdAt"
    return when (params["sortDir"]) {
        "asc" -> Sorts.ascending(sortByFieldName)
        else -> Sorts.descending(sortByFieldName)
    }
}

fun isSafePortfolioUrl(url: String): Boolean {
    if (url.length > 512 || url.any { it.isWhitespace() }) {
        return false
    }

    val parsed = try {
        URI(url)
    } catch (_: Exception) {
        return false
    }

    val scheme = parsed.scheme?.lowercase()
    if (scheme !in setOf("http", "https")) {
        return false
    }

    if (parsed.host.isNullOrBlank() || parsed.userInfo != null) {
        return false
    }

    // Intentionally strict for now: only protocol + host + optional path.
    return parsed.query == null && parsed.fragment == null
}
