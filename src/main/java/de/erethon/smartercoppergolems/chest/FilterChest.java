package de.erethon.smartercoppergolems.chest;

import java.util.List;
import java.util.ArrayList;
import java.util.Optional;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import de.erethon.smartercoppergolems.SmarterCopperGolems;

public final class FilterChest {
    private static final int ROW_WIDTH = 9;
    private static final int LABEL_COLUMN_L1 = 0;
    private static final int LABEL_COLUMN_L2 = 3;
    private static final int LABEL_COLUMN_L3 = 6;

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
            // Is one of the label items equal to current stack?
            ChestRowArea rowArea = rowArea(container, stack, row);
            // SmarterCopperGolems.log("    row(" + row + ") rowArea(" + rowArea + ")");
            if (rowArea != ChestRowArea.NOT_FOUND) {
                // Get Lane of index and target area found
                Lane lane = new Lane(row, rowArea);
                // Is free space left within then lane found
                if (lane.capacityFor(container, stack) > 0) {
                    // Return lane
                    // SmarterCopperGolems.log("    Lane found!");
                    return Optional.of(lane);
                }
                if (lane.rowArea == ChestRowArea.FIRST_OR_THIRD) {
                    Lane newlane = new Lane(row, ChestRowArea.THIRD);
                    if (newlane.capacityFor(container, stack) > 0) {
                        // Return third area lane in case of first area is full
                        // SmarterCopperGolems.log("    Lane found!");
                        return Optional.of(newlane);
                    }
                }
            }
        }
        // Return empty
        // SmarterCopperGolems.log("    No lane !");
        return Optional.empty();
    }

    // Reorder all misplaced items within container
    public static Optional<Move> findMisplacedStack(final Container container) {
        ItemStack lastLabel = container.getItem(0);

        // Iterate over all container slots
        for (int sourceSlot = 0; sourceSlot < container.getContainerSize(); sourceSlot++) {
            // Skip label slots; label slots cannot be misplaced!
            if (isLabelSlot(sourceSlot) > 0) {
                lastLabel = container.getItem(sourceSlot);
                continue;
            }
            // get stack on current slot
            ItemStack stack = container.getItem(sourceSlot);

            final boolean alreadyInPlace = ItemStack.isSameItemSameComponents(lastLabel, stack);
            // nothing inside, nothing happens; findLane also checks capacity -> early catch sorted full lanes
            if (stack.isEmpty() || alreadyInPlace) {
                continue;
            }

            // find wellplaced lane of current stack
            Optional<Lane> target = findLane(container, stack);
            // Is the current stack misplaced?
            if (isMisplaced(target, sourceSlot)) {
                // Move it
                return Optional.of(new Move(sourceSlot, target.get()));
            }
        }
        // Leave it
        return Optional.empty();
    }

    /** Finds a misplaced stack whose matching lane in this chest has no remaining capacity. */
    public static Optional<Integer> findOverflowStack(final Container container) {
        // Check each ordinary storage slot for an item that must be routed elsewhere.
        for (int sourceSlot = 0; sourceSlot < container.getContainerSize(); sourceSlot++) {
            // Return the first misplaced stack whose local matching lane is full.
            if (isOverflowStack(container, sourceSlot)) {
                return Optional.of(sourceSlot);
            }
        }
        // No stack needs to be handed back to vanilla transport.
        return Optional.empty();
    }

    /** Rechecks that a candidate still belongs to a full matching lane and is misplaced. */
    public static boolean isOverflowStack(final Container container, final int sourceSlot) {
        // Reject invalid indices and reserved label slots before inspecting contents.
        if (sourceSlot < 0 || sourceSlot >= container.getContainerSize() || isLabelSlot(sourceSlot) > 0) {
            return false;
        }
        // Read the candidate stack from its current source slot.
        ItemStack source = container.getItem(sourceSlot);
        // Empty slots cannot be overflow sources.
        if (source.isEmpty()) {
            return false;
        }
        // A stack with any local capacity can still be repaired inside this chest.
        if (findLane(container, source).isPresent()) {
            return false;
        }

        // Check every row because the same item may be labelled in more than one row.
        boolean hasMatchingLane = false;
        for (int row = 0; row < container.getContainerSize() / ROW_WIDTH; row++) {
            // Resolve this row's lane for the candidate item, if one is configured.
            ChestRowArea area = rowArea(container, source, row);
            // Ignore rows that do not label this item.
            if (area == ChestRowArea.NOT_FOUND) {
                continue;
            }
            // Remember that the item has a configured destination in this chest.
            hasMatchingLane = true;
            // A stack already inside any matching lane is not misplaced overflow.
            if (slotsForArea(row, area).contains(sourceSlot)) {
                return false;
            }
        }
        // Only misplaced items with a configured but full local lane are handed off.
        return hasMatchingLane;
    }

    // insert item into lane of container
    public static int insert(final Container container, final Lane lane, final ItemStack stack) {
        // number of inserted items
        int inserted = 0;

        inserted += insertIntoPartialStacks(container, lane, stack);
        inserted += insertIntoEmptyStacks(container, lane, stack);

        // Return number of inserted items
        return inserted;
    }

    private static int insertIntoPartialStacks(final Container container, final Lane lane, final ItemStack stack){
        int inserted = 0;
        // Iterate over lane unless stack get's empty before
        for (int slot = lane.firstSlot(); slot <= lane.lastSlot() && !stack.isEmpty(); slot++) {
            final int labelSlot = isLabelSlot(slot);
            ItemStack existing = container.getItem(slot);

            if(labelSlot > 0) {
                if (!canUseLabelAsStorage(container, slot)) { continue; }
            }

            // Is there an item stack within that slot?
            if (existing.isEmpty()) { continue; }
            // If there is no item or the item does not equal stack's item, continue searching
            if (!ItemStack.isSameItemSameComponents(existing, stack)) { continue; }

            // Get number of moved items;
            // Number of free places or fully inserted stack size if possible
            final int freeSpace = container.getMaxStackSize(existing) - existing.getCount();
            final int moved = Math.min(freeSpace, stack.getCount());
            // Add moved stack items to existing stack
            existing.grow(moved);
            // Reduce inserted stack by moved items
            stack.shrink(moved);
            // Moved items are inserted, build sum
            inserted += moved;
            // write back existing stack to container
            container.setItem(slot, existing);
        }

        return inserted;
    }

    private static int insertIntoEmptyStacks(final Container container, final Lane lane, final ItemStack stack) {
        int inserted = 0;
        // Iterate over lane unless stack get's empty before
        for (int slot = lane.firstSlot(); slot <= lane.lastSlot() && !stack.isEmpty(); slot++) {
            // This time ignore all slots that are not empty
            if (!container.getItem(slot).isEmpty()) { continue; }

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

        return inserted;
    }

    private static boolean canUseLabelAsStorage (final Container container, final int slot) {
        final ItemStack existing = container.getItem(slot);

        // Label 1 can never be used as normal storage
        if (isLabelSlot(slot) == 1) { return false; }

        // Equal follow up labels can be used as storage
        final boolean equalToLastLabel = ItemStack.isSameItemSameComponents(existing, container.getItem(slot - 3));

        return equalToLastLabel;
    }

    /** Moves at most one normal copper-golem batch from a wrong area into its labelled area. */
    public static int moveOneBatchToLane(final Container container, final ItemStack template, final int maxHandItems) {
        // Iterate over all destination container slots
        for (int sourceSlot = 0; sourceSlot < container.getContainerSize(); sourceSlot++) {
            // Skip label slots; never touch label slots
            if (isLabelSlot(sourceSlot) > 0) {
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
            if (lane.isEmpty() || lane.get().sameLocation(sourceSlot)) {
                continue;
            }
            final int availableCapacity = lane.get().capacityFor(container, source);
            final int availableItems = source.getCount();
            // Take all existing Items, or what the destination container can hold but max. 16 items,
            int amount = Math.min(maxHandItems, Math.min(availableItems, availableCapacity));
            // Copy Source item
            ItemStack golemsHand = source.copy();
            // Set taken amount
            golemsHand.setCount(amount);
            // Insert taken amount into new area of same chest
            int moved = insert(container, lane.get(), golemsHand);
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

    public static void normalizeLane(Container container, Lane lane, Item item, boolean protectLabels) {
        // Convert the lane bounds into an ordered slot list for the shared normalizer.
        List<Integer> slots = new ArrayList<>();
        for (int slot = lane.firstSlot(); slot <= lane.lastSlot(); slot++) {
            slots.add(slot);
        }
        // Later slots can supply items only to earlier slots in this lane.
        normalizeSlots(container, slots, item, protectLabels);
    }

    public static void normalizeItem(final Container container, final Item item, final boolean protectLabels) {
        // Preserve the existing API for callers that do not need to know whether anything changed.
        normalizeItemChanged(container, item, protectLabels);
    }

    // Return whether normalization moved at least one item, for callers that need change tracking.
    private static boolean normalizeItemChanged(final Container container, final Item item, final boolean protectLabels) {
        boolean changed = false;
        // Resolve each row independently because its labels may allow a different area.
        for (int row = 0; row < container.getContainerSize() / ROW_WIDTH; row++) {
            if (!protectLabels) {
                // Without protected labels, every slot in this row may join the same pool.
                List<Integer> slots = slotsInRange(row * ROW_WIDTH, (row + 1) * ROW_WIDTH - 1);
                changed |= normalizeSlots(container, slots, item, false);
                continue;
            }

            // Use a one-item template to identify matching labels without changing chest contents.
            ChestRowArea area = rowArea(container, new ItemStack(item, 1), row);
            if (area == ChestRowArea.NOT_FOUND) {
                continue;
            }
            // Ignore unrelated areas, including overlapping ranges that do not match these labels.
            changed |= normalizeSlots(container, slotsForArea(row, area), item, true);
        }
        return changed;
    }

    private static List<Integer> slotsForArea(final int row, final ChestRowArea area) {
        // Convert row-relative lane positions to absolute container slot indices.
        int rowStart = row * ROW_WIDTH;
        if (area == ChestRowArea.FIRST_OR_THIRD) {
            // Treat slots 0-2 and 6-8 as one ordered pool, while excluding the different label at 3.
            List<Integer> slots = slotsInRange(rowStart, rowStart + 2);
            slots.addAll(slotsInRange(rowStart + 6, rowStart + 8));
            return slots;
        }

        // Other lane types are contiguous and expose their bounds as row-relative indices.
        return slotsInRange(rowStart + area.firstSlot(), rowStart + area.lastSlot());
    }

    private static List<Integer> slotsInRange(final int firstSlot, final int lastSlot) {
        List<Integer> slots = new ArrayList<>();
        // The end index is inclusive; ascending order defines which stacks are filled first.
        for (int slot = firstSlot; slot <= lastSlot; slot++) {
            slots.add(slot);
        }
        return slots;
    }

    private static boolean normalizeSlots(final Container container, final List<Integer> slots, final Item item, final boolean protectLabels) {
        boolean changed = false;
        // Earlier slots are destinations, including empty storage slots within the selected lane.
        for (int leftIndex = 0; leftIndex < slots.size(); leftIndex++) {
            int leftSlot = slots.get(leftIndex);
            ItemStack leftStack = container.getItem(leftSlot);
            if (!leftStack.isEmpty() && !leftStack.is(item)) {
                continue;
            }

            // Pull matching items only from later slots in this label-selected lane.
            for (int rightIndex = leftIndex + 1; rightIndex < slots.size(); rightIndex++) {
                int rightSlot = slots.get(rightIndex);
                ItemStack rightStack = container.getItem(rightSlot);
                // Empty destinations accept the first compatible donor; partial stacks require a match.
                if (!leftStack.isEmpty() && !ItemStack.isSameItemSameComponents(leftStack, rightStack)) {
                    continue;
                }
                // Items with different components cannot be merged, even if their base item matches.
                if (rightStack.isEmpty() || !rightStack.is(item)) {
                    continue;
                }

                // A protected label may donate only its excess; non-label sources may be emptied.
                int movable = movableItemCount(rightStack, rightSlot, protectLabels);
                // Respect the destination's stack limit, including containers with custom limits.
                int max = container.getMaxStackSize(rightStack);
                int freeSpace = leftStack.isEmpty() ? max : container.getMaxStackSize(leftStack) - leftStack.getCount();
                // Move no more than both the destination can accept and the source is allowed to give.
                int moved = Math.min(freeSpace, movable);
                if (moved == 0) {
                    continue;
                }

                // Create a destination stack when filling an earlier empty storage slot.
                if (leftStack.isEmpty()) {
                    leftStack = rightStack.copy();
                    leftStack.setCount(moved);
                } else {
                    // Update the existing destination by the same amount removed from the source.
                    leftStack.grow(moved);
                }
                rightStack.shrink(moved);
                // Write the destination and preserve the canonical empty representation.
                container.setItem(leftSlot, leftStack);
                container.setItem(rightSlot, rightStack.isEmpty() ? ItemStack.EMPTY : rightStack);
                changed = true;
                // A newly filled stack is ready to accept more compatible items only if it has room.
                if (leftStack.getCount() >= container.getMaxStackSize(leftStack)) {
                    break;
                }
            }

        }
        return changed;
    }

    private static int movableItemCount(final ItemStack stack, final int slot, final boolean protectLabels) {
        // Leave the label's required single item in place when labels are protected.
        int minimumRemaining = protectLabels && isLabelSlot(slot) > 0 ? 1 : 0;
        // Empty and one-item labels therefore have no transferable contents.
        return Math.max(0, stack.getCount() - minimumRemaining);
    }

    private static int isLabelSlot(final int slot) {
        return switch (slot % ROW_WIDTH) {
            case LABEL_COLUMN_L1 -> 1;
            case LABEL_COLUMN_L2 -> 2;
            case LABEL_COLUMN_L3 -> 3;
            default -> 0;
        };
    }

    private static ChestRowArea rowArea(final Container container, final ItemStack stack, final int row) {
        // Get label slots
        final int labelSlotL1 = row * ROW_WIDTH + LABEL_COLUMN_L1;
        final int labelSlotL2 = row * ROW_WIDTH + LABEL_COLUMN_L2;
        final int labelSlotL3 = row * ROW_WIDTH + LABEL_COLUMN_L3;

        final boolean equalToL1 = container.getItem(labelSlotL1).is(stack.getItem());
        final boolean equalToL2 = container.getItem(labelSlotL2).is(stack.getItem());
        final boolean equalToL3 = container.getItem(labelSlotL3).is(stack.getItem());
        final boolean emptyL2 = container.getItem(labelSlotL2).isEmpty();
        final boolean emptyL3 = container.getItem(labelSlotL3).isEmpty();

        final boolean extendToL2 = emptyL2 || equalToL2;
        final boolean extendToL3 = emptyL3 || equalToL3;

        // Is one of the label items equal to stack item?
        if (equalToL1) {
            if (extendToL2) {
                if (extendToL3) {
                    return ChestRowArea.FIRST_TO_THIRD;
                }
                return ChestRowArea.FIRST_TO_SECOND;
            }

            if (equalToL3) {
                return ChestRowArea.FIRST_OR_THIRD;
            }
            return ChestRowArea.FIRST;
        }
        if (equalToL2) {
            if (extendToL3) {
                return ChestRowArea.SECOND_TO_THIRD;
            }
            return ChestRowArea.SECOND;
        }
        if (equalToL3) {
            return ChestRowArea.THIRD;
            }
        return ChestRowArea.NOT_FOUND;
    }

    private static boolean isMisplaced(final Optional<Lane> target, final int sourceSlot) {
        // Is there a wellplaced lane inside this container?
        if (!target.isPresent()) {
            return false;
        }
        // Is the wellplaced loaction NOT equal to stack's current location?
        return !target.get().sameLocation(sourceSlot);
    }

    public record Lane(int row, ChestRowArea rowArea) {
        public int firstSlot() {
            return (row * ROW_WIDTH) + rowArea.firstSlot();
        }

        public int lastSlot() {
            return (row * ROW_WIDTH) + rowArea.lastSlot();
        }

        public boolean sameLocation(final int sourceSlot) {
            return sourceSlot >= firstSlot() && sourceSlot <= lastSlot();
        }

        public int capacityFor(final Container container, final ItemStack stack) {
            // SmarterCopperGolems.log("# Capacity check");
            // SmarterCopperGolems.log("    ItemStack(" + stack.getHoverName().getString() + ") -> Container(" + container.getContainerSize() + ")");
            int capacity = 0;
            // Iterate from first to last storage slot
            // SmarterCopperGolems.log("    slot(" + firstSlot() + " to " + lastSlot() + ")" );
            for (int slot = firstSlot(); slot <= lastSlot(); slot++) {
                // Get existing item
                // SmarterCopperGolems.log("        slot(" + slot + ") is " + existing.getHoverName().getString() + "(" + existing.getCount() + ")");
                capacity += calcSlotCapacity(container, slot, stack);
            }
            // SmarterCopperGolems.log("    final capacity -> " + capacity );
            return capacity;
        }

        private int calcSlotCapacity(final Container container, final int slot, final ItemStack insert) {
            final ItemStack existing = container.getItem(slot);
            final int labelSlot = isLabelSlot(slot);

            // If empty add max stack size of item to cpacity
            if (existing.isEmpty()) {
                // SmarterCopperGolems.log("            + " + container.getMaxStackSize(stack));
                return container.getMaxStackSize(insert);
            }

            // Else add remaining stack size of item to cpacity if items are euqal
            final boolean matchingItem = ItemStack.isSameItemSameComponents(existing, insert);
            if (!matchingItem) { return 0; }

            if (labelSlot > 0) {
                if (!canUseLabelAsStorage(container, slot)) { return 0; }
            }
            // SmarterCopperGolems.log("            + " + (container.getMaxStackSize(existing) - existing.getCount()));
            return (container.getMaxStackSize(existing) - existing.getCount());
        }
    }

    public record Move(int sourceSlot, Lane destination) {
    }
}
