package ca.l1cked.systemselladdon.sell

import org.bukkit.Material
import org.bukkit.configuration.file.FileConfiguration
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.EnchantmentStorageMeta
import kotlin.math.max
import kotlin.math.pow

object EnchantmentPricing {
    const val SCALING_EXPONENTIAL = "exponential"
    const val SCALING_LINEAR = "linear"
    const val SCALING_FLAT = "flat"

    data class EnchantSpec(
        val key: String,
        val baseWorth: Double,
        val levelMultiplier: Double,
        val scaling: String,
    )

    fun isEnabled(config: FileConfiguration): Boolean =
        config.getBoolean("enchantment-worth.enabled", true)

    fun getScaling(config: FileConfiguration): String =
        config.getString("enchantment-worth.level-scaling", SCALING_EXPONENTIAL)?.lowercase() ?: SCALING_EXPONENTIAL

    fun getDefaultBaseWorth(config: FileConfiguration): Double =
        max(0.0, config.getDouble("enchantment-worth.default-base-worth", 50.0))

    fun getDefaultLevelMultiplier(config: FileConfiguration): Double =
        max(0.0, config.getDouble("enchantment-worth.level-multiplier", 1.5))

    fun getBookMultiplier(config: FileConfiguration): Double =
        max(0.0, config.getDouble("enchantment-worth.book-multiplier", 1.0))

    fun specFor(config: FileConfiguration, enchantKey: String): EnchantSpec {
        val normalized = enchantKey.lowercase()
        val defaultBase = getDefaultBaseWorth(config)
        val defaultMult = getDefaultLevelMultiplier(config)
        val scaling = getScaling(config)

        val section = config.getConfigurationSection("enchantment-worth.enchants")
        if (section != null && section.contains(normalized)) {
            val sub = section.getConfigurationSection(normalized)
            if (sub != null) {
                val base = max(0.0, sub.getDouble("base", defaultBase))
                val mult = max(0.0, sub.getDouble("level-multiplier", defaultMult))
                return EnchantSpec(normalized, base, mult, scaling)
            }
            val base = max(0.0, section.getDouble(normalized, defaultBase))
            return EnchantSpec(normalized, base, defaultMult, scaling)
        }
        return EnchantSpec(normalized, defaultBase, defaultMult, scaling)
    }

    fun worthForLevel(spec: EnchantSpec, level: Int): Double {
        if (level <= 0 || spec.baseWorth <= 0.0) return 0.0
        val raw = when (spec.scaling) {
            SCALING_LINEAR -> spec.baseWorth * level.toDouble() * spec.levelMultiplier
            SCALING_FLAT -> spec.baseWorth + (level - 1).toDouble() * spec.levelMultiplier
            else -> spec.baseWorth * spec.levelMultiplier.pow((level - 1).toDouble())
        }
        return if (raw.isFinite() && raw > 0.0) raw else 0.0
    }

    fun calculateBonus(config: FileConfiguration, enchants: Map<String, Int>, isBook: Boolean): Double {
        if (!isEnabled(config) || enchants.isEmpty()) return 0.0
        var total = 0.0
        for ((key, level) in enchants) {
            if (level <= 0) continue
            total += worthForLevel(specFor(config, key), level)
        }
        if (isBook) {
            total *= getBookMultiplier(config)
        }
        return if (total.isFinite() && total > 0.0) total else 0.0
    }

    fun extractEnchants(item: ItemStack): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for ((enchant, level) in item.enchantments) {
            if (level > 0) {
                val key = enchant.key.key.lowercase()
                out[key] = max(out[key] ?: 0, level)
            }
        }
        val meta = item.itemMeta
        if (meta is EnchantmentStorageMeta) {
            for ((enchant, level) in meta.storedEnchants) {
                if (level > 0) {
                    val key = enchant.key.key.lowercase()
                    out[key] = max(out[key] ?: 0, level)
                }
            }
        }
        return out
    }

    fun calculateItemBonus(config: FileConfiguration, item: ItemStack): Double {
        if (!isEnabled(config)) return 0.0
        val enchants = extractEnchants(item)
        if (enchants.isEmpty()) return 0.0
        return calculateBonus(config, enchants, isBook = item.type == Material.ENCHANTED_BOOK)
    }
}
