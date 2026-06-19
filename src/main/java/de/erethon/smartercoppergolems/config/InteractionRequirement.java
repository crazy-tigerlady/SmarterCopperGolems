package de.erethon.smartercoppergolems.config;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Item and optional held-stack cost for a player interaction. */
public record InteractionRequirement(Material item, int amount) {
    public static InteractionRequirement load(final FileConfiguration config, final String path) {
        Material item = Material.matchMaterial(config.getString(path + ".item", "COPPER_INGOT"), true);
        if (item == null || item.isAir()) {
            item = Material.COPPER_INGOT;
        }
        int amount = Math.max(0, config.getInt(path + ".amount", 0));
        return new InteractionRequirement(item, amount);
    }

    public boolean matches(final ItemStack stack) {
        return stack.getType() == item;
    }

    public boolean consume(final Player player) {
        ItemStack held = player.getInventory().getItemInMainHand();
        if (!matches(held) || held.getAmount() < amount) {
            return false;
        }
        if (amount > 0) {
            held.setAmount(held.getAmount() - amount);
            player.getInventory().setItemInMainHand(held);
        }
        return true;
    }

    public String failureMessage() {
        return "Need " + amount + " " + item.name().toLowerCase().replace('_', ' ');
    }
}
