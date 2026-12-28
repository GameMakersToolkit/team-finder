package com.gmtkgamejam

import io.ktor.server.config.*

class Config(private val config: ApplicationConfig) {

    /**
     * Get property string value
     */
    fun getString(key: String): String = config.property(key).getString()

    /**
     * Get optional property string value
     */
    fun getStringOrNull(key: String): String? = config.propertyOrNull(key)?.getString()

    /**
     * Get property list value
     */
    // getList() doesn't parse comma-separated lists for some reason. eugh.
    fun getList(key: String): List<String> = config.property(key).getString().split(",")
}
