package ca.l1cked.systemselladdon.gui

import ca.l1cked.systemselladdon.SystemSellAddonPlugin
import ca.l1cked.systemselladdon.managers.GUIManager
import ca.l1cked.systemselladdon.managers.PricesManager
import ca.l1cked.systemselladdon.managers.WorthLoreManager
import ca.l1cked.systemselladdon.managers.WorthOverlay
import ca.l1cked.systemselladdon.util.MessageUtil
import org.bukkit.Bukkit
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.entity.PlayerMock
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

class GuiSecurityHardeningTest {
    private lateinit var player: PlayerMock
    private lateinit var plugin: SystemSellAddonPlugin
    private lateinit var config: YamlConfiguration
    private lateinit var pricesManager: PricesManager
    private lateinit var worthLoreManager: WorthLoreManager
    private lateinit var settingsGUI: SettingsGUI
    private lateinit var worthResetGUI: WorthResetGUI
    private lateinit var worthGUI: WorthGUI

    @BeforeEach
    fun setUp() {
        val server = MockBukkit.mock()
        player = server.addPlayer()
        config = YamlConfiguration().apply {
            set("settings.enabled", true)
            set("history.enabled", false)
        }
        plugin = mock(SystemSellAddonPlugin::class.java)
        val guiManager = mock(GUIManager::class.java)
        pricesManager = mock(PricesManager::class.java)
        worthLoreManager = mock(WorthLoreManager::class.java)
        val bukkitServer = mock(Server::class.java)
        val pluginManager = mock(PluginManager::class.java)

        `when`(guiManager.getWorthGUITitle()).thenReturn("&8Market Ledger &7(Page %page%/%total%)")
        `when`(guiManager.getWorthItemLore()).thenReturn(listOf("&7Price: %price%"))
        `when`(guiManager.getWorthSortButtonMaterial()).thenReturn(Material.HOPPER)
        `when`(guiManager.getWorthSortButtonName()).thenReturn("&eSort")
        `when`(guiManager.getWorthLoreSelected()).thenReturn("&a> %option%")
        `when`(guiManager.getWorthLoreUnselected()).thenReturn("&7%option%")
        `when`(guiManager.getWorthRefreshButtonMaterial()).thenReturn(Material.SUNFLOWER)
        `when`(guiManager.getWorthRefreshButtonName()).thenReturn("&eRefresh")
        `when`(guiManager.getWorthRefreshButtonLore()).thenReturn(listOf("&7Click to refresh"))
        `when`(guiManager.getWorthFilterButtonMaterial()).thenReturn(Material.COMPASS)
        `when`(guiManager.getWorthFilterButtonName()).thenReturn("&eFilter")
        `when`(guiManager.getWorthFilterLoreSelected()).thenReturn("&a> %option%")
        `when`(guiManager.getWorthFilterLoreUnselected()).thenReturn("&7%option%")
        `when`(pricesManager.getAllPrices()).thenReturn(mapOf(Material.DIAMOND to 5.0))
        `when`(bukkitServer.scheduler).thenReturn(mock(BukkitScheduler::class.java))
        `when`(bukkitServer.pluginManager).thenReturn(pluginManager)

        `when`(plugin.config).thenReturn(config)
        `when`(plugin.server).thenReturn(bukkitServer)
        `when`(plugin.guiManager).thenReturn(guiManager)
        `when`(plugin.pricesManager).thenReturn(pricesManager)
        `when`(plugin.worthLoreManager).thenReturn(worthLoreManager)
        `when`(plugin.worthOverlay).thenReturn(mock(WorthOverlay::class.java))

        settingsGUI = SettingsGUI(plugin)
        worthResetGUI = WorthResetGUI(plugin)
        worthGUI = WorthGUI(plugin)
        `when`(plugin.settingsGUI).thenReturn(settingsGUI)
        `when`(plugin.worthResetGUI).thenReturn(worthResetGUI)
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    @Test
    fun `spoofed chest named like SettingsGUI cannot toggle config or overwrite chest contents`() {
        val spoofed = Bukkit.createInventory(null, 9, MessageUtil.deserialize("&8SystemSellAddon Settings"))
        spoofed.setItem(0, ItemStack(Material.DIAMOND, 5))
        player.openInventory(spoofed)

        val click = InventoryClickEvent(
            player.openInventory,
            InventoryType.SlotType.CONTAINER,
            2,
            ClickType.LEFT,
            InventoryAction.PICKUP_ALL,
        )
        settingsGUI.onClick(click)

        assertTrue(config.getBoolean("settings.enabled"))
        assertEquals(Material.DIAMOND, spoofed.getItem(0)?.type)
        assertFalse(click.isCancelled)
    }

    @Test
    fun `unprivileged player clicking SettingsGUI toggle cannot change global settings`() {
        settingsGUI.open(player)

        val click = InventoryClickEvent(
            player.openInventory,
            InventoryType.SlotType.CONTAINER,
            2,
            ClickType.LEFT,
            InventoryAction.PICKUP_ALL,
        )
        settingsGUI.onClick(click)

        assertTrue(config.getBoolean("settings.enabled"))
        verify(plugin, never()).saveConfig()
    }

    @Test
    fun `unprivileged player clicking WorthResetGUI cannot wipe lore or jump into SettingsGUI`() {
        worthResetGUI.openRoot(player)

        val wipeAllClick = InventoryClickEvent(
            player.openInventory,
            InventoryType.SlotType.CONTAINER,
            15,
            ClickType.LEFT,
            InventoryAction.PICKUP_ALL,
        )
        worthResetGUI.onClick(wipeAllClick)

        verify(worthLoreManager, never()).clearAllPlayerLore(player)

        val backClick = InventoryClickEvent(
            player.openInventory,
            InventoryType.SlotType.CONTAINER,
            18,
            ClickType.LEFT,
            InventoryAction.PICKUP_ALL,
        )
        worthResetGUI.onClick(backClick)

        assertFalse(
            MessageUtil.serialize(player.openInventory.title()) == MessageUtil.legacy("&8SystemSellAddon Settings"),
            "Unprivileged player should not be able to open SettingsGUI from WorthResetGUI",
        )
    }

    @Test
    fun `unprivileged player clicking refresh in WorthGUI does not trigger disk reloadPrices`() {
        worthGUI.openGUI(player, 1)

        val refreshClick = InventoryClickEvent(
            player.openInventory,
            InventoryType.SlotType.CONTAINER,
            49,
            ClickType.LEFT,
            InventoryAction.PICKUP_ALL,
        )
        worthGUI.onInventoryClick(refreshClick)

        verify(pricesManager, never()).reloadPrices()
    }
}
