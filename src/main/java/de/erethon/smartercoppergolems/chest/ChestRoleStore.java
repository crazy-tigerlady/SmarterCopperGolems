package de.erethon.smartercoppergolems.chest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import de.erethon.smartercoppergolems.SmarterCopperGolems;
import de.erethon.smartercoppergolems.config.Messages;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.Chunk;
import org.bukkit.block.TileState;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.persistence.PersistentDataType;

public final class ChestRoleStore {
    private static final String NO_CUSTOM_NAME = "";
    private final NamespacedKey roleKey;
    private final NamespacedKey originalNameKey;
    private final Messages messages;
    private final Map<ServerLevel, Map<Long, Set<BlockPos>>> sortedChestsByChunk = new WeakHashMap<>();

    public ChestRoleStore(final SmarterCopperGolems plugin, final Messages messages) {
        this.roleKey = new NamespacedKey(plugin, "chest-role");
        this.originalNameKey = new NamespacedKey(plugin, "sorted-original-name");
        this.messages = messages;
    }

    public ChestRole get(final ServerLevel level, final BlockPos position) {
        return get(level.getWorld().getBlockAt(position.getX(), position.getY(), position.getZ()));
    }

    public ChestRole get(final Block block) {
        ChestRole directRole = readRole(block);
        if (directRole == ChestRole.SORTED) {
            return directRole;
        }
        return connectedBlock(block).map(this::readRole).orElse(ChestRole.UNSORTED);
    }

