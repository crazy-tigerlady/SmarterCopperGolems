package de.erethon.smartercoppergolems.chest;

import de.erethon.smartercoppergolems.chest.ChestRoleStore;
import de.erethon.smartercoppergolems.chest.ChestRole;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.block.Block;

public class ChestBreakListener implements Listener {

    private final ChestRoleStore chestRoleStore;

    public ChestBreakListener(ChestRoleStore chestRoleStore) {
        this.chestRoleStore = chestRoleStore;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChestBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        
        if (chestRoleStore.get(block) == ChestRole.SORTED) {
            chestRoleStore.resetChest(block); 
        }
    }
}