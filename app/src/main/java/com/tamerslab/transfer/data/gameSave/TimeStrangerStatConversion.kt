package com.tamerslab.transfer.data.gameSave

import com.tamerslab.gamesave.NativeStatParameters
import com.tamerslab.gamesave.ObservedDigimon
import com.tamerslab.gamesave.WorldDsStatConversion

/**
 * Authored, versioned VBHelper <-> Time Stranger stat policy.
 *
 * Time Stranger stores the final displayed stats (base + growth + training + bonuses) together
 * with level, EXP and the two progression extras (talent, bond). Its own bands are much wider than
 * the NDS titles, so they are versioned separately and clamped to the app training bands.
 */
object TimeStrangerStatConversion {
    const val VERSION = 1
    const val POLICY = "time-stranger-stat-v1"
    const val EXP_CHANNELS = 1

    data class NativeStats(
        val level: Int,
        val talent: Int,
        val hp: Int,
        val maxHp: Int,
        val mp: Int,
        val maxMp: Int,
        val attack: Int,
        val defense: Int,
        val spirit: Int,
        val speed: Int,
        val expTotal: Long,
    ) {
        init {
            require(level in 1..99)
            require(talent in 0..200)
            require(maxHp >= 1 && hp in 0..maxHp)
            require(maxMp >= 0 && mp in 0..maxMp)
            require(attack >= 0 && defense >= 0 && spirit >= 0 && speed >= 0)
        }
    }

    fun nativeStats(record: ObservedDigimon): NativeStats? {
        val parameters: NativeStatParameters = record.nativeParameters ?: return null
        if (parameters.expCounters.size != EXP_CHANNELS) return null
        return runCatching {
            NativeStats(record.level, parameters.aptitude, parameters.hp, parameters.maxHp,
                parameters.mp, parameters.maxMp, parameters.attack, parameters.defense,
                parameters.spirit, parameters.speed, record.totalExp ?: parameters.expCounters.sum())
        }.getOrNull()
    }

    /** Level and talent stay direct; HP/ATK/DEF map into the app training bands. */
    fun toApp(native: NativeStats, app: WorldDsStatConversion.AppStats): WorldDsStatConversion.ConvertedAppStats {
        val hp = unscale(native.maxHp, TS_HP_MIN, TS_HP_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX)
        val bp = unscale(native.defense, TS_COMBAT_MIN, TS_COMBAT_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX)
        val ap = unscale(native.attack, TS_COMBAT_MIN, TS_COMBAT_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX)
        val spiritBase = ((hp * 20 + bp * 30 + ap * 50) / 100).coerceIn(1, TS_SPIRIT_MAX)
        val spirit = unscale(native.spirit, TS_COMBAT_MIN, TS_COMBAT_MAX, 1, TS_SPIRIT_MAX)
        val mood = if (spiritBase <= 0) 50 else
            (((spirit.toLong() * 100 / spiritBase) - 75) * 2).toInt().coerceIn(VB_MOOD_MIN, VB_MOOD_MAX)
        return WorldDsStatConversion.ConvertedAppStats(
            trainingHp = (hp - app.baseHp).coerceIn(0, VB_TRAINING_MAX),
            trainingBp = (bp - app.baseBp).coerceIn(0, VB_TRAINING_MAX),
            trainingAp = (ap - app.baseAp).coerceIn(0, VB_TRAINING_MAX),
            vitalPoints = vitalPointsForLevel(native.level),
            mood = mood,
            trophies = 0,
            wins = 0,
            losses = 0,
            activityLevel = 0,
            derivedMp = unscale(native.maxMp, TS_MP_MIN, TS_MP_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX),
            derivedSpeed = unscale(native.speed, TS_COMBAT_MIN, TS_COMBAT_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX),
            aptitude = native.talent.coerceIn(0, 99),
        )
    }

    fun applyDelta(previous: NativeStats, current: NativeStats, app: WorldDsStatConversion.AppStats):
        WorldDsStatConversion.AppStats = app.copy(
        vitalPoints = (app.vitalPoints + vitalPointsForLevel(current.level) - vitalPointsForLevel(previous.level))
            .coerceIn(VB_VITAL_MIN, VB_VITAL_MAX),
        trainingHp = (app.trainingHp + hpValue(current) - hpValue(previous)).coerceIn(0, VB_TRAINING_MAX),
        trainingBp = (app.trainingBp + bpValue(current) - bpValue(previous)).coerceIn(0, VB_TRAINING_MAX),
        trainingAp = (app.trainingAp + apValue(current) - apValue(previous)).coerceIn(0, VB_TRAINING_MAX),
    )

    fun hpValue(native: NativeStats): Int = unscale(native.maxHp, TS_HP_MIN, TS_HP_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX)
    fun bpValue(native: NativeStats): Int = unscale(native.defense, TS_COMBAT_MIN, TS_COMBAT_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX)
    fun apValue(native: NativeStats): Int = unscale(native.attack, TS_COMBAT_MIN, TS_COMBAT_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX)

    fun vitalPointsForLevel(level: Int): Int =
        (((level.coerceIn(1, 99) - 1).toLong() * (VB_VITAL_MAX - VB_VITAL_MIN) + 98 / 2) / 98).toInt()

    fun levelForVitalPoints(vitalPoints: Int): Int =
        (1 + ((vitalPoints.coerceIn(VB_VITAL_MIN, VB_VITAL_MAX).toLong() * 98 + (VB_VITAL_MAX - VB_VITAL_MIN) / 2) /
            (VB_VITAL_MAX - VB_VITAL_MIN))).toInt()

    private const val VB_HEALTH_MIN = 1
    private const val VB_HEALTH_MAX = 1000
    private const val VB_VITAL_MIN = 0
    private const val VB_VITAL_MAX = 9999
    private const val VB_MOOD_MIN = 0
    private const val VB_MOOD_MAX = 100
    private const val VB_TRAINING_MAX = 999
    private const val TS_HP_MIN = 1
    private const val TS_HP_MAX = 999_999
    private const val TS_MP_MIN = 0
    private const val TS_MP_MAX = 99_999
    private const val TS_COMBAT_MIN = 1
    private const val TS_COMBAT_MAX = 99_999
    private const val TS_SPIRIT_MAX = 99_999

    private fun scale(value: Int, sourceMin: Int, sourceMax: Int, targetMin: Int, targetMax: Int): Int {
        val source = value.coerceIn(sourceMin, sourceMax).toLong()
        val sourceRange = (sourceMax - sourceMin).toLong()
        val numerator = (source - sourceMin) * (targetMax - targetMin)
        return (targetMin + (numerator + sourceRange / 2) / sourceRange).toInt()
    }

    private fun unscale(value: Int, sourceMin: Int, sourceMax: Int, targetMin: Int, targetMax: Int): Int =
        scale(value, sourceMin, sourceMax, targetMin, targetMax)
}
