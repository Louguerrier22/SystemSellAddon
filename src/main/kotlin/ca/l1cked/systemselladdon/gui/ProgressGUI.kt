package ca.l1cked.systemselladdon.gui

import ca.l1cked.systemselladdon.SystemSellAddonPlugin
import ca.l1cked.systemselladdon.category.Category
import ca.l1cked.systemselladdon.util.LevelPriceUtil
import ca.l1cked.systemselladdon.util.MessageUtil
import ca.l1cked.systemselladdon.util.PluginToggle
import io.papermc.paper.registry.RegistryAccess
import io.papermc.paper.registry.RegistryKey
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Sound
import org.bukkit.enchantments.Enchantment
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryCreativeEvent

class ProgressGUI(private val plugin: SystemSellAddonPlugin) : Listener {
    private class ProgressHolder(
        val category: Category,
        val page: Int,
        val totalPages: Int,
    ) : InventoryHolder {
        lateinit var inv: Inventory
        override fun getInventory(): Inventory = inv
    }

    fun openCategoryGUI(player: Player, category: Category) {
        openCategoryGUI(player, category, 1)
    }

    fun openCategoryGUI(player: Player, category: Category, page: Int) {
        if (!PluginToggle.requireEnabled(plugin, player)) return
        val levelSlots = intArrayOf(
            10, 19, 28, 37, 38, 39, 30, 21, 12, 13,
            14, 23, 32, 41, 42, 43, 34, 25, 16, 7,
        )

        val maxLevels = LevelPriceUtil.getEffectiveMaxLevels(plugin.config)
        val totalPages = max(1, ceil(maxLevels / levelSlots.size.toDouble()).toInt())
        val currentPage = page.coerceIn(1, totalPages)

        val baseTitle = plugin.guiManager.getProgressGUITitle(category.key)
        val title = if (totalPages > 1) "$baseTitle &7($currentPage/$totalPages pages)" else baseTitle
        val holder = ProgressHolder(category, currentPage, totalPages)
        val inventory = Bukkit.createInventory(holder, 54, MessageUtil.deserialize(title))
        holder.inv = inventory

        val data = plugin.playerDataManager.getPlayerData(player.uniqueId)
        val progress = data.getProgress(category)
        val multiplier = data.getMultiplier(category)

        val filler = ItemStack(Material.BLACK_STAINED_GLASS_PANE)
        val fillerMeta = filler.itemMeta
        if (fillerMeta != null) {
            fillerMeta.displayName(Component.empty())
            filler.itemMeta = fillerMeta
        }
        for (i in 0 until 54) {
            inventory.setItem(i, filler)
        }

        inventory.setItem(1, createCategoryIcon(category, multiplier, progress))

        val currentLevel = getCurrentLevel(multiplier)
        val backSlot = plugin.guiManager.getBackButtonSlot()

        val startLevel = (currentPage - 1) * levelSlots.size
        val endLevel = min(startLevel + levelSlots.size, maxLevels)

        for (i in startLevel until endLevel) {
            val slot = levelSlots[i - startLevel]
            val required = LevelPriceUtil.getPriceForLevel(plugin.config, i)
            val state = when {
                i < currentLevel -> "COMPLETE"
                i == currentLevel -> "WORKING"
                else -> "INCOMPLETE"
            }
            inventory.setItem(slot, createLevelIndicator(state, i, progress, multiplier, required))
        }

        if (currentPage > 1) {
            inventory.setItem(PREV_PAGE_SLOT, createPageButton(isPrevious = true))
        }
        inventory.setItem(backSlot, createBackButton())
        if (currentPage < totalPages) {
            inventory.setItem(NEXT_PAGE_SLOT, createPageButton(isPrevious = false))
        }

        player.openInventory(inventory)
        plugin.worthOverlay.refreshPlayer(player)
    }

    private fun createLevelIndicator(
        state: String,
        levelIndex: Int,
        progress: Double,
        multiplier: Double,
        required: Double,
    ): ItemStack {
        val material = plugin.guiManager.getProgressItemMaterial(state)
        val item = ItemStack(material)
        val meta = item.itemMeta ?: return item

        val name = plugin.guiManager.getProgressItemName(state)
        meta.displayName(MessageUtil.deserialize(name))

        var percent = 0.0
        val currentLevel = getCurrentLevel(multiplier)
        if (levelIndex < currentLevel) {
            percent = 100.0
        } else if (levelIndex == currentLevel) {
            percent = min((progress / required) * 100.0, 100.0)
        }

        val lore = ArrayList<Component>()
        val template = plugin.guiManager.getProgressItemLore(state)
        val progressBar = plugin.guiManager.buildProgressBar(percent)
        val nextMultiplier = LevelPriceUtil.multiplierForLevel(plugin.config, levelIndex)

        for (line in template) {
            var out = line
                .replace("%progress-bar%", progressBar)
                .replace("%multiplier%", String.format(Locale.US, "%.1f", nextMultiplier))
                .replace("%progress%", String.format(Locale.US, "%.0f", percent))

            out = if (levelIndex == currentLevel) {
                out.replace("%current-spent%", MessageUtil.formatMoney(progress))
            } else if (levelIndex < currentLevel) {
                out.replace("%current-spent%", MessageUtil.formatMoney(required))
            } else {
                out.replace("%current-spent%", "0")
            }

            out = out.replace("%needing-spent%", MessageUtil.formatMoney(required))
            lore.add(MessageUtil.deserialize(out))
        }
        meta.lore(lore)

        item.itemMeta = meta
        return item
    }

    private fun getRequiredProgressForLevel(multiplier: Double): Double {
        val level = getCurrentLevel(multiplier)
        return LevelPriceUtil.getPriceForLevel(plugin.config, level)
    }

