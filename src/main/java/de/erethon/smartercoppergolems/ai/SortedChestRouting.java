package de.erethon.smartercoppergolems.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import de.erethon.smartercoppergolems.chest.ChestRole;
import de.erethon.smartercoppergolems.chest.ChestRoleStore;
import de.erethon.smartercoppergolems.chest.FilterChest;
import de.erethon.smartercoppergolems.golem.GolemMode;
import de.erethon.smartercoppergolems.golem.GolemModeStore;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.CraftWorld;
import org.jspecify.annotations.Nullable;

/** Directs vanilla copper-chest deliveries to configured lanes before normal storage. */
public final class SortedChestRouting {
    private static final int HORIZONTAL_RADIUS = 32;
    private static final int VERTICAL_RADIUS = 8;
    private final GolemModeStore modeStore;
    private final ChestRoleStore roleStore;
    private final Map<CopperGolem, NearbyChestCache> nearbyChestCaches = new WeakHashMap<>();

    public SortedChestRouting(final GolemModeStore modeStore, final ChestRoleStore roleStore) {
        this.modeStore = modeStore;
        this.roleStore = roleStore;
    }

    public boolean allowTarget(final CopperGolem golem, final Block targetBlock) {
        if (modeStore.get(golem) != GolemMode.SORT || golem.getMainHandItem().isEmpty()) {
            return true;
        }
        if (!(targetBlock.getWorld() instanceof CraftWorld craftWorld)) {
            return true;
        }
        ServerLevel level = craftWorld.getHandle();
        BlockPos target = new BlockPos(targetBlock.getX(), targetBlock.getY(), targetBlock.getZ());
        ItemStack carried = golem.getMainHandItem();
        if (roleStore.get(level, target) == ChestRole.SORTED) {
            return matchingContainer(level, target, carried) != null;
        }
        return !hasMatchingSortedChest(level, golem, carried);
    }

    private boolean hasMatchingSortedChest(final ServerLevel level, final CopperGolem golem, final ItemStack carried) {
        for (BlockPos position : nearbyChests(level, golem)) {
            if (isInRange(golem, position)
                && roleStore.get(level, position) == ChestRole.SORTED
                && matchingContainer(level, position, carried) != null) {
                return true;
            }
        }
        return false;
    }

    private List<BlockPos> nearbyChests(final ServerLevel level, final CopperGolem golem) {
        long gameTime = level.getGameTime();
        ChunkPos center = ChunkPos.containing(golem.blockPosition());
        NearbyChestCache cached = nearbyChestCaches.get(golem);
        if (cached != null
            && cached.level() == level
            && cached.gameTime() == gameTime
            && cached.centerChunkX() == center.x()
            && cached.centerChunkZ() == center.z()) {
            return cached.positions();
        }

        List<BlockPos> positions = new ArrayList<>();
        int chunkRadius = Math.floorDiv(HORIZONTAL_RADIUS, 16) + 1;
        for (ChunkPos chunkPos : ChunkPos.rangeClosed(center, chunkRadius).toList()) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(chunkPos.x(), chunkPos.z());
            if (chunk == null) {
                continue;
            }
            for (BlockEntity entity : chunk.getBlockEntities().values()) {
                if (entity instanceof ChestBlockEntity) {
                    positions.add(entity.getBlockPos().immutable());
                }
            }
        }

        List<BlockPos> result = List.copyOf(positions);
        nearbyChestCaches.put(golem, new NearbyChestCache(level, gameTime, center.x(), center.z(), result));
        return result;
    }

    private static boolean isInRange(final CopperGolem golem, final BlockPos position) {
        BlockPos origin = golem.blockPosition();
        return Math.abs(position.getX() - origin.getX()) <= HORIZONTAL_RADIUS
            && Math.abs(position.getY() - origin.getY()) <= VERTICAL_RADIUS
            && Math.abs(position.getZ() - origin.getZ()) <= HORIZONTAL_RADIUS;
    }

    static @Nullable Container matchingContainer(final ServerLevel level, final BlockPos position, final ItemStack stack) {
        BlockState state = level.getBlockState(position);
        if (!(state.getBlock() instanceof ChestBlock chestBlock) || ChestBlock.isChestBlockedAt(level, position)) {
            return null;
        }
        BlockEntity blockEntity = level.getBlockEntity(position);
        if (blockEntity instanceof BaseContainerBlockEntity containerBlockEntity && containerBlockEntity.isLocked()) {
            return null;
        }
        Container container = ChestBlock.getContainer(chestBlock, state, level, position, false);
        if (container == null || !container.getEntitiesWithContainerOpen().isEmpty()) {
            return null;
        }
        return FilterChest.findLane(container, stack.getItem()).isPresent() ? container : null;
    }

    private record NearbyChestCache(ServerLevel level, long gameTime, int centerChunkX, int centerChunkZ, List<BlockPos> positions) {
    }
}
