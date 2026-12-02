package com.tamerslab.hardware.vpet.write

import com.tamerslab.hardware.vpet.VpetModel

/**
 * Builds the commands a *validated* write protocol needs for one target model.
 *
 * **Contract:** an implementation may only be written after the protocol is documented and
 * verified for that model (see `analysis/vpet-rea/WRITE_RESEARCH.md`). No implementation ships
 * today, so [VpetWriteSession] rejects every write with [VpetWriteResult.Unsupported] before a
 * single byte leaves the app.
 *
 * Read DigiROMs (`V2-…`, `C1-…`, `C2-…`) and the `"0"` stop command are **not** valid write
 * commands and must not be returned here.
 */
interface VpetWriteEncoder {
    /**
     * Returns the ordered commands to transmit to [targetModel], or an empty list when this
     * profile cannot be encoded for that device.
     */
    fun encode(profile: VpetTransferProfile, targetModel: VpetModel): List<String>
}
