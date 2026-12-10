package ca.l1cked.systemselladdon.gui

import ca.l1cked.systemselladdon.SystemSellAddonPlugin
import ca.l1cked.systemselladdon.category.Category
import ca.l1cked.systemselladdon.data.PlayerData
import ca.l1cked.systemselladdon.data.PlayerDataManagerDB
import ca.l1cked.systemselladdon.managers.GUIManager
import ca.l1cked.systemselladdon.managers.WorthOverlay
import ca.l1cked.systemselladdon.util.LevelPriceUtil
import org.bukkit.Material
import org.bukkit.Server
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.scheduler.BukkitScheduler
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.entity.PlayerMock
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class ProgressGUIPaginationTest {
    private lateinit var player: PlayerMock
    private lateinit var config: YamlConfiguration
    private lateinit var progressGUI: ProgressGUI

    @BeforeEach
    fun setUp() {
        val server = MockBukkit.mock()
        player = server.addPlayer()
        config = YamlConfiguration().apply {
            set("level-prices.mode", "formula")
            set("level-prices.max-levels", 20)
            set("level-prices.formula.base", 1000.0)
            set("level-prices.formula.growth", 1.5)
            set("settings.base-multiplier", 1.0)
            set("settings.multiplier-increment", 0.1)
            set("settings.max-multiplier", 5.0) // 40 levels -> 2 pages of 20
        }

        val plugin = mock(SystemSellAddonPlugin::class.java)
        val guiManager = GUIManager(plugin)
        val playerData = mock(PlayerDataManagerDB::class.java)
        val bukkitServer = mock(Server::class.java)

        `when`(playerData.getPlayerData(player.uniqueId)).thenReturn(PlayerData(player.uniqueId))
        `when`(bukkitServer.scheduler).thenReturn(mock(BukkitScheduler::class.java))
        `when`(plugin.config).thenReturn(config)
        `when`(plugin.server).thenReturn(bukkitServer)
        `when`(plugin.guiManager).thenReturn(guiManager)
        `when`(plugin.playerDataManager).thenReturn(playerData)
        `when`(plugin.worthOverlay).thenReturn(mock(WorthOverlay::class.java))

        progressGUI = ProgressGUI(plugin)
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    @Test
    fun `effective max levels follows max-multiplier cap without floating-point overshoot`() {
        assertEquals(40, LevelPriceUtil.getEffectiveMaxLevels(config))

        config.set("settings.max-multiplier", 3.0)
        assertEquals(20, LevelPriceUtil.getEffectiveMaxLevels(config))
        assertEquals(3.0, LevelPriceUtil.clampMultiplier(config, 2.9999999999999996 + 0.1))
    }

    @Test
    fun `clicking next page on multiplier path advances to page 2 and shows previous button`() {
        progressGUI.openCategoryGUI(player, Category.CROPS)

        val page1 = player.openInventory.topInventory
        assertEquals(Material.ARROW, page1.getItem(53)?.type)
        assertEquals(Material.BLACK_STAINED_GLASS_PANE, page1.getItem(45)?.type)

        val nextClick = InventoryClickEvent(
            player.openInventory,
            InventoryType.SlotType.CONTAINER,
            53,
            ClickType.LEFT,
            InventoryAction.PICKUP_ALL,
        )
        progressGUI.onInventoryClick(nextClick)

        val page2 = player.openInventory.topInventory
        assertEquals(Material.ARROW, page2.getItem(45)?.type)
        assertEquals(Material.BLACK_STAINED_GLASS_PANE, page2.getItem(53)?.type)
        assertNotNull(page2.getItem(10))
    }

    @Test
    fun `single page multiplier path hides next and previous page arrows`() {
        config.set("settings.max-multiplier", 3.0) // 20 levels -> 1 page
        progressGUI.openCategoryGUI(player, Category.CROPS)

        val inv = player.openInventory.topInventory
        assertEquals(Material.BLACK_STAINED_GLASS_PANE, inv.getItem(45)?.type)
        assertEquals(Material.BLACK_STAINED_GLASS_PANE, inv.getItem(53)?.type)
    }
}
