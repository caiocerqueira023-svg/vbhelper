package com.tamerslab.transfer.data.gameSave

import com.tamerslab.gamesave.NativeStatParameters
import com.tamerslab.gamesave.ObservedDigimon
import com.tamerslab.gamesave.WorldDsStatConversion

/**
 * Authored, versioned VBHelper <-> Cyber Sleuth Complete Edition stat policy.
 *
 * Cyber Sleuth stores the displayed maxima directly (maxHP is stored as display/10), with level,
 * EXP, ABI and CAM alongside. Its bands are wider than the NDS titles; the app training fields are
 * mapped into the usual WB 1..1000 range.
 */
object CyberSleuthStatConversion {
    const val VERSION = 1
    const val POLICY = "cyber-sleuth-stat-v1"
    const val EXP_CHANNELS = 1

    data class NativeStats(
        val level: Int,
        val abi: Int,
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

    fun toApp(native: NativeStats, app: WorldDsStatConversion.AppStats): WorldDsStatConversion.ConvertedAppStats {
        val hp = unscale(native.maxHp, CS_HP_MIN, CS_HP_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX)
        val bp = unscale(native.defense, CS_COMBAT_MIN, CS_COMBAT_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX)
        val ap = unscale(native.attack, CS_COMBAT_MIN, CS_COMBAT_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX)
        val spiritBase = ((hp * 20 + bp * 30 + ap * 50) / 100).coerceIn(1, CS_SPIRIT_MAX)
        val spirit = unscale(native.spirit, CS_COMBAT_MIN, CS_COMBAT_MAX, 1, CS_SPIRIT_MAX)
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
            derivedMp = unscale(native.maxMp, CS_MP_MIN, CS_MP_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX),
            derivedSpeed = unscale(native.speed, CS_COMBAT_MIN, CS_COMBAT_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX),
            aptitude = native.abi.coerceIn(0, 99),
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

    fun hpValue(native: NativeStats): Int = unscale(native.maxHp, CS_HP_MIN, CS_HP_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX)
    fun bpValue(native: NativeStats): Int = unscale(native.defense, CS_COMBAT_MIN, CS_COMBAT_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX)
    fun apValue(native: NativeStats): Int = unscale(native.attack, CS_COMBAT_MIN, CS_COMBAT_MAX, VB_HEALTH_MIN, VB_HEALTH_MAX)

    fun vitalPointsForLevel(level: Int): Int =
        (((level.coerceIn(1, 99) - 1).toLong() * (VB_VITAL_MAX - VB_VITAL_MIN) + 98 / 2) / 98).toInt()

    private const val VB_HEALTH_MIN = 1
    private const val VB_HEALTH_MAX = 1000
    private const val VB_VITAL_MIN = 0
    private const val VB_VITAL_MAX = 9999
    private const val VB_MOOD_MIN = 0
    private const val VB_MOOD_MAX = 100
    private const val VB_TRAINING_MAX = 999
    private const val CS_HP_MIN = 1
    private const val CS_HP_MAX = 999_999
    private const val CS_MP_MIN = 0
    private const val CS_MP_MAX = 99_999
    private const val CS_COMBAT_MIN = 1
    private const val CS_COMBAT_MAX = 99_999
    private const val CS_SPIRIT_MAX = 99_999

    private fun scale(value: Int, sourceMin: Int, sourceMax: Int, targetMin: Int, targetMax: Int): Int {
        val source = value.coerceIn(sourceMin, sourceMax).toLong()
        val sourceRange = (sourceMax - sourceMin).toLong()
        val numerator = (source - sourceMin) * (targetMax - targetMin)
        return (targetMin + (numerator + sourceRange / 2) / sourceRange).toInt()
    }

    private fun unscale(value: Int, sourceMin: Int, sourceMax: Int, targetMin: Int, targetMax: Int): Int =
        scale(value, sourceMin, sourceMax, targetMin, targetMax)
}
