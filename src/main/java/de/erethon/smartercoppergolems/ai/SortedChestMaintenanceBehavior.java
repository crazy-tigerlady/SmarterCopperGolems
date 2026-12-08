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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** Slowly moves one 16-item batch into its labelled lane inside a SORTED chest. */
public final class SortedChestMaintenanceBehavior extends Behavior<CopperGolem> {
    private static final int HORIZONTAL_RADIUS = 32;
    private static final int VERTICAL_RADIUS = 8;
    private static final long SEARCH_INTERVAL_TICKS = 10L;
    private static final int INTERACTION_TICKS = 60;
    private static final int BATCH_SIZE = 16;
    private static final long VANILLA_YIELD_TICKS = 140L;
    private final GolemModeStore modeStore;
    private final ChestRoleStore roleStore;
    private @Nullable Target target;
    private @Nullable Container activeContainer;
    private State state = State.DONE;
    private int interactionTicks;
    private long nextStartTime;
    private long nextSearchTime;
    // Both a repaired stack and an overflow handoff count as completed maintenance work.
    private boolean completedTask;

    public SortedChestMaintenanceBehavior(final GolemModeStore modeStore, final ChestRoleStore roleStore) {
        super(Map.of());
        this.modeStore = modeStore;
        this.roleStore = roleStore;
    }

    @Override
    protected boolean checkExtraStartConditions(final ServerLevel level, final CopperGolem golem) {
        if (modeStore.get(golem) != GolemMode.SORT
            || !golem.getMainHandItem().isEmpty()
            || golem.isLeashed()
            || golem.isPanicking()
            || level.getGameTime() < nextStartTime
            || level.getGameTime() < nextSearchTime
            || golem.getBrain().getMemory(MemoryModuleType.WALK_TARGET).isPresent()
            || golem.getBrain().getMemory(MemoryModuleType.TRANSPORT_ITEMS_COOLDOWN_TICKS).isPresent()) {
            return false;
        }
        long gameTime = level.getGameTime();
        target = findTarget(level, golem);
        if (target == null) {
            nextSearchTime = gameTime + SEARCH_INTERVAL_TICKS;
        }
        return target != null;
    }

    @Override
    protected void start(final ServerLevel level, final CopperGolem golem, final long timestamp) {
        state = State.TRAVELLING;
        completedTask = false;
        suppressVanillaTransport(golem);
    }

    @Override
    protected boolean canStillUse(final ServerLevel level, final CopperGolem golem, final long timestamp) {
        return state != State.DONE && modeStore.get(golem) == GolemMode.SORT;
    }

    @Override
    protected boolean timedOut(final long timestamp) {
        return false;
    }

    @Override
    protected void tick(final ServerLevel level, final CopperGolem golem, final long timestamp) {
        suppressVanillaTransport(golem);
        if (target == null) {
            state = State.DONE;
            return;
        }
        if (state == State.TRAVELLING) {
            travelToChest(level, golem);
        } else if (state == State.GETTING) {
            getFromWrongLane(level, golem);
        } else if (state == State.OVERFLOWING) {
            takeOverflowStack(level, golem);
        } else if (state == State.DROPPING) {
            putIntoCorrectLane(level, golem);
        }
    }

    @Override
    protected void stop(final ServerLevel level, final CopperGolem golem, final long timestamp) {
        closeChest(golem);
        golem.getNavigation().stop();
        golem.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        golem.getBrain().eraseMemory(MemoryModuleType.TRANSPORT_ITEMS_COOLDOWN_TICKS);
        if (completedTask) {
            nextStartTime = timestamp + VANILLA_YIELD_TICKS;
        } else {
            nextSearchTime = timestamp + SEARCH_INTERVAL_TICKS;
        }
        target = null;
        state = State.DONE;
    }

    private void travelToChest(final ServerLevel level, final CopperGolem golem) {
        Container container = availableContainer(level, target.position(), null);
        FilterChest.Move move = target.move();
        Integer overflowSourceSlot = target.overflowSourceSlot();
        if (container == null
            || (move != null && !isStillMovable(container, move))
            || (overflowSourceSlot != null && !FilterChest.isOverflowStack(container, overflowSourceSlot))) {
            state = State.DONE;
            return;
        }
        if (!isWithinInteractionRange(golem, target.position())) {
            BehaviorUtils.setWalkAndLookTargetMemories(golem, target.position(), 1.0F, 0);
            return;
        }
        activeContainer = availableContainer(level, target.position(), golem);
        if (activeContainer == null) {
            state = State.DONE;
            return;
        }
        activeContainer.startOpen(golem);
        golem.setOpenedChestPos(target.position());
        golem.setState(CopperGolemState.GETTING_ITEM);
        interactionTicks = 0;
        // Select the task only after the golem reaches and opens the chest.
        state = move != null ? State.GETTING : State.OVERFLOWING;
    }

