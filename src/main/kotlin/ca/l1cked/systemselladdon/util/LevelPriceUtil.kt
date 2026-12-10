package ca.l1cked.systemselladdon.util

import org.bukkit.configuration.file.FileConfiguration
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

object LevelPriceUtil {
    private const val MODE_LIST = "list"
    private const val MODE_FORMULA = "formula"
    private const val EPSILON = 1e-9

    fun getMaxLevels(config: FileConfiguration): Int {
        return if (getMode(config) == MODE_FORMULA) {
            config.getInt("level-prices.max-levels", 20).coerceAtLeast(1)
        } else {
            val list = getList(config)
            if (list.isNotEmpty()) list.size else 1
        }
    }

    fun getBaseMultiplier(config: FileConfiguration): Double =
        config.getDouble("settings.base-multiplier", 1.0)

    fun getMultiplierIncrement(config: FileConfiguration): Double =
        config.getDouble("settings.multiplier-increment", 0.1)

    fun getMaxMultiplier(config: FileConfiguration): Double =
        config.getDouble("settings.max-multiplier", 3.0)

    /**
     * Authoritative number of upgrade steps from base-multiplier up to max-multiplier,
     * bounded by list size in list mode and free of IEEE-754 rounding drift.
     */
    fun getEffectiveMaxLevels(config: FileConfiguration): Int {
        val base = getBaseMultiplier(config)
        val increment = getMultiplierIncrement(config)
        val maxMult = getMaxMultiplier(config)
        if (increment <= 0.0 || maxMult <= base + EPSILON) return 0
        val capLevels = floor((maxMult - base) / increment + EPSILON).toInt().coerceAtLeast(0)
        return if (getMode(config) == MODE_LIST) {
            val list = getList(config)
            if (list.isNotEmpty()) min(capLevels, list.size) else capLevels
        } else {
            capLevels
        }
    }

    fun clampMultiplier(config: FileConfiguration, value: Double): Double {
        val maxMult = getMaxMultiplier(config)
        val rounded = round(value * 1_000_000.0) / 1_000_000.0
        return if (rounded + EPSILON >= maxMult) maxMult else rounded
    }

    fun multiplierForLevel(config: FileConfiguration, levelIndex: Int): Double {
        val base = getBaseMultiplier(config)
        val increment = getMultiplierIncrement(config)
        return clampMultiplier(config, base + (levelIndex + 1) * increment)
    }

    fun getPriceForLevel(config: FileConfiguration, level: Int): Double {
        val safeLevel = max(0, level)
        return if (getMode(config) == MODE_FORMULA) {
            val base = config.getDouble("level-prices.formula.base", 25000.0)
            val growth = config.getDouble("level-prices.formula.growth", 1.6)
            val exponent = config.getDouble("level-prices.formula.exponent", 1.0)
            val addPerLevel = config.getDouble("level-prices.formula.add-per-level", 0.0)
            val minValue = config.getDouble("level-prices.formula.min", 0.0)
            val maxValue = config.getDouble("level-prices.formula.max", Double.MAX_VALUE)
            val raw = base * growth.pow(safeLevel.toDouble() * exponent) + (addPerLevel * safeLevel)
            raw.coerceIn(minValue, maxValue)
        } else {
            val list = getList(config)
            if (list.isNotEmpty()) {
                list[min(safeLevel, list.size - 1)]
            } else {
                500000.0
            }
        }
    }

    private fun getMode(config: FileConfiguration): String =
        config.getString("level-prices.mode", MODE_LIST)?.lowercase() ?: MODE_LIST

    private fun getList(config: FileConfiguration): List<Double> {
        val list = config.getDoubleList("level-prices.list")
        if (list.isNotEmpty()) return list
        return config.getDoubleList("level-prices")
    }
}
