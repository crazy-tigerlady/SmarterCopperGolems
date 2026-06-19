package de.erethon.smartercoppergolems.golem;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import de.erethon.smartercoppergolems.ai.SortedChestRouting;
import de.erethon.smartercoppergolems.chest.ChestRole;
import de.erethon.smartercoppergolems.chest.ChestRoleStore;
import de.erethon.smartercoppergolems.config.InteractionRequirement;
import de.erethon.smartercoppergolems.config.Messages;
import io.papermc.paper.event.entity.ItemTransportingEntityValidateTargetEvent;
import net.kyori.adventure.text.Component;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.entity.EntityType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class GolemListener implements Listener {
    private final CopperGolemBehaviorInstaller installer;
    private final GolemModeStore modeStore;
    private final ChestRoleStore chestRoleStore;
    private final SortedChestRouting sortedChestRouting;
    private final InteractionRequirement golemModeRequirement;
    private final InteractionRequirement chestSortingRequirement;
    private final Messages messages;

    public GolemListener(
        final CopperGolemBehaviorInstaller installer,
        final GolemModeStore modeStore,
        final ChestRoleStore chestRoleStore,
        final InteractionRequirement golemModeRequirement,
        final InteractionRequirement chestSortingRequirement,
        final Messages messages
    ) {
        this.installer = installer;
        this.modeStore = modeStore;
        this.chestRoleStore = chestRoleStore;
        this.sortedChestRouting = new SortedChestRouting(modeStore, chestRoleStore);
        this.golemModeRequirement = golemModeRequirement;
        this.chestSortingRequirement = chestSortingRequirement;
        this.messages = messages;
    }

    @EventHandler
    public void onEntityAdded(final EntityAddToWorldEvent event) {
        installer.install(event.getEntity());
    }

    @EventHandler(ignoreCancelled = true)
    public void onGolemInteract(final PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND
            || !event.getPlayer().isSneaking()
            || !golemModeRequirement.matches(event.getPlayer().getInventory().getItemInMainHand())
            || event.getRightClicked().getType() != EntityType.COPPER_GOLEM) {
            return;
        }

        event.setCancelled(true);
        if (!golemModeRequirement.consume(event.getPlayer())) {
            event.getPlayer().sendActionBar(messages.insufficientItems(golemModeRequirement));
            return;
        }

        GolemMode mode = modeStore.cycle(event.getRightClicked());
        event.getPlayer().sendActionBar(messages.golemMode(mode));
    }

    @EventHandler(ignoreCancelled = true)
    public void onChestInteract(final PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK
            || event.getHand() != EquipmentSlot.HAND
            || !event.getPlayer().isSneaking()
            || !chestSortingRequirement.matches(event.getPlayer().getInventory().getItemInMainHand())) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || (block.getType() != Material.CHEST && block.getType() != Material.TRAPPED_CHEST)) {
            return;
        }
        event.setCancelled(true);
        if (!chestSortingRequirement.consume(event.getPlayer())) {
            event.getPlayer().sendActionBar(messages.insufficientItems(chestSortingRequirement));
            return;
        }
        ChestRole role = chestRoleStore.cycle(block);
        event.getPlayer().sendActionBar(messages.chestMode(role));
    }

    @EventHandler
    public void onTransportTarget(final ItemTransportingEntityValidateTargetEvent event) {
        if (event.getEntity() instanceof CraftEntity entity && entity.getHandle() instanceof CopperGolem golem) {
            event.setAllowed(sortedChestRouting.allowTarget(golem, event.getBlock()));
        }
    }
}
