package com.tamerslab.hardware.vpet.write

/**
 * Protocol-level view of one Digimon that was read from a V-Pet, shaped for a *future* write
 * back to a device.
 *
 * The recovered `lector.js` only implements read operations, so this type deliberately does not
 * carry anything that looks like a write command: it is provenance plus decoded fields plus the
 * raw read payload. The app maps its persisted `VpetProfile` onto this type, keeping
 * `hardware-vpet` independent from Room and from the app module.
 *
 * A read payload is **not** a restorable device image. It records what one transfer answered,
 * not every Digimon, item, egg, quest or clock value inside the device.
 */
data class VpetTransferProfile(
    /** Protocol wire key of the source device (`dm20`, `dmx`, `pen20`, `penz`, `dmc`, `penc`). */
    val sourceModelKey: String,
    val sourceModelLabel: String,
    /** Device version carried by the read response. */
    val sourceVersion: Int,
    /** Species number within the source device's table. */
    val sourceIndex: Int,
    val name: String?,
    val stage: Int?,
    val attribute: Int?,
    val power: Int?,
    /** Raw payload exactly as decoded from the read (space-separated 16-bit words). */
    val payloadHex: String,
    val readAtMillis: Long,
    /** Version of the persisted profile format this view was built from. */
    val profileFormatVersion: Int = 1,
) {
    /** True when the read identified a species number; a hidden species (index 0) has no identity. */
    val hasSpeciesIdentity: Boolean get() = sourceIndex > 0
}
