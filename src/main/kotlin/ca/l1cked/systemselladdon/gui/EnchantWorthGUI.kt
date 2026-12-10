package ca.l1cked.systemselladdon.gui

import ca.l1cked.systemselladdon.SystemSellAddonPlugin
import ca.l1cked.systemselladdon.category.Category
import ca.l1cked.systemselladdon.sell.EnchantmentPricing
import ca.l1cked.systemselladdon.util.MessageUtil
import ca.l1cked.systemselladdon.util.PluginToggle
import io.papermc.paper.registry.RegistryAccess
import io.papermc.paper.registry.RegistryKey
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.enchantments.Enchantment
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryCreativeEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min

class EnchantWorthGUI(private val plugin: SystemSellAddonPlugin) : Listener {
    private val itemsPerPage = 45

    private class EnchantWorthHolder(val state: ViewState, val totalPages: Int) : InventoryHolder {
        lateinit var inv: Inventory
        override fun getInventory(): Inventory = inv
    }

    private class ViewState {
        var page: Int = 1
        var sortOption: SortOption = SortOption.HIGH_TO_LOW
    }

    private enum class SortOption(val display: String) {
        HIGH_TO_LOW("Price: High -> Low"),
        LOW_TO_HIGH("Price: Low -> High"),
        NAME_ASC("Name: A -> Z"),
        NAME_DESC("Name: Z -> A"),
        MAX_LEVEL_DESC("Max Level: High -> Low"),
    }

    private data class EnchantEntry(
        val enchant: Enchantment,
        val key: String,
        val displayName: String,
        val spec: EnchantmentPricing.EnchantSpec,
    )

    fun openGUI(player: Player, page: Int = 1) {
        openGUI(player, page, ViewState())
    }

    private fun openGUI(player: Player, page: Int, state: ViewState) {
        if (!PluginToggle.requireEnabled(plugin, player)) return
        val entries = loadEntries(state.sortOption)
        var totalPages = ceil(entries.size / itemsPerPage.toDouble()).toInt()
        if (totalPages == 0) totalPages = 1

        var currentPage = page.coerceIn(1, totalPages)
        state.page = currentPage

        val start = (currentPage - 1) * itemsPerPage
        val end = min(start + itemsPerPage, entries.size)

        val title = "&8Enchantment Ledger &7(Page $currentPage/$totalPages)"
        val holder = EnchantWorthHolder(state, totalPages)
        val inventory = Bukkit.createInventory(holder, 54, MessageUtil.deserialize(title))
        holder.inv = inventory

        val bookMult = EnchantmentPricing.getBookMultiplier(plugin.config)
        val playerBookCategoryMult = plugin.playerDataManager.getPlayerData(player.uniqueId)
            .getMultiplier(Category.BOOK)

        for (i in start until end) {
            val entry = entries[i]
            inventory.setItem(i - start, createEnchantItem(entry, bookMult, playerBookCategoryMult))
        }

        if (currentPage > 1) {
            inventory.setItem(PREV_PAGE_SLOT, createNavigationButton(isPrevious = true))
        }
        inventory.setItem(BACK_TO_WORTH_SLOT, createBackToWorthButton())
        inventory.setItem(SORT_SLOT, createSortButton(state.sortOption))
        if (currentPage < totalPages) {
            inventory.setItem(NEXT_PAGE_SLOT, createNavigationButton(isPrevious = false))
        }

        player.openInventory(inventory)
        plugin.worthOverlay.refreshPlayer(player)
    }

    private fun loadEntries(sort: SortOption): List<EnchantEntry> {
        val registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT)
        val entries = registry.map { enchant ->
            val key = enchant.key.key.lowercase()
            val display = key.split("_").joinToString(" ") { part ->
                part.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
            }
            EnchantEntry(
                enchant = enchant,
                key = key,
                displayName = display,
                spec = EnchantmentPricing.specFor(plugin.config, key),
            )
        }.toMutableList()

