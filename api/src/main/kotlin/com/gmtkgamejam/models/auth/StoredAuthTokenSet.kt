package com.gmtkgamejam.models.auth

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import org.bson.BsonDateTime
import org.bson.codecs.kotlinx.BsonDecoder
import org.bson.codecs.kotlinx.BsonEncoder
import java.util.*

@OptIn(ExperimentalSerializationApi::class)
object DateAsBsonDateTimeSerializer : KSerializer<Date> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("DateAsBsonDateTime", PrimitiveKind.LONG)

    override fun serialize(encoder: Encoder, value: Date) {
        if (encoder is BsonEncoder) {
            encoder.encodeBsonValue(BsonDateTime(value.time))
        } else {
            encoder.encodeLong(value.time)
        }
    }

    override fun deserialize(decoder: Decoder): Date {
        return if (decoder is BsonDecoder) {
            Date(decoder.decodeBsonValue().asDateTime().value)
        } else {
            Date(decoder.decodeLong())
        }
    }
}

@Serializable
data class StoredAuthTokenSet(
    val idHash: String,
    val discordIdHash: String,
    @Serializable(with = DateAsBsonDateTimeSerializer::class)
    val createdAt: Date,
    val payload: String,
    val iv: String,
)
