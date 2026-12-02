package com.tamerslab.domain.vpet

/**
 * Provenance sidecar for a partner imported from a decoded V-Pet read (PLAN.md P1).
 *
 * The profile keeps the original read that produced the partner: the model/version/index the
 * device reported, the decoder fields exactly as decoded (null when the protocol has no value)
 * and the raw payload hex. [individualId] is both the owner partner and the primary key, so a
 * profile can never exist without its individual.
 *
 * [profileFormatVersion] versions this sidecar independently from the Room schema, so provenance
 * fields can be added later without rewriting already stored profiles.
 */
data class VpetProfile(
    val individualId: String,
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

/**
 * Maps one decoded read to the provenance profile of [individualId].
 *
 * Pure mapping: integrity is validated by the import policy before a partner is created, so this
 * function deliberately does not re-check [VpetReadSnapshot.valid] and copies every field verbatim
 * (including nulls).
 */
fun VpetReadSnapshot.toProfile(individualId: String): VpetProfile = VpetProfile(
    individualId = individualId,
    sourceModelKey = modelKey,
    sourceModelLabel = modelLabel,
    sourceVersion = version,
    sourceIndex = index,
    decodedName = name,
    stage = stage,
    attribute = attribute,
    power = power,
    payloadHex = payloadHex,
    readAtMillis = readAtMillis,
)