    private fun getCurrentLevel(multiplier: Double): Int {
        val base = plugin.config.getDouble("settings.base-multiplier", 1.0)
        val increment = plugin.config.getDouble("settings.multiplier-increment", 0.1)
        val level = Math.round((multiplier - base) / increment).toInt()
        return max(0, level)
    }

    private fun createBackButton(): ItemStack {
        val material = plugin.guiManager.getBackButtonMaterial()
        val item = ItemStack(material)
        val meta = item.itemMeta ?: return item

        val name = plugin.guiManager.getBackButtonName()
        meta.displayName(MessageUtil.deserialize(name))

        val lore = ArrayList<Component>()
        for (line in plugin.guiManager.getBackButtonLore()) {
            lore.add(MessageUtil.deserialize(line))
        }
        meta.lore(lore)
        item.itemMeta = meta
        return item
    }

    private fun createCategoryIcon(category: Category, multiplier: Double, progress: Double): ItemStack {
        val material = plugin.guiManager.getProgressIconMaterial(category.key)
        val item = ItemStack(material)
        val meta = item.itemMeta ?: return item

        val name = plugin.guiManager.getProgressIconName(category.key)
        meta.displayName(MessageUtil.deserialize(name))

        val lore = ArrayList<Component>()
        for (line in plugin.guiManager.getProgressIconLore(category.key)) {
            lore.add(MessageUtil.deserialize(line))
        }
        meta.lore(lore)

        for (flag in plugin.guiManager.getProgressIconFlags(category.key)) {
            meta.addItemFlags(flag)
        }

        val customModelData = plugin.guiManager.getProgressIconCustomModelData(category.key)
        if (customModelData > 0) {
            applyCustomModelData(meta, customModelData)
        }

        for (entry in plugin.guiManager.getProgressIconEnchantments(category.key)) {
            try {
                val parts = entry.split(":")
                if (parts.size != 2) continue
                val enchant = parseEnchantment(parts[0]) ?: continue
                val level = parts[1].toInt()
                meta.addEnchant(enchant, level, true)
            } catch (_: NumberFormatException) {
                // ignore invalid enchantments
            }
        }

        item.itemMeta = meta
        return item
    }



    private fun createPageButton(isPrevious: Boolean): ItemStack {
        val material = plugin.guiManager.getWorthNavigationMaterial()
        val item = ItemStack(material)
        val meta = item.itemMeta ?: return item
        val name = if (isPrevious) {
            plugin.guiManager.getWorthPreviousButtonName()
        } else {
            plugin.guiManager.getWorthNextButtonName()
        }
        val loreLines = if (isPrevious) {
            plugin.guiManager.getWorthPreviousButtonLore()
        } else {
            plugin.guiManager.getWorthNextButtonLore()
        }
        meta.displayName(MessageUtil.deserialize(name))
        meta.lore(loreLines.map { MessageUtil.deserialize(it) })
        item.itemMeta = meta
        return item
    }

    @EventHandler
    fun onCreative(event: InventoryCreativeEvent) {
        if (event.view.topInventory.holder !is ProgressHolder) return
        event.isCancelled = true
        val player = event.whoClicked as? Player ?: return
        plugin.server.scheduler.runTask(plugin, Runnable {
            player.updateInventory()
        })
    }

    @EventHandler
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder !is ProgressHolder) return
        event.isCancelled = true
    }

    @EventHandler
    fun onInventoryClick(event: InventoryClickEvent) {
        val player = event.whoClicked as? Player ?: return
        val holder = event.view.topInventory.holder as? ProgressHolder ?: return

        event.isCancelled = true
        if (!PluginToggle.requireEnabled(plugin, player)) {
            player.closeInventory()
            return
        }
        val rawSlot = event.rawSlot
        if (rawSlot in 0 until 54) {
            val item = event.currentItem
            if (item != null && item.type != Material.AIR) {
                player.playSound(player.location, Sound.UI_BUTTON_CLICK, 1.0f, 1.0f)
            }
        }

        val backSlot = plugin.guiManager.getBackButtonSlot()
        when (rawSlot) {
            backSlot -> {
                player.closeInventory()
                plugin.sellGUI.openGUI(player)
            }
            PREV_PAGE_SLOT -> {
                if (holder.page > 1) {
                    openCategoryGUI(player, holder.category, holder.page - 1)
                }
            }
            NEXT_PAGE_SLOT -> {
                if (holder.page < holder.totalPages) {
                    openCategoryGUI(player, holder.category, holder.page + 1)
                }
            }
        }
    }

    @EventHandler
    fun onInventoryClose(event: InventoryCloseEvent) {
        if (event.view.topInventory.holder !is ProgressHolder) return
        val player = event.player as? Player ?: return
        plugin.server.scheduler.runTask(plugin, Runnable {
            plugin.worthOverlay.refreshPlayer(player)
        })
    }

    private companion object {
        private const val PREV_PAGE_SLOT = 45
        private const val NEXT_PAGE_SLOT = 53
    }

    private fun parseEnchantment(raw: String): Enchantment? {
        val lowered = raw.lowercase()
        val registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT)
        val vanilla = registry.get(NamespacedKey.minecraft(lowered))
        if (vanilla != null) return vanilla
        val namespaced = NamespacedKey.fromString(lowered)
        if (namespaced != null) {
            val byKey = registry.get(namespaced)
            if (byKey != null) return byKey
        }
        return registry.firstOrNull { it.key.key.equals(lowered, ignoreCase = true) }
    }

    private fun applyCustomModelData(meta: ItemMeta, customModelData: Int) {
        val component = meta.customModelDataComponent
        component.floats = listOf(customModelData.toFloat())
        meta.setCustomModelDataComponent(component)
    }
}



