package de.erethon.smartercoppergolems.chest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import de.erethon.smartercoppergolems.SmarterCopperGolems;
import de.erethon.smartercoppergolems.config.Messages;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.persistence.PersistentDataType;

public final class ChestRoleStore {
    private static final String NO_CUSTOM_NAME = "";
    private final NamespacedKey roleKey;
    private final NamespacedKey originalNameKey;
    private final Messages messages;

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

    public void resetChest(final Block block) {
        writeRole(block, ChestRole.UNSORTED);
    }
}
