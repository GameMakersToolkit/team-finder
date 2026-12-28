package com.gmtkgamejam.routing

import com.gmtkgamejam.bot.DiscordBot
import com.gmtkgamejam.models.admin.BannedUser
import com.gmtkgamejam.models.admin.dtos.BanUnbanUserDto
import com.gmtkgamejam.models.admin.dtos.DeletePostDto
import com.gmtkgamejam.models.admin.dtos.ReportedUsersClearDto
import com.gmtkgamejam.models.posts.PostItem
import com.gmtkgamejam.respondData
import com.gmtkgamejam.respondJSON
import com.gmtkgamejam.services.AdminService
import com.gmtkgamejam.services.AuthService
import com.gmtkgamejam.services.JamService
import com.gmtkgamejam.services.PostService
import com.mongodb.client.model.Filters
import com.mongodb.client.model.Sorts
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.plugins.di.*

fun Application.configureAdminRouting() {

    val bot: DiscordBot by dependencies
    val authService: AuthService by dependencies
    val service: PostService by dependencies
    val adminService: AdminService by dependencies
    val jamService: JamService by dependencies

    routing {
        authenticate("auth-jwt-admin") {
            route("/{jamId}/admin") {
                route("/bot") {
                    get {
                        call.respondData(mapOf("message" to "build.general"), status = HttpStatusCode.OK)
                    }
                    post {
                        val jamId = call.parameters["jamId"]
                            ?: return@post call.respondJSON("Missing jamId", HttpStatusCode.BadRequest, "missing_jam_id")
                        bot.sendStatusMessageToPingChannel(jamId)
                        return@post call.respondData(mapOf("message" to "Status message sent"))
                    }
                }

                route("/reports") {
                    get {
                        val jamId = call.parameters["jamId"]
                            ?: return@get call.respondJSON("Missing jamId", HttpStatusCode.BadRequest, "missing_jam_id")
                        val filters = listOf(
                            Filters.eq(PostItem::jamId.name, jamId),
                            Filters.eq(PostItem::deletedAt.name, null),
                            Filters.gt(PostItem::reportCount.name, 0),
                        )
                        call.respondData(
                            service.getPosts(
                                Filters.and(filters),
                                Sorts.descending(PostItem::reportCount.name),
                                1
                            )
                        )
                    }
                    post("/clear") {
                        val jamId = call.parameters["jamId"]
                            ?: return@post call.respondJSON("Missing jamId", HttpStatusCode.BadRequest, "missing_jam_id")
                        val data = call.receive<ReportedUsersClearDto>()
                        service.clearReportCount(data.teamId, jamId)?.let {
                            return@post call.respondData(it)
                        }

                        call.respondJSON("Post not found", status = HttpStatusCode.NotFound)
                    }
                }
                route("/post") {
                    delete {
                        val jamId = call.parameters["jamId"]
                            ?: return@delete call.respondJSON("Missing jamId", HttpStatusCode.BadRequest, "missing_jam_id")
                        val data = call.receive<DeletePostDto>()
                        service.getPost(data.postId, jamId)
                            ?.takeIf { it.jamId == jamId }
                            ?.let {
                                service.deletePost(it)
                                return@delete call.respondData(it)
                            }

                        call.respondJSON("Post not found", status = HttpStatusCode.NotFound)
                    }
                }
                route("/jam") {
                    delete {
                        val jamId = call.parameters["jamId"]
                            ?: return@delete call.respondJSON("Missing jamId", HttpStatusCode.BadRequest, "missing_jam_id")

                        jamService.softDeleteJam(jamId)?.let {
                            return@delete call.respondData(it)
                        }

                        call.respondJSON("Jam not found", status = HttpStatusCode.NotFound)
                    }
                }
                route("/user") {
                    post("/ban") {
                        val data = call.receive<BanUnbanUserDto>()
                        val adminDiscordId = authService.getTokenSet(call)?.discordId
                            ?: return@post call.respondJSON("Unauthorized", HttpStatusCode.Unauthorized, "unauthorized")
                        val userToBan = BannedUser(data.discordId, adminDiscordId, null)
                        adminService.banUser(userToBan)
                        return@post call.respondData(mapOf("message" to "User banned"))
                    }
                    post("/unban") {
                        val data = call.receive<BanUnbanUserDto>()
                        val adminDiscordId = authService.getTokenSet(call)?.discordId
                            ?: return@post call.respondJSON("Unauthorized", HttpStatusCode.Unauthorized, "unauthorized")
                        val userToUnban = BannedUser(data.discordId, adminDiscordId, null)
                        adminService.unbanUser(userToUnban)
                        return@post call.respondData(mapOf("message" to "User unbanned"))
                    }
                }
            }
        }
    }
}