    private void getFromWrongLane(final ServerLevel level, final CopperGolem golem) {
        FilterChest.Move move = target.move();
        if (activeContainer == null || move == null
            || availableContainer(level, target.position(), golem) == null
            || !isStillMovable(activeContainer, move)) {
            state = State.DONE;
            return;
        }
        holdStill(golem, target.position());
        if (++interactionTicks == 9) {
            golem.playSound(SoundEvents.COPPER_GOLEM_ITEM_GET);
        }
        if (interactionTicks < INTERACTION_TICKS) {
            return;
        }

        ItemStack source = activeContainer.getItem(move.sourceSlot());
        int capacity = move.destination().capacityFor(activeContainer, source);
        int amount = Math.min(BATCH_SIZE, Math.min(source.getCount(), capacity));
        if (amount <= 0) {
            state = State.DONE;
            return;
        }
        ItemStack carried = activeContainer.removeItem(move.sourceSlot(), amount);
        activeContainer.setChanged();
        golem.setItemSlot(EquipmentSlot.MAINHAND, carried);
        golem.setGuaranteedDrop(EquipmentSlot.MAINHAND);
        golem.setState(CopperGolemState.DROPPING_ITEM);
        interactionTicks = 0;
        state = State.DROPPING;
    }

    private void takeOverflowStack(final ServerLevel level, final CopperGolem golem) {
        // Read the source slot selected during the non-mutating search.
        Integer sourceSlot = target.overflowSourceSlot();
        // Abort if the chest or candidate changed while the golem was travelling.
        if (activeContainer == null || sourceSlot == null
            || availableContainer(level, target.position(), golem) == null
            || !FilterChest.isOverflowStack(activeContainer, sourceSlot)) {
            state = State.DONE;
            return;
        }
        // Keep the golem at the source chest during its item-get interaction.
        holdStill(golem, target.position());
        // Play the same pickup sound used by ordinary maintenance retrieval.
        if (++interactionTicks == 9) {
            golem.playSound(SoundEvents.COPPER_GOLEM_ITEM_GET);
        }
        // Wait for the full interaction window before removing anything.
        if (interactionTicks < INTERACTION_TICKS) {
            return;
        }

        // Take only one normal copper-golem batch so vanilla can route it safely.
        ItemStack source = activeContainer.getItem(sourceSlot);
        int amount = Math.min(BATCH_SIZE, source.getCount());
        // Remove the bounded batch from the chest into the golem's hand.
        ItemStack carried = activeContainer.removeItem(sourceSlot, amount);
        // Leave the chest and golem inventory in sync before relinquishing control.
        activeContainer.setChanged();
        // Preserve the item if the golem dies before vanilla can deliver it.
        golem.setItemSlot(EquipmentSlot.MAINHAND, carried);
        golem.setGuaranteedDrop(EquipmentSlot.MAINHAND);
        // Clear the source-chest target so delivery tracking cannot mistake it for the destination.
        golem.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        // Let vanilla transport select another sorted lane or its ordinary-chest fallback.
        golem.getBrain().eraseMemory(MemoryModuleType.TRANSPORT_ITEMS_COOLDOWN_TICKS);
        // Mark this as completed work so maintenance yields to transport afterward.
        completedTask = true;
        // Stop maintenance; the carried batch is now owned by the golem and vanilla routing.
        state = State.DONE;
    }

    private void putIntoCorrectLane(final ServerLevel level, final CopperGolem golem) {
        FilterChest.Move move = target.move();
        if (activeContainer == null || move == null || availableContainer(level, target.position(), golem) == null) {
            state = State.DONE;
            return;
        }
        holdStill(golem, target.position());
        if (++interactionTicks == 9) {
            golem.playSound(SoundEvents.COPPER_GOLEM_ITEM_DROP);
        }
        if (interactionTicks < INTERACTION_TICKS) {
            return;
        }

        ItemStack carried = golem.getMainHandItem();
        FilterChest.insert(activeContainer, move.destination(), carried);
        boolean returnedToSource = carried.isEmpty() || returnItemToSource(activeContainer, move.sourceSlot(), carried);
        if (!returnedToSource) {
            activeContainer.setChanged();
            state = State.DONE;
            return;
        }
        activeContainer.setChanged();
        golem.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        completedTask = true;
        state = State.DONE;
    }