        when (sort) {
            SortOption.HIGH_TO_LOW -> entries.sortWith(compareByDescending<EnchantEntry> { it.spec.baseWorth }.thenBy { it.displayName })
            SortOption.LOW_TO_HIGH -> entries.sortWith(compareBy<EnchantEntry> { it.spec.baseWorth }.thenBy { it.displayName })
            SortOption.NAME_ASC -> entries.sortBy { it.displayName }
            SortOption.NAME_DESC -> entries.sortByDescending { it.displayName }
            SortOption.MAX_LEVEL_DESC -> entries.sortWith(
                compareByDescending<EnchantEntry> { it.enchant.maxLevel }
                    .thenByDescending { it.spec.baseWorth }
                    .thenBy { it.displayName }
            )
        }
        return entries
    }

    private fun createEnchantItem(
        entry: EnchantEntry,
        bookMult: Double,
        playerCategoryMult: Double,
    ): ItemStack {
        val item = ItemStack(iconFor(entry.key))
        val meta = item.itemMeta ?: return item
        meta.setEnchantmentGlintOverride(true)
        meta.displayName(MessageUtil.deserialize("&d${entry.displayName}"))

        val lore = ArrayList<Component>()
        val enabled = EnchantmentPricing.isEnabled(plugin.config)
        if (!enabled) {
            lore.add(MessageUtil.deserialize("&cEnchantment worth is disabled"))
        } else {
            val maxLevel = entry.enchant.maxLevel.coerceIn(1, 5)
            val scalingLabel = when (entry.spec.scaling) {
                EnchantmentPricing.SCALING_LINEAR -> "Linear x${formatMult(entry.spec.levelMultiplier)}/lvl"
                EnchantmentPricing.SCALING_FLAT -> "+$${MessageUtil.formatMoney(entry.spec.levelMultiplier)}/lvl"
                else -> "x${formatMult(entry.spec.levelMultiplier)} per level"
            }
            lore.add(MessageUtil.deserialize("&7Level scaling: &f$scalingLabel"))
            for (lvl in 1..maxLevel) {
                val baseVal = EnchantmentPricing.worthForLevel(entry.spec, lvl) * bookMult
                val finalVal = baseVal * playerCategoryMult
                if (playerCategoryMult > 1.0001) {
                    lore.add(
                        MessageUtil.deserialize(
                            "&7Level $lvl: &a$${MessageUtil.formatMoney(finalVal)} &8(Base $${MessageUtil.formatMoney(baseVal)})"
                        )
                    )
                } else {
                    lore.add(MessageUtil.deserialize("&7Level $lvl: &a$${MessageUtil.formatMoney(baseVal)}"))
                }
            }
            if (playerCategoryMult > 1.0001) {
                lore.add(MessageUtil.deserialize("&7Books multiplier: &f${formatMult(playerCategoryMult)}x"))
            }
        }
        meta.lore(lore)
        meta.addItemFlags(
            ItemFlag.HIDE_ATTRIBUTES,
            ItemFlag.HIDE_ENCHANTS,
            ItemFlag.HIDE_STORED_ENCHANTS,
            ItemFlag.HIDE_ADDITIONAL_TOOLTIP,
        )
        item.itemMeta = meta
        return item
    }

    private fun formatMult(value: Double): String = String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')

    private fun createBackToWorthButton(): ItemStack {
        val item = ItemStack(Material.BARRIER)
        val meta = item.itemMeta ?: return item
        meta.displayName(MessageUtil.deserialize("&cBack to Market Ledger"))
        meta.lore(listOf(MessageUtil.deserialize("&7Return to item prices")))
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES)
        item.itemMeta = meta
        return item
    }

    private fun createSortButton(option: SortOption): ItemStack {
        val item = ItemStack(plugin.guiManager.getWorthSortButtonMaterial())
        val meta = item.itemMeta ?: return item
        meta.displayName(MessageUtil.deserialize(plugin.guiManager.getWorthSortButtonName()))
        val selected = plugin.guiManager.getWorthLoreSelected()
        val unselected = plugin.guiManager.getWorthLoreUnselected()
        meta.lore(
            SortOption.values().map { opt ->
                val line = if (opt == option) selected else unselected
                MessageUtil.deserialize(line.replace("%option%", opt.display))
            }
        )
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES)
        item.itemMeta = meta
        return item
    }

    private fun createRefreshButton(): ItemStack {
        val item = ItemStack(plugin.guiManager.getWorthRefreshButtonMaterial())
        val meta = item.itemMeta ?: return item
        meta.displayName(MessageUtil.deserialize(plugin.guiManager.getWorthRefreshButtonName()))
        meta.lore(MessageUtil.colorizeList(plugin.guiManager.getWorthRefreshButtonLore()))
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES)
        item.itemMeta = meta
        return item
    }

    private fun createNavigationButton(isPrevious: Boolean): ItemStack {
        val item = ItemStack(plugin.guiManager.getWorthNavigationMaterial())
        val meta = item.itemMeta ?: return item
        val name = if (isPrevious) {
            plugin.guiManager.getWorthPreviousButtonName()
        } else {
            plugin.guiManager.getWorthNextButtonName()
        }
        val lore = if (isPrevious) {
            plugin.guiManager.getWorthPreviousButtonLore()
        } else {
            plugin.guiManager.getWorthNextButtonLore()
        }
        meta.displayName(MessageUtil.deserialize(name))
        meta.lore(lore.map { MessageUtil.deserialize(it) })
        item.itemMeta = meta
        return item
    }

    @EventHandler
    fun onCreative(event: InventoryCreativeEvent) {
        if (event.view.topInventory.holder !is EnchantWorthHolder) return
        event.isCancelled = true
        val player = event.whoClicked as? Player ?: return
        plugin.server.scheduler.runTask(plugin, Runnable {
            player.updateInventory()
        })
    }

    @EventHandler
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.view.topInventory.holder !is EnchantWorthHolder) return
        event.isCancelled = true
    }

    @EventHandler
    fun onInventoryClick(event: InventoryClickEvent) {
        val player = event.whoClicked as? Player ?: return
        val holder = event.view.topInventory.holder as? EnchantWorthHolder ?: return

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

        val state = holder.state
        when (rawSlot) {
            PREV_PAGE_SLOT -> {
                if (state.page > 1) {
                    openGUI(player, state.page - 1, state)
                }
            }
            BACK_TO_WORTH_SLOT -> {
                plugin.worthGUI.openGUI(player, 1)
            }
            SORT_SLOT -> {
                val values = SortOption.values()
                val delta = if (event.isRightClick) -1 else 1
                state.sortOption = values[Math.floorMod(state.sortOption.ordinal + delta, values.size)]
                openGUI(player, 1, state)
            }
            NEXT_PAGE_SLOT -> {
                if (state.page < holder.totalPages) {
                    openGUI(player, state.page + 1, state)
                }
            }
        }
    }

    @EventHandler
    fun onInventoryClose(event: InventoryCloseEvent) {
        if (event.view.topInventory.holder !is EnchantWorthHolder) return
        val player = event.player as? Player ?: return
        plugin.server.scheduler.runTask(plugin, Runnable {
            plugin.worthOverlay.refreshPlayer(player)
        })
    }

    companion object {
        const val PREV_PAGE_SLOT = 45
        const val BACK_TO_WORTH_SLOT = 48
        const val SORT_SLOT = 49
        const val NEXT_PAGE_SLOT = 53

        fun iconFor(enchantKey: String): Material = when (enchantKey.lowercase()) {
            // Armor & protection
            "protection" -> Material.DIAMOND_CHESTPLATE
            "fire_protection" -> Material.MAGMA_CREAM
            "feather_falling" -> Material.FEATHER
            "blast_protection" -> Material.TNT
            "projectile_protection" -> Material.SHIELD
            "respiration" -> Material.TURTLE_HELMET
            "aqua_affinity" -> Material.HEART_OF_THE_SEA
            "thorns" -> Material.CACTUS
            "depth_strider" -> Material.PRISMARINE_CRYSTALS
            "frost_walker" -> Material.BLUE_ICE
            "soul_speed" -> Material.SOUL_SAND
            "swift_sneak" -> Material.SCULK_SENSOR
            // Melee & mace
            "sharpness" -> Material.DIAMOND_SWORD
            "smite" -> Material.ROTTEN_FLESH
            "bane_of_arthropods" -> Material.SPIDER_EYE
            "knockback" -> Material.PISTON
            "fire_aspect" -> Material.BLAZE_POWDER
            "looting" -> Material.GOLD_INGOT
            "sweeping_edge" -> Material.IRON_SWORD
            "density" -> Material.MACE
            "breach" -> Material.HEAVY_CORE
            "wind_burst" -> Material.WIND_CHARGE
            // Bows, crossbows & trident
            "power" -> Material.BOW
            "punch" -> Material.SLIME_BALL
            "flame" -> Material.FIRE_CHARGE
            "infinity" -> Material.SPECTRAL_ARROW
            "multishot" -> Material.CROSSBOW
            "quick_charge" -> Material.SUGAR
            "piercing" -> Material.ARROW
            "loyalty" -> Material.LEAD
            "impaling" -> Material.TRIDENT
            "riptide" -> Material.NAUTILUS_SHELL
            "channeling" -> Material.LIGHTNING_ROD
            // Tools & fishing
            "efficiency" -> Material.GOLDEN_PICKAXE
            "silk_touch" -> Material.COBWEB
            "fortune" -> Material.DIAMOND
            "unbreaking" -> Material.ANVIL
            "mending" -> Material.EXPERIENCE_BOTTLE
            "luck_of_the_sea" -> Material.FISHING_ROD
            "lure" -> Material.COD
            // Curses
            "binding_curse" -> Material.IRON_BARS
            "vanishing_curse" -> Material.ENDER_PEARL
            else -> Material.ENCHANTED_BOOK
        }
    }
}
