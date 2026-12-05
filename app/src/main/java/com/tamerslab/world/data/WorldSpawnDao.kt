package com.tamerslab.world.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import com.tamerslab.domain.world.WorldSpawn
import com.tamerslab.dtos.WorldDtos
import kotlinx.coroutines.flow.Flow
import com.tamerslab.domain.world.WorldMovementState

@Dao
@RewriteQueriesToDropUnusedColumns
interface WorldSpawnDao {
    @Query("""UPDATE WorldSpawn SET latitude = :latitude, longitude = :longitude,
        homeLatitude = :latitude, homeLongitude = :longitude, wanderTargetLatitude = NULL,
        wanderTargetLongitude = NULL, movementState = 'HOME', denId = NULL, movementTick = :tick,
        nextDecisionTick = :tick WHERE id = :id
        AND NOT EXISTS(SELECT 1 FROM WorldParticipationClaim WHERE spawnId = :id)""")
    suspend fun relocateQuestTarget(id: Long, latitude: Double, longitude: Double, tick: Long): Int
    @Query("""UPDATE WorldSpawn SET expiresAt = :expiresAt
        WHERE expiresAt = 9223372036854775807 AND recruitmentState = 'WILD'
        AND EXISTS(SELECT 1 FROM QuestObjective WHERE targetIndividualId = WorldSpawn.individualId)
        AND NOT EXISTS(SELECT 1 FROM QuestObjective o JOIN QuestInstance q ON q.id = o.questId
            WHERE o.targetIndividualId = WorldSpawn.individualId AND o.progress < o.required AND q.state IN ('ACTIVE','READY'))""")
    suspend fun releaseFinishedQuestTargets(expiresAt: Long)
    @Insert
    suspend fun insert(spawn: WorldSpawn): Long

    @Query("SELECT COUNT(*) FROM WorldSpawn WHERE expiresAt > :now OR EXISTS(SELECT 1 FROM WorldParticipationClaim WHERE spawnId = WorldSpawn.id)")
    suspend fun countActive(now: Long): Int

    @Query("SELECT * FROM WorldSpawn WHERE expiresAt > :now OR EXISTS(SELECT 1 FROM WorldParticipationClaim WHERE spawnId = WorldSpawn.id) ORDER BY spawnedAt DESC")
    suspend fun getActiveSpawnsSync(now: Long): List<WorldSpawn>

    @Query("SELECT * FROM WorldSpawn WHERE individualId = :individualId LIMIT 1")
    suspend fun getByIndividualId(individualId: String): WorldSpawn?

    @Query("UPDATE WorldSpawn SET interacted = 1 WHERE id = :id")
    suspend fun markInteracted(id: Long)

    @Query("UPDATE WorldSpawn SET interacted = 1 WHERE individualId = :individualId")
    suspend fun markInteractedByIndividual(individualId: String)

    @Query("UPDATE WorldSpawn SET mood = :mood WHERE individualId = :individualId")
    suspend fun updateMood(individualId: String, mood: Int)

    @Query("""
        UPDATE WorldSpawn SET latitude=:latitude, longitude=:longitude,
            wanderTargetLatitude=:targetLatitude, wanderTargetLongitude=:targetLongitude,
            movementState=:state, movementTick=:tick, nextDecisionTick=:nextDecisionTick
        WHERE individualId=:id AND recruitmentState='WILD' AND movementTick <= :tick
    """)
    suspend fun checkpointMovement(id: String, latitude: Double, longitude: Double, targetLatitude: Double?, targetLongitude: Double?,
        state: WorldMovementState, tick: Long, nextDecisionTick: Long)

    @Query("UPDATE WorldSpawn SET ecosystemEmotion=MAX(-100,MIN(100,ecosystemEmotion+:delta)) WHERE individualId=:id")
    suspend fun adjustEcosystemEmotion(id: String, delta: Int)

    @Query("UPDATE WorldSpawn SET denId=:denId WHERE individualId=:id") suspend fun assignDen(id: String, denId: String)

    @Query("SELECT mood FROM WorldSpawn WHERE individualId = :individualId LIMIT 1")
    fun observeMoodByIndividualId(individualId: String): Flow<Int?>

    @Query("UPDATE WorldSpawn SET recruitmentState = :state, expiresAt = :expiresAt WHERE id = :id")
    suspend fun updateRecruitmentState(id: Long, state: String, expiresAt: Long)

