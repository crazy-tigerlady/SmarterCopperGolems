package de.erethon.smartercoppergolems.chest;

import java.util.Optional;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class FilterChest {
    private static final int ROW_WIDTH = 9;
    private static final int LABEL_COLUMN = 0;
    private static final int FIRST_STORAGE_COLUMN = 1;

    private FilterChest() {
    }

    public static Optional<Lane> findLane(final Container container, final Item item) {
        return findLane(container, new ItemStack(item, 1));
    }

    public static Optional<Lane> findLane(final Container container, final ItemStack stack) {
        for (int row = 0; row < container.getContainerSize() / ROW_WIDTH; row++) {
            int labelSlot = row * ROW_WIDTH + LABEL_COLUMN;
            if (container.getItem(labelSlot).is(stack.getItem())) {
                Lane lane = new Lane(row);
                if (lane.capacityFor(container, stack) > 0) {
                    return Optional.of(lane);
                }
            }
        }
        return Optional.empty();
    }

    public static Optional<Move> findMisplacedStack(final Container container) {
        for (int sourceSlot = 0; sourceSlot < container.getContainerSize(); sourceSlot++) {
            if (isLabelSlot(sourceSlot)) {
                continue;
            }
            ItemStack stack = container.getItem(sourceSlot);
            if (stack.isEmpty()) {
                continue;
            }
            Optional<Lane> target = findLane(container, stack);
            if (target.isPresent() && sourceSlot / ROW_WIDTH != target.get().row()) {
                return Optional.of(new Move(sourceSlot, target.get()));
            }
        }
        return Optional.empty();
    }

    public static int insert(final Container container, final Lane lane, final ItemStack stack) {
        int inserted = 0;
        for (int slot = lane.firstSlot(); slot <= lane.lastSlot() && !stack.isEmpty(); slot++) {
            ItemStack existing = container.getItem(slot);
            if (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, stack)) {
                continue;
            }
            int moved = Math.min(container.getMaxStackSize(existing) - existing.getCount(), stack.getCount());
            existing.grow(moved);
            stack.shrink(moved);
            inserted += moved;
            container.setItem(slot, existing);
        }
        for (int slot = lane.firstSlot(); slot <= lane.lastSlot() && !stack.isEmpty(); slot++) {
            if (!container.getItem(slot).isEmpty()) {
                continue;
            }
            int moved = Math.min(container.getMaxStackSize(stack), stack.getCount());
            ItemStack placed = stack.copy();
            placed.setCount(moved);
            stack.shrink(moved);
            inserted += moved;
            container.setItem(slot, placed);
        }
        return inserted;
    }

    /** Moves at most one normal copper-golem batch from a wrong row into its labelled row. */
    public static int moveOneBatchToLane(final Container container, final ItemStack template, final int maxItems) {
        for (int sourceSlot = 0; sourceSlot < container.getContainerSize(); sourceSlot++) {
            if (isLabelSlot(sourceSlot)) {
                continue;
            }
            ItemStack source = container.getItem(sourceSlot);
            if (!ItemStack.isSameItemSameComponents(source, template)) {
                continue;
            }
            Optional<Lane> lane = findLane(container, source);
            if (lane.isEmpty() || sourceSlot / ROW_WIDTH == lane.get().row()) {
                continue;
            }
            int amount = Math.min(maxItems, Math.min(source.getCount(), lane.get().capacityFor(container, source)));
            ItemStack batch = source.copy();
            batch.setCount(amount);
            int moved = insert(container, lane.get(), batch);
            if (moved > 0) {
                source.shrink(moved);
                container.setItem(sourceSlot, source.isEmpty() ? ItemStack.EMPTY : source);
            }
            return moved;
        }
        return 0;
    }

    public static void normalizeItem(final Container container, final Item item, final boolean protectLabels) {
        for (int firstSlot = 0; firstSlot < container.getContainerSize(); firstSlot++) {
            if (protectLabels && isLabelSlot(firstSlot)) {
                continue;
            }
            ItemStack first = container.getItem(firstSlot);
            if (!first.is(item)) {
                continue;
            }
            int maxStackSize = container.getMaxStackSize(first);
            for (int candidateSlot = firstSlot + 1; candidateSlot < container.getContainerSize() && first.getCount() < maxStackSize; candidateSlot++) {
                if (protectLabels && isLabelSlot(candidateSlot)) {
                    continue;
                }
                ItemStack candidate = container.getItem(candidateSlot);
                if (!ItemStack.isSameItemSameComponents(first, candidate)) {
                    continue;
                }
                int moved = Math.min(maxStackSize - first.getCount(), candidate.getCount());
                first.grow(moved);
                candidate.shrink(moved);
                container.setItem(candidateSlot, candidate.isEmpty() ? ItemStack.EMPTY : candidate);
            }
            container.setItem(firstSlot, first);
        }
    }

    private static boolean isLabelSlot(final int slot) {
        return slot % ROW_WIDTH == LABEL_COLUMN;
    }

    public record Lane(int row) {
        public int firstSlot() {
            return row * ROW_WIDTH + FIRST_STORAGE_COLUMN;
        }

        public int lastSlot() {
            return row * ROW_WIDTH + ROW_WIDTH - 1;
        }

        public int capacityFor(final Container container, final ItemStack stack) {
            int capacity = 0;
            for (int slot = firstSlot(); slot <= lastSlot(); slot++) {
                ItemStack existing = container.getItem(slot);
                if (existing.isEmpty()) {
                    capacity += container.getMaxStackSize(stack);
                } else if (ItemStack.isSameItemSameComponents(existing, stack)) {
                    capacity += container.getMaxStackSize(existing) - existing.getCount();
                }
            }
            return capacity;
        }
    }

    public record Move(int sourceSlot, Lane destination) {
    }
}
