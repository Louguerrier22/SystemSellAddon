package ca.l1cked.systemselladdon.sell

import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EnchantmentPricingTest {
    @Test
    fun `exponential level scaling multiplies enchantment base worth by level multiplier`() {
        val config = YamlConfiguration().apply {
            set("enchantment-worth.enabled", true)
            set("enchantment-worth.default-base-worth", 50.0)
            set("enchantment-worth.level-scaling", "exponential")
            set("enchantment-worth.level-multiplier", 1.5)
            set("enchantment-worth.enchants.sharpness", 100.0)
        }

        // Sharpness I = 100 * 1.5^0 = 100
        assertEquals(100.0, EnchantmentPricing.calculateBonus(config, mapOf("sharpness" to 1), isBook = false), 1e-6)
        // Sharpness III = 100 * 1.5^2 = 225
        assertEquals(225.0, EnchantmentPricing.calculateBonus(config, mapOf("sharpness" to 3), isBook = false), 1e-6)
        // Unknown enchant falls back to default-base-worth (50 * 1.5^1 = 75)
        assertEquals(75.0, EnchantmentPricing.calculateBonus(config, mapOf("bane_of_arthropods" to 2), isBook = false), 1e-6)
    }

    @Test
    fun `per-enchant section overrides base worth and level multiplier and applies book multiplier`() {
        val config = YamlConfiguration().apply {
            set("enchantment-worth.enabled", true)
            set("enchantment-worth.default-base-worth", 50.0)
            set("enchantment-worth.level-scaling", "exponential")
            set("enchantment-worth.level-multiplier", 1.5)
            set("enchantment-worth.book-multiplier", 1.2)
            set("enchantment-worth.enchants.fortune.base", 200.0)
            set("enchantment-worth.enchants.fortune.level-multiplier", 2.0)
        }

        // Fortune III = 200 * 2.0^2 = 800; book-multiplier 1.2 -> 960
        assertEquals(960.0, EnchantmentPricing.calculateBonus(config, mapOf("fortune" to 3), isBook = true), 1e-6)
    }

    @Test
    fun `linear and flat scaling modes and disabled flag work as configured`() {
        val linear = YamlConfiguration().apply {
            set("enchantment-worth.enabled", true)
            set("enchantment-worth.default-base-worth", 40.0)
            set("enchantment-worth.level-scaling", "linear")
            set("enchantment-worth.level-multiplier", 1.25)
        }
        // 40 * 3 * 1.25 = 150
        assertEquals(150.0, EnchantmentPricing.calculateBonus(linear, mapOf("unbreaking" to 3), isBook = false), 1e-6)

        val flat = YamlConfiguration().apply {
            set("enchantment-worth.enabled", true)
            set("enchantment-worth.default-base-worth", 100.0)
            set("enchantment-worth.level-scaling", "flat")
            set("enchantment-worth.level-multiplier", 25.0)
        }
        // 100 + (4 - 1) * 25 = 175
        assertEquals(175.0, EnchantmentPricing.calculateBonus(flat, mapOf("protection" to 4), isBook = false), 1e-6)

        flat.set("enchantment-worth.enabled", false)
        assertEquals(0.0, EnchantmentPricing.calculateBonus(flat, mapOf("protection" to 4), isBook = false), 1e-6)
    }
}
