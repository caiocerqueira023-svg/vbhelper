package com.tamerslab.transfer.vpet.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import com.tamerslab.domain.device_data.DigimonIndividual
import com.tamerslab.domain.vpet.VpetProfile

/**
 * Room sidecar that persists the original V-Pet read behind an imported partner (schema 61).
 *
 * One profile per individual: [individualId] is both the primary key and the cascade foreign key
 * to [DigimonIndividual], so deleting a partner removes its provenance. Column names mirror the
 * domain property names, like the other sidecar entities in this project.
 */
@Entity(
    tableName = "vpet_profile",
    foreignKeys = [
        ForeignKey(
            entity = DigimonIndividual::class,
            parentColumns = ["individualId"],
            childColumns = ["individualId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class VpetProfileEntity(
    @PrimaryKey val individualId: String,
    val sourceModelKey: String,
    val sourceModelLabel: String,
    val sourceVersion: Int,
    val sourceIndex: Int,
    val decodedName: String?,
    val stage: Int?,
    val attribute: Int?,
    val power: Int?,
    val payloadHex: String,
    val readAtMillis: Long,
    val profileFormatVersion: Int = 1,
)

/** Converts the persisted sidecar row to the pure domain profile. */
fun VpetProfileEntity.toDomain(): VpetProfile = VpetProfile(
    individualId = individualId,
    sourceModelKey = sourceModelKey,
    sourceModelLabel = sourceModelLabel,
    sourceVersion = sourceVersion,
    sourceIndex = sourceIndex,
    decodedName = decodedName,
    stage = stage,
    attribute = attribute,
    power = power,
    payloadHex = payloadHex,
    readAtMillis = readAtMillis,
    profileFormatVersion = profileFormatVersion,
)

/** Converts a domain profile to its Room row. */
fun VpetProfile.toEntity(): VpetProfileEntity = VpetProfileEntity(
    individualId = individualId,
    sourceModelKey = sourceModelKey,
    sourceModelLabel = sourceModelLabel,
    sourceVersion = sourceVersion,
    sourceIndex = sourceIndex,
    decodedName = decodedName,
    stage = stage,
    attribute = attribute,
    power = power,
    payloadHex = payloadHex,
    readAtMillis = readAtMillis,
    profileFormatVersion = profileFormatVersion,
)
