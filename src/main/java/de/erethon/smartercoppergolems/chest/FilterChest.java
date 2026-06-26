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
        // L1 I1 I1 L2 I2 I2 L3 I3 I3
        // □  □  □  □  □  □  □  □  □
        // □  □  □  □  □  □  □  □  □
        // □  □  □  □  □  □  □  □  □
        // <-- ROW_WIDTH -->
    }

    public static Optional<Lane> findLane(final Container container, final Item item) {
        // SmarterCopperGolems.log("# Looking for lane, Item entry point");
        return findLane(container, new ItemStack(item, 1));
    }

    // Returns lane of a chest where stack can be placed
    public static Optional<Lane> findLane(final Container container, final ItemStack stack) {
        // SmarterCopperGolems.log("# Looking for lane with ItemStack");
        // SmarterCopperGolems.log("    ItemStack(" + stack.getHoverName().getString() + ") x " + stack.getCount() + " -> Container(" + container.getContainerSize() + ")");
        // Iterate over all Rows
        for (int row = 0; row < container.getContainerSize() / ROW_WIDTH; row++) {
            int labelSlot = row * ROW_WIDTH + LABEL_COLUMN;
            if (container.getItem(labelSlot).is(stack.getItem())) {
                Lane lane = new Lane(row);
                if (lane.capacityFor(container, stack) > 0) {
                    // Return lane
                    // SmarterCopperGolems.log("    Lane found!");
                    return Optional.of(lane);
                }
            }
        }
        // Return empty
        // SmarterCopperGolems.log("    No lane !");
        return Optional.empty();
    }

    // Reorder all misplaced items within container
    public static Optional<Move> findMisplacedStack(final Container container) {
        // Iterate over all container slots
        for (int sourceSlot = 0; sourceSlot < container.getContainerSize(); sourceSlot++) {
            // Skip label slots; label slots cannot be misplaced!
            if (isLabelSlot(sourceSlot)) {
                continue;
            }
            // get stack on current slot
            ItemStack stack = container.getItem(sourceSlot);
            // nothing inside, nothing happens
            if (stack.isEmpty()) {
                continue;
            }
            // find wellplaced lane of current stack
            Optional<Lane> target = findLane(container, stack);
            // Is the current stack misplaced?
            if (target.isPresent() && sourceSlot / ROW_WIDTH != target.get().row()) {
                // Move it
                return Optional.of(new Move(sourceSlot, target.get()));
            }
        }
        // Leave it
        return Optional.empty();
    }

    // insert item into lane of container
    public static int insert(final Container container, final Lane lane, final ItemStack stack) {
        // number of inserted items
        int inserted = 0;
        // Iterate over lane unless stack get's empty before
        for (int slot = lane.firstSlot(); slot <= lane.lastSlot() && !stack.isEmpty(); slot++) {
            // Is there an item stack within that slot?
            ItemStack existing = container.getItem(slot);
            // If there is no item or the item does not equal stack's item, continue searching
            if (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, stack)) {
                continue;
            }
            // Get number of moved items;
            // Number of free places or fully inserted stack size if possible
            int moved = Math.min(container.getMaxStackSize(existing) - existing.getCount(), stack.getCount());
            // Add moved stack items to existing stack
            existing.grow(moved);
            // Reduce inserted stack by moved items
            stack.shrink(moved);
            // Moved items are inserted, build sum
            inserted += moved;
            // write back existing stack to container
            container.setItem(slot, existing);
        }
        // Iterate SAME WAY AGAIN over lane unless stack get's empty before
        for (int slot = lane.firstSlot(); slot <= lane.lastSlot() && !stack.isEmpty(); slot++) {
            // This time ignore all slots that are not empty
            if (!container.getItem(slot).isEmpty()) {
                continue;
            }
            // Fully inserted stack size or max stackable size of inserted stack else
            // If slot is empty, normal case is fully inserted stack size here
            int moved = Math.min(container.getMaxStackSize(stack), stack.getCount());
            // Create new stack at slot
            ItemStack placed = stack.copy();
            // Add moved stack items to new stack
            placed.setCount(moved);
            // Reduce inserted stack by moved items
            stack.shrink(moved);
            // Moved items are inserted, build sum
            inserted += moved;
            // Write back new stack to container
            container.setItem(slot, placed);
        }
        // Return number of inserted items
        return inserted;
    }

    /** Moves at most one normal copper-golem batch from a wrong row into its labelled row. */
    public static int moveOneBatchToLane(final Container container, final ItemStack template, final int maxItems) {
        // Iterate over all destination container slots
        for (int sourceSlot = 0; sourceSlot < container.getContainerSize(); sourceSlot++) {
            // Skip label slots; never touch label slots
            if (isLabelSlot(sourceSlot)) {
                continue;
            }
            // Get item stack within that slot
            ItemStack source = container.getItem(sourceSlot);
            // If the existing item stack is not equal to current stack's item, continue searching
            if (!ItemStack.isSameItemSameComponents(source, template)) {
                continue;
            }
            // Find wellplaced lane of existing stack
            Optional<Lane> lane = findLane(container, source);
            // If there is no wellplaced lane OR the existing stack already is in the right location, continue searching
            if (lane.isEmpty() || sourceSlot / ROW_WIDTH == lane.get().row()) {
                continue;
            }
            // Take all existing Items, or what the destination container can hold but max. 16 items,
            int amount = Math.min(maxItems, Math.min(source.getCount(), lane.get().capacityFor(container, source)));
            // Copy Source item
            ItemStack batch = source.copy();
            // Set taken amount
            batch.setCount(amount);
            // Insert taken amount
            int moved = insert(container, lane.get(), batch);
            // Something has been moved?
            if (moved > 0) {
                // Reduce source stack by moved items
                source.shrink(moved);
                // Set slot empty or put back the rest
                container.setItem(sourceSlot, source.isEmpty() ? ItemStack.EMPTY : source);
            }
            // Return amount of moved items
            return moved;
        }
        // Return 0 else
        return 0;
    }

    public static void normalizeItem(final Container container, final Item item, final boolean protectLabels) {
        // Iterate over all container slots
        for (int firstSlot = 0; firstSlot < container.getContainerSize(); firstSlot++) {
            // Skip label slots if they are protected
            if (protectLabels && isLabelSlot(firstSlot)) {
                continue;
            }
            // Get item stack within that slot
            ItemStack first = container.getItem(firstSlot);
            // If it is not the expected item continue looking
            if (!first.is(item)) {
                continue;
            }
            // Get max stacksize of that item
            int maxStackSize = container.getMaxStackSize(first);
            // Iterate over all slots after the current slot until it has not reached maximum capacity
            for (int candidateSlot = firstSlot + 1; candidateSlot < container.getContainerSize() && first.getCount() < maxStackSize; candidateSlot++) {
                if (protectLabels && isLabelSlot(candidateSlot)) {
                    continue;
                }
                // Get the item of the second slot
                ItemStack candidate = container.getItem(candidateSlot);
                // If they are not the same continue
                if (!ItemStack.isSameItemSameComponents(first, candidate)) {
                    continue;
                }
                // move all items of the second slot or at least what the first slot can hold
                int moved = Math.min(maxStackSize - first.getCount(), candidate.getCount());
                // Add moved stack items to first stack
                first.grow(moved);
                // Reduce second stack by moved items
                candidate.shrink(moved);
                // Set slot empty or put back the rest
                container.setItem(candidateSlot, candidate.isEmpty() ? ItemStack.EMPTY : candidate);
            }
            // Put back the normalized first slot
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
            // Iterate from first to last storage slot
            for (int slot = firstSlot(); slot <= lastSlot(); slot++) {
                // Get existing item
                ItemStack existing = container.getItem(slot);
                // If empty add max stack size of item to cpacity
                // SmarterCopperGolems.log("        slot(" + slot + ") is " + existing.getHoverName().getString() + "(" + existing.getCount() + ")");
                if (existing.isEmpty()) {
                    // SmarterCopperGolems.log("            + " + container.getMaxStackSize(stack));
                    capacity += container.getMaxStackSize(stack);
                // Else add remaining stack size of item to cpacity if items are euqal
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
