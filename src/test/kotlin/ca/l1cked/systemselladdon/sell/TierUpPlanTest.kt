package ca.l1cked.systemselladdon.sell

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TierUpPlanTest {
    private val defaults: (String, String) -> String = { _, default -> default }
    private fun configured(vararg values: Pair<String, String>): (String, String) -> String {
        val map = values.toMap()
        return { path, default -> map[path] ?: default }
    }

    private val crops = TierUp("&eCROPS", 1.0, 1.1, maxed = false)

    @Test
    fun `no tier reached means no celebration`() {
        assertNull(planTierUp(emptyList(), defaults))
    }

    @Test
    fun `one category shows where it came from and where it landed`() {
        val plan = planTierUp(listOf(crops.copy(to = 1.3)), defaults)!!
        assertEquals("&a&lTIER UP!", plan.title)
        assertEquals("&eCROPS &7x${tierNumber(1.0)} &8\u00bb &a&lx${tierNumber(1.3)}", plan.subtitle)
        assertEquals("entity.player.levelup", plan.sound)
    }

    @Test
    fun `several categories share one celebration`() {
        val plan = planTierUp(listOf(crops, crops.copy(categoryName = "&bORES")), defaults)!!
        assertEquals("&f2 &7categories upgraded", plan.subtitle)
    }

    @Test
    fun `reaching the last tier is a bigger moment`() {
        val plan = planTierUp(listOf(crops, crops.copy(maxed = true)), defaults)!!
        assertEquals("&6&lMAX TIER!", plan.title)
        assertEquals("ui.toast.challenge_complete", plan.sound)
        assertEquals(true, plan.maxed)
    }

    @Test
    fun `max tier means no further upgrade is possible`() {
        fun climb(steps: Int) = (1..steps).fold(1.0) { multiplier, _ -> multiplier + 0.1 }
        assertEquals(true, isMaxTier(climb(20), 3.0))
        // 40 steps drift to just under 5.0, so one more upgrade still happens.
        assertEquals(false, isMaxTier(climb(40), 5.0))
        assertEquals(true, isMaxTier(climb(41), 5.0))
    }

    @Test
    fun `disabled turns the celebration off`() {
        assertNull(planTierUp(listOf(crops), configured("tier-up.enabled" to "false")))
    }

    @Test
    fun `a mistyped sound name falls back instead of throwing in game`() {
        val plan = planTierUp(listOf(crops), configured("tier-up.sound" to "Not A Sound!"))!!
        assertEquals("entity.player.levelup", plan.sound)
    }

    @Test
    fun `an enum style or blank sound is handled`() {
        assertEquals("", planTierUp(listOf(crops), configured("tier-up.sound" to ""))!!.sound)
        assertEquals(
            "minecraft:block.note_block.pling",
            planTierUp(listOf(crops), configured("tier-up.sound" to "minecraft:block.note_block.pling"))!!.sound,
        )
        assertEquals(
            "entity.player.levelup",
            planTierUp(listOf(crops), configured("tier-up.sound" to "ENTITY PLAYER"))!!.sound,
        )
    }
}
