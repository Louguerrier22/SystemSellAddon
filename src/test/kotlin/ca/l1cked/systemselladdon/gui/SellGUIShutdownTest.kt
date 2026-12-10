package ca.l1cked.systemselladdon.gui

import ca.l1cked.systemselladdon.SystemSellAddonPlugin
import ca.l1cked.systemselladdon.bridge.MayorBonusService
import ca.l1cked.systemselladdon.category.Category
import ca.l1cked.systemselladdon.data.PlayerData
import ca.l1cked.systemselladdon.data.PlayerDataManagerDB
import ca.l1cked.systemselladdon.managers.GUIManager
import ca.l1cked.systemselladdon.managers.PricesManager
import ca.l1cked.systemselladdon.managers.WorthOverlay
import net.milkbowl.vault.economy.Economy
import net.milkbowl.vault.economy.EconomyResponse
import org.bukkit.Material
import org.bukkit.Server
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.event.HandlerList
import org.bukkit.inventory.ItemStack
import org.bukkit.scheduler.BukkitScheduler
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.entity.PlayerMock
import org.mockito.ArgumentMatchers.anyDouble
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

class SellGUIShutdownTest {
    private lateinit var player: PlayerMock
    private lateinit var economy: Economy
    private lateinit var sellGUI: SellGUI

    @BeforeEach
    fun setUp() {
        val server = MockBukkit.mock()
        player = server.addPlayer()
        economy = mock(Economy::class.java)

        val plugin = mock(SystemSellAddonPlugin::class.java)
        val gui = mock(GUIManager::class.java)
        val pricesManager = mock(PricesManager::class.java)
        val playerData = mock(PlayerDataManagerDB::class.java)
        val bukkitServer = mock(Server::class.java)

        `when`(gui.getSellGUITitle()).thenReturn("Sell")
        `when`(gui.getSellGUISize()).thenReturn(45)
        Category.values().forEachIndexed { index, category ->
            `when`(gui.getCategorySlot(category.key)).thenReturn(36 + index)
            `when`(gui.getCategoryIconMaterial(category.key)).thenReturn(Material.STONE)
            `when`(gui.getCategoryIconName(category.key)).thenReturn(category.key)
        }
        `when`(pricesManager.getPrice(Material.DIAMOND)).thenReturn(5.0)
        `when`(pricesManager.getCategory(Material.DIAMOND)).thenReturn(Category.values().first())
        `when`(playerData.isLoaded(player.uniqueId)).thenReturn(true)
        `when`(playerData.getPlayerData(player.uniqueId)).thenReturn(PlayerData(player.uniqueId))
        `when`(bukkitServer.scheduler).thenReturn(mock(BukkitScheduler::class.java))
        `when`(economy.depositPlayer(eq(player), anyDouble()))
            .thenReturn(EconomyResponse(0.0, 0.0, EconomyResponse.ResponseType.SUCCESS, null))

        `when`(plugin.config).thenReturn(YamlConfiguration())
        `when`(plugin.logger).thenReturn(java.util.logging.Logger.getLogger("SellGUIShutdownTest"))
        `when`(plugin.server).thenReturn(bukkitServer)
        `when`(plugin.guiManager).thenReturn(gui)
        `when`(plugin.pricesManager).thenReturn(pricesManager)
        `when`(plugin.playerDataManager).thenReturn(playerData)
        `when`(plugin.economy).thenReturn(economy)
        `when`(plugin.worthOverlay).thenReturn(mock(WorthOverlay::class.java))
        `when`(plugin.progressGUI).thenReturn(mock(ProgressGUI::class.java))
        `when`(plugin.mayorBonus).thenReturn(mock(MayorBonusService::class.java))

        sellGUI = SellGUI(plugin)
        server.pluginManager.registerEvents(sellGUI, MockBukkit.createMockPlugin())
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    // The server disables plugins before it kicks players, so by the time the close event fires the
    // plugin's listeners are already gone. Unregistering the listener reproduces that order.
    private fun disablePluginAndCloseMenu() {
        HandlerList.unregisterAll(sellGUI)
        player.closeInventory()
    }

    @Test
    fun `shutdown returns items left in an open sell menu`() {
        sellGUI.openGUI(player)
        player.openInventory.topInventory.setItem(0, ItemStack(Material.DIAMOND, 4))
        player.openInventory.topInventory.setItem(1, ItemStack(Material.NAME_TAG, 3))

        sellGUI.returnOpenMenus()
        disablePluginAndCloseMenu()

        assertEquals(4, playerItems()[Material.DIAMOND])
        assertEquals(3, playerItems()[Material.NAME_TAG])
        verify(economy, never()).depositPlayer(eq(player), anyDouble())
    }

    @Test
    fun `shutdown does not hand back category icons`() {
        sellGUI.openGUI(player)

        sellGUI.returnOpenMenus()
        disablePluginAndCloseMenu()

        assertEquals(emptyMap<Material, Int>(), playerItems())
    }

    @Test
    fun `closing the menu after shutdown handling does not return items twice`() {
        sellGUI.openGUI(player)
        player.openInventory.topInventory.setItem(0, ItemStack(Material.NAME_TAG, 3))

        sellGUI.returnOpenMenus()
        player.closeInventory() // listener still registered here

        assertEquals(3, playerItems()[Material.NAME_TAG])
        verify(economy, never()).depositPlayer(eq(player), anyDouble())
    }

    @Test
    fun `shutdown closes the sell menu for the player`() {
        sellGUI.openGUI(player)
        val menu = player.openInventory.topInventory

        sellGUI.returnOpenMenus()

        assertNotSame(menu, player.openInventory.topInventory)
    }

    @Test
    fun `shutdown with no open menu does nothing`() {
        sellGUI.returnOpenMenus()

        assertEquals(emptyMap<Material, Int>(), playerItems())
    }

    private fun playerItems(): Map<Material, Int> =
        player.inventory.contents.filterNotNull()
            .filter { !it.type.isAir }
            .groupBy { it.type }
            .mapValues { (_, stacks) -> stacks.sumOf { it.amount } }
}
