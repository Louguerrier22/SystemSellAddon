package ca.l1cked.systemselladdon.util

import ca.l1cked.systemselladdon.SystemSellAddonPlugin
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

object PluginToggle {
    fun isEnabled(plugin: SystemSellAddonPlugin): Boolean =
        plugin.config.getBoolean("settings.enabled", true)

    fun disabledMessage(plugin: SystemSellAddonPlugin): String {
        val raw = plugin.config.getString("messages.disabled", "&cSystemSellAddon is currently disabled.")
            ?: "&cSystemSellAddon is currently disabled."
        val prefix = plugin.config.getString("messages.prefix", "") ?: ""
        return raw.replace("{prefix}", prefix)
    }

    fun requireEnabled(plugin: SystemSellAddonPlugin, sender: CommandSender): Boolean {
        if (isEnabled(plugin)) return true
        val msg = disabledMessage(plugin)
        if (sender is Player) {
            MessageUtil.sendMessage(sender, msg)
        } else {
            sender.sendMessage(MessageUtil.deserialize(msg))
        }
        return false
    }
}
