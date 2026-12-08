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
import org.bukkit.block.ShulkerBox
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.BlockStateMeta
import org.bukkit.scheduler.BukkitScheduler
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.entity.PlayerMock
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class SellGUIShulkerTest {
    private lateinit var player: PlayerMock
    private lateinit var economy: Economy
    private lateinit var sellGUI: SellGUI

    private val prices = mapOf(Material.SHULKER_BOX to 10.0, Material.DIAMOND to 5.0)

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
        for ((material, price) in prices) {
            `when`(pricesManager.getPrice(material)).thenReturn(price)
            `when`(pricesManager.getCategory(material)).thenReturn(Category.values().first())
        }
        `when`(playerData.isLoaded(player.uniqueId)).thenReturn(true)
        `when`(playerData.getPlayerData(player.uniqueId)).thenReturn(PlayerData(player.uniqueId))
        `when`(bukkitServer.scheduler).thenReturn(mock(BukkitScheduler::class.java))

        `when`(plugin.config).thenReturn(YamlConfiguration())
        `when`(plugin.server).thenReturn(bukkitServer)
        `when`(plugin.guiManager).thenReturn(gui)
        `when`(plugin.pricesManager).thenReturn(pricesManager)
        `when`(plugin.playerDataManager).thenReturn(playerData)
        `when`(plugin.economy).thenReturn(economy)
        `when`(plugin.worthOverlay).thenReturn(mock(WorthOverlay::class.java))
        `when`(plugin.mayorBonus).thenReturn(mock(MayorBonusService::class.java))

        sellGUI = SellGUI(plugin)
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    @Test
    fun `unpriced shulker contents go back to the player`() {
        depositSucceedsFor(20.0)

        sell(shulker(ItemStack(Material.DIAMOND, 2), ItemStack(Material.NAME_TAG, 3)))

        assertEquals(mapOf(Material.NAME_TAG to 3), playerItems())
    }

    @Test
    fun `a filled shulker box inside a sold box comes back with its contents`() {
        depositSucceedsFor(10.0)

        sell(shulker(shulker(ItemStack(Material.DIAMOND, 2))))

        val returned = player.inventory.contents.filterNotNull().single { !it.type.isAir }
        val box = (returned.itemMeta as BlockStateMeta).blockState as ShulkerBox
        assertEquals(2, box.inventory.contents.filterNotNull().sumOf { it.amount })
    }

    @Test
    fun `a failed payment returns the box once, with nothing copied out of it`() {
        `when`(economy.depositPlayer(player, 20.0))
            .thenReturn(EconomyResponse(0.0, 0.0, EconomyResponse.ResponseType.FAILURE, "bank closed"))

        sell(shulker(ItemStack(Material.DIAMOND, 2), ItemStack(Material.NAME_TAG, 3)))

        assertEquals(mapOf(Material.SHULKER_BOX to 1), playerItems())
    }

    private fun depositSucceedsFor(amount: Double) {
        `when`(economy.depositPlayer(player, amount))
            .thenReturn(EconomyResponse(amount, amount, EconomyResponse.ResponseType.SUCCESS, null))
    }

    private fun sell(item: ItemStack) {
        sellGUI.openGUI(player)
        player.openInventory.topInventory.setItem(0, item)
        sellGUI.onInventoryClose(InventoryCloseEvent(player.openInventory))
    }

    private fun shulker(vararg contents: ItemStack): ItemStack {
        val item = ItemStack(Material.SHULKER_BOX)
        val meta = item.itemMeta as BlockStateMeta
        val box = meta.blockState as ShulkerBox
        contents.forEachIndexed { slot, content -> box.inventory.setItem(slot, content) }
        meta.blockState = box
        item.itemMeta = meta
        return item
    }

    private fun playerItems(): Map<Material, Int> =
        player.inventory.contents.filterNotNull()
            .filter { !it.type.isAir }
            .groupBy { it.type }
            .mapValues { (_, stacks) -> stacks.sumOf { it.amount } }
}
