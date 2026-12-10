package ca.l1cked.systemselladdon.sell

/** One category's climb in a single sale, however many tiers it covered. */
data class TierUp(val categoryName: String, val from: Double, val to: Double, val maxed: Boolean)

data class TierUpPlan(val title: String, val subtitle: String, val sound: String, val maxed: Boolean)

private val SOUND_KEY = Regex("([a-z0-9._-]+:)?[a-z0-9/._-]+")

/** Mirrors the upgrade loop's `multiplier < cap`, so MAX is never announced while another tier remains. */
fun isMaxTier(multiplier: Double, cap: Double): Boolean = multiplier >= cap

fun tierNumber(value: Double): String = String.format("%.1f", value)

/**
 * One celebration per sale, so several tier-ups never stack titles or sounds.
 * Defaults live here because existing servers' config.yml has none of these keys.
 */
fun planTierUp(ups: List<TierUp>, text: (path: String, default: String) -> String): TierUpPlan? {
    if (ups.isEmpty() || !text("tier-up.enabled", "true").toBoolean()) return null
    val maxed = ups.any { it.maxed }
    val single = ups.singleOrNull()

    val title = if (maxed) {
        text("messages.tier-up-title-max", "&6&lMAX TIER!")
    } else {
        text("messages.tier-up-title", "&a&lTIER UP!")
    }
    val subtitle = if (single != null) {
        text("messages.tier-up-subtitle", "%category% &7x%previous% &8\u00bb &a&lx%multiplier%")
            .replace("%category%", single.categoryName)
            .replace("%previous%", tierNumber(single.from))
            .replace("%multiplier%", tierNumber(single.to))
    } else {
        text("messages.tier-up-subtitle-many", "&f%count% &7categories upgraded")
            .replace("%count%", ups.size.toString())
    }

    val defaultSound = if (maxed) "ui.toast.challenge_complete" else "entity.player.levelup"
    val configured = text(if (maxed) "tier-up.max-sound" else "tier-up.sound", defaultSound)
    // An invalid key throws inside playSound.
    val sound = if (configured.isEmpty() || SOUND_KEY.matches(configured)) configured else defaultSound

    return TierUpPlan(title, subtitle, sound, maxed)
}
