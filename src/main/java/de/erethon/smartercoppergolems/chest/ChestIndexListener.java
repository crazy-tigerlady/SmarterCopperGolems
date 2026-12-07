package de.erethon.smartercoppergolems.chest;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;

public final class ChestIndexListener implements Listener {
    private final ChestRoleStore chestRoleStore;

    public ChestIndexListener(final ChestRoleStore chestRoleStore) {
        this.chestRoleStore = chestRoleStore;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChunkLoad(final ChunkLoadEvent event) {
        chestRoleStore.indexChunk(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChunkUnload(final ChunkUnloadEvent event) {
        chestRoleStore.unindexChunk(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(final BlockPlaceEvent event) {
        chestRoleStore.refreshIndexedRole(event.getBlockPlaced());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(final BlockExplodeEvent event) {
        removeExplodedBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(final EntityExplodeEvent event) {
        removeExplodedBlocks(event.blockList());
    }

    private void removeExplodedBlocks(final Iterable<Block> blocks) {
        for (Block block : blocks) {
            if (!(block.getWorld() instanceof CraftWorld craftWorld)) {
                continue;
            }
            ServerLevel level = craftWorld.getHandle();
            BlockPos position = new BlockPos(block.getX(), block.getY(), block.getZ());
            chestRoleStore.removeFromIndex(level, position);
        }
    }
}
