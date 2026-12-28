package com.gmtkgamejam

import com.gmtkgamejam.errors.ApiError
import com.gmtkgamejam.errors.ErrorEnvelope
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import kotlinx.serialization.Serializable

@Serializable
data class DataEnvelope<T>(
    val data: T,
)

suspend inline fun <reified T> ApplicationCall.respondData(
    data: T,
    status: HttpStatusCode = HttpStatusCode.OK,
) {
    respond(status, DataEnvelope(data))
}

suspend fun ApplicationCall.respondJSON(
    text: String,
    status: HttpStatusCode = HttpStatusCode.BadRequest,
    code: String = "request_error",
    details: Map<String, String>? = null,
) {
    respond(status, ErrorEnvelope(ApiError(code, text, details)))
}
