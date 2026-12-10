package ca.l1cked.systemselladdon.gui

import ca.l1cked.systemselladdon.SystemSellAddonPlugin
import ca.l1cked.systemselladdon.category.Category
import ca.l1cked.systemselladdon.data.PlayerData
import ca.l1cked.systemselladdon.data.PlayerDataManagerDB
import ca.l1cked.systemselladdon.managers.GUIManager
import ca.l1cked.systemselladdon.managers.PricesManager
import ca.l1cked.systemselladdon.managers.WorthOverlay
import org.bukkit.Material
import org.bukkit.Server
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.PluginManager
import org.bukkit.scheduler.BukkitScheduler
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.entity.PlayerMock
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class PluginDisableToggleTest {
    private lateinit var player: PlayerMock
    private lateinit var plugin: SystemSellAddonPlugin
    private lateinit var config: YamlConfiguration
    private lateinit var sellGUI: SellGUI
    private lateinit var worthGUI: WorthGUI
    private lateinit var enchantWorthGUI: EnchantWorthGUI
    private lateinit var progressGUI: ProgressGUI
    private lateinit var settingsGUI: SettingsGUI

    @BeforeEach
    fun setUp() {
        val server = MockBukkit.mock()
        player = server.addPlayer()
        config = YamlConfiguration().apply {
            set("settings.enabled", false)
            set("history.enabled", true)
        }
        plugin = mock(SystemSellAddonPlugin::class.java)
        val guiManager = GUIManager(plugin)
        val pricesManager = mock(PricesManager::class.java)
        val playerData = mock(PlayerDataManagerDB::class.java)
        val bukkitServer = mock(Server::class.java)
        val pluginManager = mock(PluginManager::class.java)

        `when`(pricesManager.getAllPrices()).thenReturn(mapOf(Material.DIAMOND to 5.0))
        `when`(playerData.getPlayerData(player.uniqueId)).thenReturn(PlayerData(player.uniqueId))
        `when`(bukkitServer.scheduler).thenReturn(mock(BukkitScheduler::class.java))
        `when`(bukkitServer.pluginManager).thenReturn(pluginManager)

        `when`(plugin.config).thenReturn(config)
        `when`(plugin.server).thenReturn(bukkitServer)
        `when`(plugin.guiManager).thenReturn(guiManager)
        `when`(plugin.pricesManager).thenReturn(pricesManager)
        `when`(plugin.playerDataManager).thenReturn(playerData)
        `when`(plugin.worthOverlay).thenReturn(mock(WorthOverlay::class.java))
        `when`(plugin.logger).thenReturn(java.util.logging.Logger.getLogger("PluginDisableToggleTest"))

        sellGUI = SellGUI(plugin)
        worthGUI = WorthGUI(plugin)
        enchantWorthGUI = EnchantWorthGUI(plugin)
        progressGUI = ProgressGUI(plugin)
        settingsGUI = SettingsGUI(plugin)
        `when`(plugin.sellGUI).thenReturn(sellGUI)
        `when`(plugin.worthGUI).thenReturn(worthGUI)
        `when`(plugin.enchantWorthGUI).thenReturn(enchantWorthGUI)
        `when`(plugin.progressGUI).thenReturn(progressGUI)
        `when`(plugin.settingsGUI).thenReturn(settingsGUI)
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    @Test
    fun `disabled plugin blocks SellGUI, WorthGUI, EnchantWorthGUI, and ProgressGUI from opening`() {
        sellGUI.openGUI(player)
        assertNotEquals(45, player.openInventory?.topInventory?.size)

        worthGUI.openGUI(player, 1)
        assertNotEquals(54, player.openInventory?.topInventory?.size)

        enchantWorthGUI.openGUI(player, 1)
        assertNotEquals(54, player.openInventory?.topInventory?.size)

        progressGUI.openCategoryGUI(player, Category.CROPS)
        assertNotEquals(54, player.openInventory?.topInventory?.size)
    }

    @Test
    fun `SettingsGUI still works while disabled and disabling returns open SellGUI items`() {
        config.set("settings.enabled", true)
        val other = MockBukkit.getMock()!!.addPlayer()
        `when`(plugin.playerDataManager.getPlayerData(other.uniqueId)).thenReturn(PlayerData(other.uniqueId))
        sellGUI.openGUI(other)
        other.openInventory.topInventory.setItem(0, ItemStack(Material.DIAMOND, 3))

        player.addAttachment(MockBukkit.createMockPlugin(), "systemselladdon.settings", true)
        settingsGUI.open(player)
        assertEquals(9, player.openInventory.topInventory.size)

        val disableClick = InventoryClickEvent(
            player.openInventory,
            InventoryType.SlotType.CONTAINER,
            2,
            ClickType.LEFT,
            InventoryAction.PICKUP_ALL,
        )
        settingsGUI.onClick(disableClick)

        assertFalse(config.getBoolean("settings.enabled"))
        assertEquals(3, other.inventory.all(Material.DIAMOND).values.sumOf { it.amount })

        // Re-enable from SettingsGUI while disabled
        val enableClick = InventoryClickEvent(
            player.openInventory,
            InventoryType.SlotType.CONTAINER,
            2,
            ClickType.LEFT,
            InventoryAction.PICKUP_ALL,
        )
        settingsGUI.onClick(enableClick)
        assertTrue(config.getBoolean("settings.enabled"))
    }
}