    public List<BlockPos> getSortedChestsInRange(
        final ServerLevel level,
        final BlockPos center,
        final int horizontalRadius,
        final int verticalRadius
    ) {
        Map<Long, Set<BlockPos>> chunks = sortedChestsByChunk.get(level);
        if (chunks == null) {
            return List.of();
        }

        int minChunkX = Math.floorDiv(center.getX() - horizontalRadius, 16);
        int maxChunkX = Math.floorDiv(center.getX() + horizontalRadius, 16);
        int minChunkZ = Math.floorDiv(center.getZ() - horizontalRadius, 16);
        int maxChunkZ = Math.floorDiv(center.getZ() + horizontalRadius, 16);
        List<BlockPos> result = new ArrayList<>();
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                Set<BlockPos> positions = chunks.get(chunkKey(chunkX, chunkZ));
                if (positions == null) {
                    continue;
                }
                for (BlockPos position : positions) {
                    if (Math.abs(position.getX() - center.getX()) <= horizontalRadius
                        && Math.abs(position.getY() - center.getY()) <= verticalRadius
                        && Math.abs(position.getZ() - center.getZ()) <= horizontalRadius) {
                        result.add(position);
                    }
                }
            }
        }
        return result;
    }

    public void indexChunk(final Chunk chunk) {
        if (!(chunk.getWorld() instanceof CraftWorld craftWorld)) {
            return;
        }
        ServerLevel level = craftWorld.getHandle();
        LevelChunk levelChunk = level.getChunkSource().getChunkNow(chunk.getX(), chunk.getZ());
        if (levelChunk == null) {
            return;
        }

        long chunkKey = chunkKey(chunk.getX(), chunk.getZ());
        Map<Long, Set<BlockPos>> chunks = sortedChestsByChunk.computeIfAbsent(level, ignored -> new HashMap<>());
        chunks.remove(chunkKey);
        for (BlockEntity blockEntity : levelChunk.getBlockEntities().values()) {
            if (!(blockEntity instanceof ChestBlockEntity)) {
                continue;
            }
            BlockPos position = blockEntity.getBlockPos().immutable();
            if (get(level, position) == ChestRole.SORTED) {
                chunks.computeIfAbsent(chunkKey, ignored -> new HashSet<>()).add(position);
            }
        }
        if (chunks.isEmpty()) {
            sortedChestsByChunk.remove(level);
        }
    }

    public void unindexChunk(final Chunk chunk) {
        if (!(chunk.getWorld() instanceof CraftWorld craftWorld)) {
            return;
        }
        ServerLevel level = craftWorld.getHandle();
        Map<Long, Set<BlockPos>> chunks = sortedChestsByChunk.get(level);
        if (chunks == null) {
            return;
        }
        chunks.remove(chunkKey(chunk.getX(), chunk.getZ()));
        if (chunks.isEmpty()) {
            sortedChestsByChunk.remove(level);
        }
    }

    public void refreshIndexedRole(final Block block) {
        if (!(block.getWorld() instanceof CraftWorld craftWorld)) {
            return;
        }
        BlockPos position = new BlockPos(block.getX(), block.getY(), block.getZ());
        setIndexedRole(craftWorld.getHandle(), position, get(block));
    }

    public void removeFromIndex(final ServerLevel level, final BlockPos position) {
        setIndexedRole(level, position, ChestRole.UNSORTED);
    }

    public ChestRole cycle(final Block block) {
        ChestRole role = get(block).next();
        set(block, role);
        return role;
    }

    private void set(final Block block, final ChestRole role) {
        writeRole(block, role);
        connectedBlock(block).ifPresent(connected -> writeRole(connected, role));
    }

    private ChestRole readRole(final Block block) {
        if (!(block.getState() instanceof TileState state)) {
            return ChestRole.UNSORTED;
        }
        String stored = state.getPersistentDataContainer().get(roleKey, PersistentDataType.STRING);
        try {
            return switch (stored == null ? "UNSORTED" : stored) {
                case "UNSORTED" -> ChestRole.UNSORTED;
                case "FILTER" -> ChestRole.SORTED;
                case "OFF", "SOURCE" -> ChestRole.UNSORTED;
                default -> ChestRole.valueOf(stored);
            };
        } catch (final IllegalArgumentException ignored) {
            return ChestRole.UNSORTED;
        }
    }

    private void writeRole(final Block block, final ChestRole role) {
        if (!(block.getState() instanceof TileState state)) {
            return;
        }
        String originalName = null;
        if (role == ChestRole.UNSORTED) {
            state.getPersistentDataContainer().remove(roleKey);
            originalName = state.getPersistentDataContainer().get(originalNameKey, PersistentDataType.STRING);
            state.getPersistentDataContainer().remove(originalNameKey);
            if (originalName != null && !originalName.equals(NO_CUSTOM_NAME)) {
                String jsonLower = originalName.toLowerCase();
                if (jsonLower.matches(".*\\(.*sorted.*\\).*")) {
                    originalName = NO_CUSTOM_NAME;
                }
            }
        } else {
            if (!state.getPersistentDataContainer().has(originalNameKey, PersistentDataType.STRING)) {
                state.getPersistentDataContainer().set(originalNameKey, PersistentDataType.STRING, serializeOriginalName(block));
            }
            state.getPersistentDataContainer().set(roleKey, PersistentDataType.STRING, role.name());
        }
        state.update(true, false);
        if (block.getWorld() instanceof CraftWorld craftWorld) {
            setIndexedRole(
                craftWorld.getHandle(),
                new BlockPos(block.getX(), block.getY(), block.getZ()),
                role
            );
        }
        if (role == ChestRole.SORTED) {
            applySortedName(block);
        } else {
            restoreOriginalName(block, originalName);
        }
    }

    private String serializeOriginalName(final Block block) {
        BaseContainerBlockEntity container = getContainer(block);
        if (container == null || container.getCustomName() == null) {
            return NO_CUSTOM_NAME;
        }
        return ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, container.getCustomName()).getOrThrow().toString();
    }

    private void applySortedName(final Block block) {
        BaseContainerBlockEntity container = getContainer(block);
        if (container == null) {
            return;
        }
        container.name = messages.sortedChestName(container.getName());
        container.setChanged();
    }

    private void restoreOriginalName(final Block block, final String serializedName) {
        BaseContainerBlockEntity container = getContainer(block);
        if (container == null || serializedName == null) {
            return;
        }
        container.name = serializedName.equals(NO_CUSTOM_NAME)
            ? null
            : ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(serializedName)).result().orElse(null);
        container.setChanged();
    }

    private BaseContainerBlockEntity getContainer(final Block block) {
        if (!(block.getWorld() instanceof CraftWorld craftWorld)) {
            return null;
        }
        BlockEntity blockEntity = craftWorld.getHandle().getBlockEntity(new BlockPos(block.getX(), block.getY(), block.getZ()));
        return blockEntity instanceof BaseContainerBlockEntity container ? container : null;
    }

    private java.util.Optional<Block> connectedBlock(final Block block) {
        if (!(block.getWorld() instanceof CraftWorld craftWorld)) {
            return java.util.Optional.empty();
        }
        ServerLevel level = craftWorld.getHandle();
        BlockPos position = new BlockPos(block.getX(), block.getY(), block.getZ());
        BlockState state = level.getBlockState(position);
        if (!(state.getBlock() instanceof ChestBlock)
            || state.getValueOrElse(ChestBlock.TYPE, ChestType.SINGLE) == ChestType.SINGLE) {
            return java.util.Optional.empty();
        }
        BlockPos connected = ChestBlock.getConnectedBlockPos(position, state);
        return java.util.Optional.of(block.getWorld().getBlockAt(connected.getX(), connected.getY(), connected.getZ()));
    }

    private void setIndexedRole(final ServerLevel level, final BlockPos position, final ChestRole role) {
        long chunkKey = chunkKey(position.getX() >> 4, position.getZ() >> 4);
        Map<Long, Set<BlockPos>> chunks = sortedChestsByChunk.get(level);
        if (role == ChestRole.SORTED) {
            if (chunks == null) {
                chunks = new HashMap<>();
                sortedChestsByChunk.put(level, chunks);
            }
            chunks.computeIfAbsent(chunkKey, ignored -> new HashSet<>()).add(position.immutable());
            return;
        }
        if (chunks == null) {
            return;
        }
        Set<BlockPos> positions = chunks.get(chunkKey);
        if (positions != null) {
            positions.remove(position);
            if (positions.isEmpty()) {
                chunks.remove(chunkKey);
            }
        }
        if (chunks.isEmpty()) {
            sortedChestsByChunk.remove(level);
        }
    }

    private static long chunkKey(final int chunkX, final int chunkZ) {
        return (chunkX & 0xFFFFFFFFL) | ((chunkZ & 0xFFFFFFFFL) << 32);
    }

    public void resetChest(final Block block) {
        writeRole(block, ChestRole.UNSORTED);
    }
}