    private static boolean returnItemToSource(final Container container, final int sourceSlot, final ItemStack carried) {
        ItemStack existing = container.getItem(sourceSlot);
        if (existing.isEmpty()) {
            container.setItem(sourceSlot, carried.copy());
            carried.setCount(0);
            return true;
        }
        if (ItemStack.isSameItemSameComponents(existing, carried)
            && container.getMaxStackSize(existing) - existing.getCount() >= carried.getCount()) {
            existing.grow(carried.getCount());
            container.setItem(sourceSlot, existing);
            carried.setCount(0);
            return true;
        }
        return false;
    }

    private static boolean isStillMovable(final Container container, final FilterChest.Move move) {
        ItemStack source = container.getItem(move.sourceSlot());
        return !source.isEmpty() && move.destination().capacityFor(container, source) > 0;
    }

    private static void holdStill(final CopperGolem golem, final BlockPos position) {
        golem.getNavigation().stop();
        BehaviorUtils.setWalkAndLookTargetMemories(golem, position, 1.0F, 0);
    }

    private static boolean isWithinInteractionRange(final CopperGolem golem, final BlockPos position) {
        return golem.position().distanceToSqr(position.getCenter()) <= 4.0;
    }

    private static void suppressVanillaTransport(final CopperGolem golem) {
        golem.getBrain().setMemory(MemoryModuleType.TRANSPORT_ITEMS_COOLDOWN_TICKS, 2);
    }

    private void closeChest(final CopperGolem golem) {
        if (activeContainer != null) {
            activeContainer.stopOpen(golem);
            activeContainer = null;
        }
        golem.clearOpenedChestPos();
        golem.setState(CopperGolemState.IDLE);
    }

    // Find repair and overflow tasks without modifying containers during the search.
    private @Nullable Target findTarget(final ServerLevel level, final CopperGolem golem) {
        Target bestMove = null;
        double bestMoveDistance = Double.MAX_VALUE;
        Target bestOverflow = null;
        double bestOverflowDistance = Double.MAX_VALUE;
        // Search only the indexed sorted chests in the golem's existing maintenance range.
        BlockPos origin = golem.blockPosition();
        for (BlockPos position : roleStore.getSortedChestsInRange(level, origin, HORIZONTAL_RADIUS, VERTICAL_RADIUS)) {
            if (roleStore.get(level, position) != ChestRole.SORTED) {
                roleStore.removeFromIndex(level, position);
                continue;
            }
            Container container = availableContainer(level, position, null);
            if (container == null) {
                continue;
            }
            // Repairs remain eligible on every search, independently of the normalization timer.
            Optional<FilterChest.Move> move = FilterChest.findMisplacedStack(container);
            double distance = position.distToCenterSqr(golem.position());
            if (move.isPresent() && distance < bestMoveDistance) {
                bestMove = new Target(position.immutable(), move.get(), null);
                bestMoveDistance = distance;
            }
            // Overflow handoffs are considered only when no local lane can accept the stack.
            Optional<Integer> overflowSourceSlot = FilterChest.findOverflowStack(container);
            if (overflowSourceSlot.isPresent() && distance < bestOverflowDistance) {
                bestOverflow = new Target(position.immutable(), null, overflowSourceSlot.get());
                bestOverflowDistance = distance;
            }
        }
        // Prefer local repairs; overflow handoffs are a fallback when no lane can accept the stack.
        return bestMove != null ? bestMove : bestOverflow;
    }

    private static @Nullable Container availableContainer(final ServerLevel level, final BlockPos position, final @Nullable CopperGolem user) {
        BlockState state = level.getBlockState(position);
        if (!(state.getBlock() instanceof ChestBlock chestBlock) || ChestBlock.isChestBlockedAt(level, position)) {
            return null;
        }
        BlockEntity blockEntity = level.getBlockEntity(position);
        if (blockEntity instanceof BaseContainerBlockEntity blockEntityContainer && blockEntityContainer.isLocked()) {
            return null;
        }
        Container container = ChestBlock.getContainer(chestBlock, state, level, position, false);
        if (container == null || container.getEntitiesWithContainerOpen().stream().anyMatch(openUser -> openUser != user)) {
            return null;
        }
        return container;
    }

    private enum State {
        TRAVELLING,
        GETTING,
        OVERFLOWING,
        DROPPING,
        DONE
    }

    private record Target(
        BlockPos position,
        FilterChest.@Nullable Move move,
        @Nullable Integer overflowSourceSlot
    ) {
    }
}
