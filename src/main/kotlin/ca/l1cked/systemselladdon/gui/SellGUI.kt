package ca.l1cked.systemselladdon.gui

import ca.l1cked.systemselladdon.sell.EnchantmentPricing
import ca.l1cked.systemselladdon.sell.TierUp
import ca.l1cked.systemselladdon.sell.isMaxTier
import ca.l1cked.systemselladdon.sell.planTierUp
import ca.l1cked.systemselladdon.sell.tierNumber
import net.kyori.adventure.title.Title
import org.bukkit.Particle
import java.time.Duration
import ca.l1cked.systemselladdon.SystemSellAddonPlugin
import ca.l1cked.systemselladdon.api.event.SystemSellAddonPayoutEvent
import ca.l1cked.systemselladdon.api.event.SystemSellAddonPayoutSummaryEvent
import ca.l1cked.systemselladdon.category.Category
import ca.l1cked.systemselladdon.util.LevelPriceUtil
import ca.l1cked.systemselladdon.util.MessageUtil
import ca.l1cked.systemselladdon.util.PluginToggle
import io.papermc.paper.registry.RegistryAccess
import io.papermc.paper.registry.RegistryKey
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
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.BlockStateMeta
import org.bukkit.inventory.meta.ItemMeta
import kotlinx.coroutines.launch
import kotlin.math.min
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryCreativeEvent
import java.util.UUID

class SellGUI(private val plugin: SystemSellAddonPlugin) : Listener {
    private val openInventories: MutableMap<UUID, Inventory> = HashMap()

    fun openGUI(player: Player) {
        if (!PluginToggle.requireEnabled(plugin, player)) return
        val title = plugin.guiManager.getSellGUITitle()
        val size = plugin.guiManager.getSellGUISize()
        val inventory = Bukkit.createInventory(null, size, MessageUtil.deserialize(title))
        for (category in Category.values()) {
            val slot = plugin.guiManager.getCategorySlot(category.key)
            inventory.setItem(slot, createCategoryIcon(player, category))
        }
        // Opening fires the close event of a menu already open; it must still find that old menu tracked.
        if (player.openInventory(inventory) == null) return
        openInventories[player.uniqueId] = inventory
        plugin.worthOverlay.refreshPlayer(player)
    }

    /**
     * Gives every open sell menu's contents back to its player and closes the menu.
     *
     * The server disables plugins before it kicks players, so the close handler is already gone when
     * the menus close on shutdown or plugin disable. Items are returned, not sold: the economy may
     * already be unavailable at this point.
     */
    fun returnOpenMenus() {
        val open = openInventories.map { it.key to it.value }
        // Untrack first so the close event fired below does nothing.
        openInventories.clear()
        for ((uuid, inventory) in open) {
            val player = Bukkit.getPlayer(uuid)
            if (player == null) {
                // Players who left have already had their menu closed and handled by the close handler.
                val stranded = (0 until 36).count { inventory.getItem(it)?.type?.isAir == false }
                if (stranded > 0) plugin.logger.warning("Dropping $stranded stack(s) in the sell menu of offline player $uuid")
                inventory.clear()
                continue
            }
            val viewing = player.openInventory.topInventory === inventory
            try {
                // Closing normally hands the cursor back; do it first in case closing is interrupted.
                if (viewing) {
                    val cursor = player.itemOnCursor
                    if (!cursor.type.isAir) {
                        val held = cursor.clone()
                        player.setItemOnCursor(null)
                        returnItem(player, held)
                    }
                }
                returnInventory(player, inventory)
            } catch (t: Throwable) {
                plugin.logger.severe("Failed to return sell menu items for ${player.name}")
                t.printStackTrace()
            }
            inventory.clear()
            try {
                if (viewing) player.closeInventory()
            } catch (_: Throwable) {
                // ignore
            }
        }
    }