    @Query("DELETE FROM WorldSpawn WHERE id = :id AND NOT EXISTS(SELECT 1 FROM WorldParticipationClaim WHERE spawnId = WorldSpawn.id)")
    fun deleteById(id: Long): Int

    @Query("DELETE FROM WorldSpawn WHERE expiresAt <= :now AND NOT EXISTS(SELECT 1 FROM WorldParticipationClaim WHERE spawnId = WorldSpawn.id)")
    suspend fun deleteExpired(now: Long)

    /**
     * Removes encounters that only have the neutral placeholder artwork. Those characters are app
     * data markers, not Digimon, and used to show up on the Radar as the placeholder's diamond.
     * [keepCardCharacterIds] are catalog species whose VB artwork ships in the app: their stored sprite
     * is the placeholder but the radar draws the bundled frames, so they stay.
     */
    @Query("""
        DELETE FROM WorldSpawn
        WHERE cardCharacterId IN (SELECT id FROM CardCharacter WHERE spriteId = -1)
          AND cardCharacterId NOT IN (:keepCardCharacterIds)
          AND NOT EXISTS(SELECT 1 FROM WorldParticipationClaim WHERE spawnId = WorldSpawn.id)
    """)
    suspend fun deletePlaceholderSpawns(keepCardCharacterIds: List<Long>): Int

    /**
     * Purges wild encounters the current encounter-pool rule would never create: catalog species
     * outside the app-baked VB set, and imported characters that are unidentified or belong to a
     * disabled card. Claimed, chatted and quest-target encounters are preserved.
     */
    @Query("""
        DELETE FROM WorldSpawn
        WHERE recruitmentState = 'WILD' AND interacted = 0
          AND NOT EXISTS(SELECT 1 FROM WorldParticipationClaim WHERE spawnId = WorldSpawn.id)
          AND NOT EXISTS(SELECT 1 FROM QuestObjective WHERE targetIndividualId = WorldSpawn.individualId)
          AND (
            EXISTS(SELECT 1 FROM CardCharacter cc WHERE cc.id = WorldSpawn.cardCharacterId
                AND cc.catalogSpeciesId IS NOT NULL AND cc.speciesId NOT IN (:bakedSpeciesIds))
            OR EXISTS(SELECT 1 FROM CardCharacter cc WHERE cc.id = WorldSpawn.cardCharacterId
                AND cc.cardId IS NOT NULL AND (cc.speciesId IS NULL
                    OR NOT EXISTS(SELECT 1 FROM Card c WHERE c.id = cc.cardId AND c.worldSpawnsEnabled = 1)))
          )
    """)
    suspend fun deleteUnsupportedWildSpawns(bakedSpeciesIds: List<String>): Int

    @Query(
        """
        SELECT
            ws.id AS id,
            ws.cardCharacterId AS cardCharacterId,
            ws.individualId AS individualId,
            ws.latitude AS latitude,
            ws.longitude AS longitude,
            ws.spawnedAt AS spawnedAt,
            ws.expiresAt AS expiresAt,
            ws.interacted AS interacted,
            ws.mood AS mood,
            ws.recruitmentState AS recruitmentState,
            ws.isFollowing AS isFollowing,
            cc.charaIndex AS charaIndex,
            cc.stage AS stage,
            cc.cardId AS cardId,
            COALESCE('dim' || printf('%03d', ca.cardId) || '_mon' || printf('%02d', cc.charaIndex + 1),
                'app_mon' || printf('%06d', cc.id)) AS externalCharacterId,
            cc.attribute AS attribute,
            cc.baseHp AS baseHp,
            cc.baseBp AS baseBp,
            cc.baseAp AS baseAp,
            COALESCE(ca.isBEm, 0) AS isBemCard,
            s.spriteIdle1 AS spriteIdle,
            s.spriteIdle2 AS spriteIdle2,
            s.spriteWalk1 AS spriteWalk,
            s.spriteWalk2 AS spriteWalk2,
            s.spriteRun1 AS spriteRun,
            s.spriteRun2 AS spriteRun2,
            s.width AS spriteWidth,
            s.height AS spriteHeight,
            sp.speciesName AS speciesName
        FROM WorldSpawn ws
        JOIN CardCharacter cc ON cc.id = ws.cardCharacterId
        LEFT JOIN Card ca ON ca.id = cc.cardId
        JOIN DisplaySprite s ON s.cardCharacterId = cc.id
        LEFT JOIN SpeciesProfile sp ON sp.cardCharacterId = cc.id
        WHERE (ws.expiresAt > :now OR EXISTS(SELECT 1 FROM WorldParticipationClaim WHERE spawnId = ws.id))
            AND ws.recruitmentState = 'WILD'
        ORDER BY ws.spawnedAt DESC
        """
    )
    fun getActiveSpawnsWithDetails(now: Long): Flow<List<WorldDtos.SpawnWithDetails>>

