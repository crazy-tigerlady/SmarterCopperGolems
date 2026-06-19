package de.erethon.smartercoppergolems.ai;

import java.util.Map;
import java.util.Optional;

import de.erethon.smartercoppergolems.chest.ChestRole;
import de.erethon.smartercoppergolems.chest.ChestRoleStore;
import de.erethon.smartercoppergolems.chest.FilterChest;
import de.erethon.smartercoppergolems.golem.GolemMode;
import de.erethon.smartercoppergolems.golem.GolemModeStore;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Runs beside Mojang's transport behavior. It remembers a valid delivery target while the golem carries an item,
 * then modifies that chest only after vanilla transport has emptied the golem's hand.
 */
public final class DeliverySortingBehavior extends Behavior<CopperGolem> {
    private final GolemModeStore modeStore;
    private final ChestRoleStore chestRoleStore;
    private @Nullable BlockPos pendingDestination;
    private @Nullable Item pendingItem;
    private @Nullable ItemStack pendingStack;
    private long deliveryObservedAt = Long.MIN_VALUE;

    public DeliverySortingBehavior(final GolemModeStore modeStore, final ChestRoleStore chestRoleStore) {
        super(Map.of());
        this.modeStore = modeStore;
        this.chestRoleStore = chestRoleStore;
    }

    @Override
    protected boolean canStillUse(final ServerLevel level, final CopperGolem golem, final long timestamp) {
        return true;
    }

    @Override
    protected boolean timedOut(final long timestamp) {
        return false;
    }

    @Override
    protected void tick(final ServerLevel level, final CopperGolem golem, final long timestamp) {
        if (!golem.getMainHandItem().isEmpty()) {
            rememberDestination(level, golem);
            return;
        }

        if (pendingDestination == null) {
            return;
        }

        if (deliveryObservedAt == Long.MIN_VALUE) {
            deliveryObservedAt = timestamp;
            return;
        }

        if (timestamp <= deliveryObservedAt) {
            return;
        }

        try {
            applyMode(level, golem, pendingDestination);
        } finally {
            pendingDestination = null;
            pendingItem = null;
            pendingStack = null;
            deliveryObservedAt = Long.MIN_VALUE;
        }
    }

    private void rememberDestination(final ServerLevel level, final CopperGolem golem) {
        Optional<WalkTarget> walkTarget = golem.getBrain().getMemory(MemoryModuleType.WALK_TARGET);
        if (walkTarget.isEmpty()) {
            return;
        }

        BlockPos target = walkTarget.get().getTarget().currentBlockPosition();
        if (getDestinationContainer(level, target) != null) {
            pendingDestination = target.immutable();
            pendingItem = golem.getMainHandItem().getItem();
            pendingStack = golem.getMainHandItem().copy();
            deliveryObservedAt = Long.MIN_VALUE;
        }
    }

    private void applyMode(final ServerLevel level, final CopperGolem golem, final BlockPos position) {
        GolemMode mode = modeStore.get(golem);
        if (mode == GolemMode.VANILLA) {
            return;
        }

        Container container = getDestinationContainer(level, position);
        if (container == null) {
            return;
        }

        if (pendingItem != null) {
            boolean protectLabels = chestRoleStore.get(level, position) == ChestRole.SORTED;
            if (protectLabels && pendingStack != null) {
                FilterChest.moveOneBatchToLane(container, pendingStack, 16);
            }
            FilterChest.normalizeItem(container, pendingItem, protectLabels);
        }
        container.setChanged();
    }

    private static @Nullable Container getDestinationContainer(final ServerLevel level, final BlockPos position) {
        BlockState state = level.getBlockState(position);
        if (!state.is(Blocks.CHEST) && !state.is(Blocks.TRAPPED_CHEST)) {
            return null;
        }
        if (ChestBlock.isChestBlockedAt(level, position)) {
            return null;
        }

        BlockEntity blockEntity = level.getBlockEntity(position);
        if (!(blockEntity instanceof ChestBlockEntity)) {
            return null;
        }
        if (blockEntity instanceof BaseContainerBlockEntity containerBlockEntity && containerBlockEntity.isLocked()) {
            return null;
        }

        ChestBlock chestBlock = (ChestBlock) state.getBlock();
        Container container = ChestBlock.getContainer(chestBlock, state, level, position, false);
        return container == null || !container.getEntitiesWithContainerOpen().isEmpty() ? null : container;
    }

}