    private fun createCategoryIcon(player: Player, category: Category): ItemStack {
        val material = plugin.guiManager.getCategoryIconMaterial(category.key)
        val item = ItemStack(material)
        val meta = item.itemMeta ?: return item

        val data = plugin.playerDataManager.getPlayerData(player.uniqueId)
        val multiplier = data.getMultiplier(category)
        val progress = data.getProgress(category)
        val maxMultiplier = LevelPriceUtil.getMaxMultiplier(plugin.config)
        val increment = LevelPriceUtil.getMultiplierIncrement(plugin.config)
        val isMaxed = isMaxTier(multiplier, maxMultiplier)
        val progressPercent = if (isMaxed) 100.0 else getProgressPercentage(progress, multiplier)

        val name = plugin.guiManager.getCategoryIconName(category.key)
        meta.displayName(MessageUtil.deserialize(name))

        val lore = ArrayList<net.kyori.adventure.text.Component>()
        val template = plugin.guiManager.getCategoryIconLore(category.key)
        val nextMultiplier = LevelPriceUtil.clampMultiplier(plugin.config, multiplier + increment)
        for (line in template) {
            var out = if (isMaxed) {
                line
                    .replace("%multiplier%x", "None")
                    .replace("%multiplier%", "None")
            } else {
                line.replace("%multiplier%", String.format(java.util.Locale.US, "%.1f", nextMultiplier))
            }
            out = out
                .replace("%progress%", String.format(java.util.Locale.US, "%.1f%%", progressPercent))
                .replace("%progress-bar%", plugin.guiManager.buildProgressBar(progressPercent))
            lore.add(MessageUtil.deserialize(out))
        }
        meta.lore(lore)

        for (flag in plugin.guiManager.getCategoryIconFlags(category.key)) {
            meta.addItemFlags(flag)
        }

        val customModelData = plugin.guiManager.getCategoryIconCustomModelData(category.key)
        if (customModelData > 0) {
            applyCustomModelData(meta, customModelData)
        }

        for (entry in plugin.guiManager.getCategoryIconEnchantments(category.key)) {
            try {
                val parts = entry.split(":")
                if (parts.size != 2) continue
                val enchant = parseEnchantment(parts[0]) ?: continue
                val level = parts[1].toInt()
                meta.addEnchant(enchant, level, true)
            } catch (_: Exception) {
                // ignore invalid enchantments
            }
        }

        item.itemMeta = meta
        return item
    }

    private fun getProgressPercentage(progress: Double, multiplier: Double): Double {
        val required = getRequiredProgress(multiplier)
        return min((progress / required) * 100.0, 100.0)
    }

    private fun getRequiredProgress(multiplier: Double): Double {
        val base = plugin.config.getDouble("settings.base-multiplier", 1.0)
        val increment = plugin.config.getDouble("settings.multiplier-increment", 0.1)
        val level = Math.round((multiplier - base) / increment).toInt()
        return LevelPriceUtil.getPriceForLevel(plugin.config, level)
    }

    @EventHandler
    fun onInventoryClick(event: InventoryClickEvent) {
        val player = event.whoClicked as? Player ?: return
        val title = plugin.guiManager.getSellGUITitle()
        val viewTitle = MessageUtil.serialize(event.view.title())
        if (viewTitle != MessageUtil.legacy(title)) return
        if (!openInventories.containsKey(player.uniqueId)) return

        val topSize = event.view.topInventory.size
        val rawSlot = event.rawSlot
        if (rawSlot < topSize) {
            for (category in Category.values()) {
                val slot = plugin.guiManager.getCategorySlot(category.key)
                if (rawSlot == slot) {
                    event.isCancelled = true
                    player.playSound(player.location, Sound.UI_BUTTON_CLICK, 1.0f, 1.0f)
                    plugin.progressGUI.openCategoryGUI(player, category)
                    return
                }
            }
            if (rawSlot !in 0..35) {
                event.isCancelled = true
                return
            }
            return
        }
    }


    @EventHandler
    fun onCreative(event: InventoryCreativeEvent) {
        val title = plugin.guiManager.getSellGUITitle()
        val viewTitle = MessageUtil.serialize(event.view.title())
        if (viewTitle != MessageUtil.legacy(title)) return
        if (!openInventories.containsKey(event.whoClicked.uniqueId)) return
        event.isCancelled = true
        val player = event.whoClicked as? Player ?: return
        plugin.server.scheduler.runTask(plugin, Runnable {
            player.updateInventory()
        })
    }

