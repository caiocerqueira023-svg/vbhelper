package com.tamerslab.transfer.vpet.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * Persistence for the V-Pet provenance sidecar.
 *
 * The import writes [upsert] inside the same Room transaction that creates the partner, so a
 * failure here rolls the partner back instead of leaving an individual without provenance.
 */
@Dao
interface VpetProfileDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: VpetProfileEntity)

    @Query("SELECT * FROM vpet_profile WHERE individualId = :individualId")
    suspend fun find(individualId: String): VpetProfileEntity?

    /**
     * Imported partners that carry a provenance profile, newest read first.
     *
     * The join is the ownership filter: a profile row always belongs to the individual with the
     * same id. `originKind = 'IMPORTED'` keeps partners created by other flows out of the write
     * candidate list even if a profile row ever existed for them, and the ordering makes the
     * freshest reads appear first in the write panel.
     */
    @Query(
        "SELECT vpet_profile.* FROM vpet_profile " +
            "INNER JOIN DigimonIndividual ON DigimonIndividual.individualId = vpet_profile.individualId " +
            "WHERE DigimonIndividual.originKind = 'IMPORTED' " +
            "ORDER BY vpet_profile.readAtMillis DESC",
    )
    suspend fun importedProfiles(): List<VpetProfileEntity>

    @Query("DELETE FROM vpet_profile WHERE individualId = :individualId")
    suspend fun delete(individualId: String)
}