    @Query(
        """
        SELECT
            ws.id AS id,
            ws.cardCharacterId AS cardCharacterId,
            ws.individualId AS individualId,
            ws.latitude AS latitude,
            ws.longitude AS longitude,
            ws.spawnedAt AS spawnedAt,
            ws.expiresAt AS expiresAt,
            ws.interacted AS interacted,
            ws.mood AS mood,
            ws.recruitmentState AS recruitmentState,
            ws.isFollowing AS isFollowing,
            cc.charaIndex AS charaIndex,
            cc.stage AS stage,
            cc.cardId AS cardId,
            COALESCE('dim' || printf('%03d', ca.cardId) || '_mon' || printf('%02d', cc.charaIndex + 1),
                'app_mon' || printf('%06d', cc.id)) AS externalCharacterId,
            cc.attribute AS attribute,
            cc.baseHp AS baseHp,
            cc.baseBp AS baseBp,
            cc.baseAp AS baseAp,
            COALESCE(ca.isBEm, 0) AS isBemCard,
            s.spriteIdle1 AS spriteIdle,
            s.spriteIdle2 AS spriteIdle2,
            s.spriteWalk1 AS spriteWalk,
            s.spriteWalk2 AS spriteWalk2,
            s.spriteRun1 AS spriteRun,
            s.spriteRun2 AS spriteRun2,
            s.width AS spriteWidth,
            s.height AS spriteHeight,
            sp.speciesName AS speciesName
        FROM WorldSpawn ws
        JOIN CardCharacter cc ON cc.id = ws.cardCharacterId
        LEFT JOIN Card ca ON ca.id = cc.cardId
        JOIN DisplaySprite s ON s.cardCharacterId = cc.id
        LEFT JOIN SpeciesProfile sp ON sp.cardCharacterId = cc.id
        WHERE ws.recruitmentState = 'PENDING_RECRUITMENT'
        ORDER BY ws.spawnedAt DESC
        """
    )
    fun getPendingRecruitsWithDetails(): Flow<List<WorldDtos.SpawnWithDetails>>

    @Query(
        """
        SELECT
            ws.id AS id,
            ws.cardCharacterId AS cardCharacterId,
            ws.individualId AS individualId,
            ws.latitude AS latitude,
            ws.longitude AS longitude,
            ws.spawnedAt AS spawnedAt,
            ws.expiresAt AS expiresAt,
            ws.interacted AS interacted,
            ws.mood AS mood,
            ws.recruitmentState AS recruitmentState,
            ws.isFollowing AS isFollowing,
            cc.charaIndex AS charaIndex,
            cc.stage AS stage,
            cc.cardId AS cardId,
            COALESCE('dim' || printf('%03d', ca.cardId) || '_mon' || printf('%02d', cc.charaIndex + 1),
                'app_mon' || printf('%06d', cc.id)) AS externalCharacterId,
            cc.attribute AS attribute,
            cc.baseHp AS baseHp,
            cc.baseBp AS baseBp,
            cc.baseAp AS baseAp,
            COALESCE(ca.isBEm, 0) AS isBemCard,
            s.spriteIdle1 AS spriteIdle,
            s.spriteIdle2 AS spriteIdle2,
            s.spriteWalk1 AS spriteWalk,
            s.spriteWalk2 AS spriteWalk2,
            s.spriteRun1 AS spriteRun,
            s.spriteRun2 AS spriteRun2,
            s.width AS spriteWidth,
            s.height AS spriteHeight,
            sp.speciesName AS speciesName
        FROM WorldSpawn ws
        JOIN CardCharacter cc ON cc.id = ws.cardCharacterId
        LEFT JOIN Card ca ON ca.id = cc.cardId
        JOIN DisplaySprite s ON s.cardCharacterId = cc.id
        LEFT JOIN SpeciesProfile sp ON sp.cardCharacterId = cc.id
        WHERE ws.id = :spawnId
        """
    )
    suspend fun getSpawnById(spawnId: Long): WorldDtos.SpawnWithDetails?

}