    @EventHandler
    fun onInventoryDrag(event: InventoryDragEvent) {
        val player = event.whoClicked as? Player ?: return
        val title = plugin.guiManager.getSellGUITitle()
        val viewTitle = MessageUtil.serialize(event.view.title())
        if (viewTitle != MessageUtil.legacy(title)) return
        if (!openInventories.containsKey(player.uniqueId)) return

        val topSize = event.view.topInventory.size
        for (slot in event.rawSlots) {
            if (slot < topSize && slot !in 0..35) {
                event.isCancelled = true
                return
            }
        }
    }

    @EventHandler
    fun onInventoryClose(event: InventoryCloseEvent) {
        val player = event.player as? Player ?: return
        val inventory = event.inventory
        if (openInventories[player.uniqueId] !== inventory) return
        val title = plugin.guiManager.getSellGUITitle()
        val viewTitle = MessageUtil.serialize(event.view.title())
        if (viewTitle != MessageUtil.legacy(title)) return
        if (!plugin.config.getBoolean("settings.enabled", true)) {
            returnInventory(player, inventory)
            val disabled = applyPrefix(
                plugin.config.getString("messages.disabled", "&cSystemSellAddon is currently disabled.")
            )
            MessageUtil.sendMessage(player, disabled)
            openInventories.remove(player.uniqueId, inventory)
            scheduleOverlayRefresh(player)
            return
        }
        if (!plugin.playerDataManager.isLoaded(player.uniqueId)) {
            returnInventory(player, inventory)
            MessageUtil.sendMessage(player, "&cYour data is still loading. Please try again in a moment.")
            openInventories.remove(player.uniqueId, inventory)
            scheduleOverlayRefresh(player)
            return
        }
        var total = 0.0
        val progressTotals: MutableMap<Category, Double> = HashMap()
        val itemsSold: MutableMap<String, Int> = HashMap()
        val soldItemsForHistory = mutableListOf<ItemStack>()
        val unsoldContents = mutableListOf<ItemStack>()
        val hasDetailListeners = SystemSellAddonPayoutEvent.hasListeners()
        val categoryTotals = DoubleArray(Category.size)
        val data = plugin.playerDataManager.getPlayerData(player.uniqueId)

        for (slot in 0 until 36) {
            val item = inventory.getItem(slot) ?: continue
            if (item.type == Material.AIR) continue
            val pricePerItem = getItemBasePrice(item)
            if (pricePerItem <= 0) {
                returnItem(player, item)
                inventory.setItem(slot, null)
                continue
            }
            val category = getItemCategory(item.type) ?: run {
                returnItem(player, item)
                inventory.setItem(slot, null)
                continue
            }

            if (isShulkerBox(item.type)) {
                if (pricePerItem > 0.0) {
                    soldItemsForHistory.add(item.clone())
                    val multiplier = data.getMultiplier(category)
                    val amount = item.amount
                    val itemTotal = pricePerItem * amount * multiplier
                    total += itemTotal
                    categoryTotals[category.id] += itemTotal
                    val currentProgress = progressTotals[category] ?: 0.0
                    progressTotals[category] = currentProgress + (pricePerItem * amount)
                }

                for (content in shulkerContents(item)) {
                    val contentPrice = getItemBasePrice(content)
                    val contentCategory = getItemCategory(content.type)
                    val filledBox = isShulkerBox(content.type) && shulkerContents(content).isNotEmpty()
                    if (contentPrice <= 0.0 || contentCategory == null || filledBox) {
                        repeat(item.amount) { unsoldContents.add(content.clone()) }
                        continue
                    }
                    val contentMultiplier = data.getMultiplier(contentCategory)
                    val contentBase = contentPrice * content.amount
                    val contentTotal = contentBase * contentMultiplier
                    total += contentTotal
                    categoryTotals[contentCategory.id] += contentTotal
                    val currentProgress = progressTotals[contentCategory] ?: 0.0
                    progressTotals[contentCategory] = currentProgress + contentBase
                }
                continue
            }

            val multiplier = data.getMultiplier(category)
            val amount = item.amount
            val itemTotal = pricePerItem * amount * multiplier
            total += itemTotal
            categoryTotals[category.id] += itemTotal

            val currentProgress = progressTotals[category] ?: 0.0
            progressTotals[category] = currentProgress + (pricePerItem * amount)

            val name = item.type.name
            val currentCount = itemsSold[name] ?: 0
            itemsSold[name] = currentCount + amount
            soldItemsForHistory.add(item.clone())
        }

        if (total > 0) {
            val response = plugin.economy.depositPlayer(player, total)
            if (!response.transactionSuccess()) {
                returnInventory(player, inventory)
                val msg = applyPrefix(
                    plugin.config.getString("messages.economy-failed", "&cSell failed: &f{error}")
                ).replace("{error}", response.errorMessage ?: "unknown")
                MessageUtil.sendMessage(player, msg)
                openInventories.remove(player.uniqueId, inventory)
                scheduleOverlayRefresh(player)
                return
            }
            // Only after payment: a failed one returns the whole box, contents included.
            unsoldContents.forEach { returnItem(player, it) }
            player.playSound(player.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f)

            val soldTotal = applyPrefix(
                plugin.config.getString("messages.sold-total", "&a+$%amount%")
            )
            if (!soldTotal.isNullOrEmpty()) {
                val msg = soldTotal.replace("%amount%", MessageUtil.formatMoney(total))
                MessageUtil.sendMessage(player, msg)
            }

            val actionBar = applyPrefix(
                plugin.config.getString("messages.sold-total-action-bar", "")
            )
            if (!actionBar.isNullOrEmpty()) {
                val msg = actionBar.replace("%amount%", MessageUtil.formatMoney(total))
                MessageUtil.sendActionBar(player, msg)
            }

            val showBreakdown = plugin.config.getBoolean("message-settings.show-item-breakdown", false)
            if (showBreakdown) {
                for ((materialName, quantity) in itemsSold) {
                    val itemName = materialName.replace("_", " ").lowercase()
                    val template = applyPrefix(
                        plugin.config.getString(
                            "messages.item-sold",
                            "&a+$%amount% &7(%item% x%quantity%)",
                        )
                    )
                    val itemPrice = getItemBasePrice(ItemStack(Material.valueOf(materialName)))
                    val line = template
                        .replace("%amount%", String.format("%.2f", itemPrice * quantity))
                        .replace("%item%", itemName)
                        .replace("%quantity%", quantity.toString())
                    MessageUtil.sendMessage(player, line)
                }
            }

            val tierUps = mutableListOf<TierUp>()
            for ((category, progress) in progressTotals.entries.sortedBy { it.key.id }) {
                data.addProgress(category, progress)
                var currentProgress = data.getProgress(category)
                var currentMultiplier = data.getMultiplier(category)
                val startMultiplier = currentMultiplier
                var required = getRequiredProgress(currentMultiplier)
                val maxMultiplier = LevelPriceUtil.getMaxMultiplier(plugin.config)
                val increment = LevelPriceUtil.getMultiplierIncrement(plugin.config)
                while (increment > 0.0 && required > 0.0 && currentProgress >= required && currentMultiplier + 1e-9 < maxMultiplier) {
                    val nextMultiplier = LevelPriceUtil.clampMultiplier(plugin.config, currentMultiplier + increment)
                    data.setProgress(category, currentProgress - required)
                    data.setMultiplier(category, nextMultiplier)
                    currentMultiplier = data.getMultiplier(category)
                    currentProgress = data.getProgress(category)
                    required = getRequiredProgress(currentMultiplier)
                }
                if (currentMultiplier > startMultiplier) {
                    val maxed = isMaxTier(currentMultiplier, maxMultiplier)
                    tierUps.add(TierUp(category.displayName, startMultiplier, currentMultiplier, maxed))
                }
            }

            plugin.playerDataManager.savePlayerData(player.uniqueId)
            announceTierUps(player, tierUps)

            val timestamp = System.currentTimeMillis()
            val historyEnabled = plugin.config.getBoolean("history.enabled", false)
            val paidByCategory = linkedMapOf<String, Double>()
            for (i in 0 until Category.size) {
                val amount = categoryTotals[i]
                if (amount <= 0.0) continue
                val key = Category.keyForId(i) ?: continue
                paidByCategory[key] = amount
            }
            val paidByCategorySnapshot = paidByCategory.toMap()
            val categoryTotalsSnapshot = categoryTotals.copyOf()
            val soldItemsSnapshot = soldItemsForHistory.map { it.clone() }

            val fireEvents: (Long?) -> Unit = { txId ->
                if (SystemSellAddonPayoutSummaryEvent.hasListeners()) {
                    Bukkit.getPluginManager().callEvent(
                        SystemSellAddonPayoutSummaryEvent(
                            player = player,
                            personalMultiplier = 1.0,
                            totalPaid = total,
                            transactionId = txId,
                            timestampMillis = timestamp,
                        )
                    )
                }

                if (hasDetailListeners) {
                    val (ids, paid) = buildCategoryPayload(categoryTotalsSnapshot)
                    Bukkit.getPluginManager().callEvent(
                        SystemSellAddonPayoutEvent(
                            player = player,
                            categoryIds = ids,
                            paidByCategory = paid,
                            personalMultiplier = 1.0,
                            totalPaid = total,
                            transactionId = txId,
                            timestampMillis = timestamp,
                        )
                    )
                }

                plugin.mayorBonus.applyMayorBonus(
                    player = player,
                    paidByCategory = categoryTotalsSnapshot,
                    totalPaid = total,
                    transactionId = txId?.toString()
                )
            }

            if (historyEnabled) {
                plugin.ioScope.launch {
                    val txId = try {
                        plugin.sellStorage.recordSell(
                            playerUuid = player.uniqueId,
                            playerName = player.name,
                            timestampMillis = timestamp,
                            personalMultiplier = 1.0,
                            paidByCategory = paidByCategorySnapshot,
                            totalPaid = total,
                        )
                    } catch (t: Throwable) {
                        plugin.logger.severe("Failed to record sell history for ${player.name}")
                        t.printStackTrace()
                        -1L
                    }

                    if (txId > 0 && soldItemsSnapshot.isNotEmpty()) {
                        try {
                            plugin.sellStorage.recordSellItems(txId, soldItemsSnapshot)
                        } catch (t: Throwable) {
                            plugin.logger.severe("Failed to record sell item history for ${player.name}")
                            t.printStackTrace()
                        }
                    }

                    try {
                        plugin.historyService.refreshKnownNames()
                    } catch (_: Throwable) {
                        // ignore cache refresh failures
                    }

                    plugin.server.scheduler.runTask(plugin, Runnable {
                        fireEvents(if (txId > 0) txId else null)
                    })
                }
            } else {
                fireEvents(null)
            }
        }

        openInventories.remove(player.uniqueId, inventory)
        scheduleOverlayRefresh(player)
    }

    private fun announceTierUps(player: Player, tierUps: List<TierUp>) {
        val line = applyPrefix(plugin.config.getString("messages.multiplier-upgrade", ""))
        if (line.isNotEmpty()) {
            for (up in tierUps) {
                MessageUtil.sendMessage(
                    player,
                    line.replace("%category%", up.categoryName).replace("%multiplier%", tierNumber(up.to)),
                )
            }
        }

        val plan = planTierUp(tierUps) { path, default -> plugin.config.getString(path, default) ?: default }
            ?: return
        if (plan.title.isNotEmpty() || plan.subtitle.isNotEmpty()) {
            player.showTitle(
                Title.title(
                    MessageUtil.deserialize(plan.title),
                    MessageUtil.deserialize(plan.subtitle),
                    Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(2000), Duration.ofMillis(500)),
                )
            )
        }
        if (plan.sound.isNotEmpty()) {
            player.playSound(player.location, plan.sound, 1.0f, 1.0f)
        }
        if (plugin.config.getBoolean("tier-up.particles", true)) {
            // Player-only, so other players are neither spammed nor shown a hidden staff member.
            player.spawnParticle(
                Particle.TOTEM_OF_UNDYING,
                player.location.add(0.0, 1.0, 0.0),
                if (plan.maxed) 60 else 25,
                0.4, 0.6, 0.4, 0.2,
            )
        }
    }

    private fun getItemBasePrice(item: ItemStack): Double {
        return plugin.pricesManager.getPrice(item.type) + EnchantmentPricing.calculateItemBonus(plugin.config, item)
    }

    private fun shulkerContents(item: ItemStack): List<ItemStack> {
        val meta = item.itemMeta as? BlockStateMeta ?: return emptyList()
        val state = meta.blockState as? org.bukkit.block.ShulkerBox ?: return emptyList()
        return state.inventory.contents.filterNotNull().filter { it.amount > 0 }
    }

    private fun isShulkerBox(material: Material): Boolean =
        material.name.contains("SHULKER_BOX")


    private fun getItemCategory(material: Material): Category? =
        plugin.pricesManager.getCategory(material)

    private fun applyPrefix(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        val prefix = plugin.config.getString("messages.prefix", "") ?: ""
        return raw.replace("{prefix}", prefix)
    }

    private fun returnItem(player: Player, item: ItemStack) {
        // Death collects its drops before closing the menu, then empties the inventory.
        if (player.isDead) {
            player.world.dropItemNaturally(player.location, item)
            return
        }
        val leftovers = player.inventory.addItem(item)
        if (leftovers.isNotEmpty()) {
            leftovers.values.forEach { player.world.dropItemNaturally(player.location, it) }
        }
    }

    private fun returnInventory(player: Player, inventory: Inventory) {
        for (slot in 0 until 36) {
            val item = inventory.getItem(slot) ?: continue
            if (item.type == Material.AIR) continue
            // Detach before returning so a failure on one stack cannot lose or repeat the others.
            val detached = item.clone()
            inventory.setItem(slot, null)
            try {
                returnItem(player, detached)
            } catch (t: Throwable) {
                plugin.logger.severe("Failed to return sell menu slot $slot for ${player.name}")
                t.printStackTrace()
            }
        }
    }

    private fun scheduleOverlayRefresh(player: Player) {
        plugin.server.scheduler.runTask(plugin, Runnable {
            plugin.worthOverlay.refreshPlayer(player)
        })
    }

    private fun parseEnchantment(name: String): Enchantment? {
        val lowered = name.lowercase()
        val registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT)
        val vanilla = registry.get(NamespacedKey.minecraft(lowered))
        if (vanilla != null) return vanilla
        val namespaced = NamespacedKey.fromString(lowered)
        if (namespaced != null) {
            val byKey = registry.get(namespaced)
            if (byKey != null) return byKey
        }
        return registry.firstOrNull {
            it.key.key.equals(lowered, ignoreCase = true) ||
                it.key.toString().equals(lowered, ignoreCase = true)
        }
    }

    private fun applyCustomModelData(meta: ItemMeta, customModelData: Int) {
        val component = meta.customModelDataComponent
        component.floats = listOf(customModelData.toFloat())
        meta.setCustomModelDataComponent(component)
    }

    private fun buildCategoryPayload(totals: DoubleArray): Pair<IntArray, DoubleArray> {
        var count = 0
        for (value in totals) {
            if (value > 0.0) count++
        }
        if (count == 0) {
            return Pair(IntArray(0), DoubleArray(0))
        }
        val ids = IntArray(count)
        val paid = DoubleArray(count)
        var i = 0
        for (category in Category.values()) {
            val value = totals[category.id]
            if (value <= 0.0) continue
            ids[i] = category.id
            paid[i] = value
            i++
        }
        return Pair(ids, paid)
    }

 
}




