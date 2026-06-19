package de.erethon.smartercoppergolems.golem;

import com.google.common.collect.ImmutableList;
import com.mojang.datafixers.util.Pair;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import de.erethon.smartercoppergolems.ai.DeliverySortingBehavior;
import de.erethon.smartercoppergolems.ai.SortedChestMaintenanceBehavior;
import de.erethon.smartercoppergolems.chest.ChestRoleStore;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.schedule.Activity;
import org.bukkit.craftbukkit.entity.CraftEntity;

public final class CopperGolemBehaviorInstaller {
    private final GolemModeStore modeStore;
    private final ChestRoleStore chestRoleStore;
    private final Set<CopperGolem> installed = Collections.newSetFromMap(new WeakHashMap<>());

    public CopperGolemBehaviorInstaller(final GolemModeStore modeStore, final ChestRoleStore chestRoleStore) {
        this.modeStore = modeStore;
        this.chestRoleStore = chestRoleStore;
    }

    public void install(final org.bukkit.entity.Entity entity) {
        if (!(entity instanceof CraftEntity craftEntity)) {
            return;
        }

        Entity handle = craftEntity.getHandle();
        if (!(handle instanceof CopperGolem golem) || !installed.add(golem)) {
            return;
        }

        BehaviorControl<CopperGolem> maintenance = new SortedChestMaintenanceBehavior(modeStore, chestRoleStore);
        BehaviorControl<CopperGolem> delivery = new DeliverySortingBehavior(modeStore, chestRoleStore);
        golem.getBrain().addActivity(Activity.IDLE, ImmutableList.of(Pair.of(-1, maintenance)), Set.of(), Set.of());
        golem.getBrain().addActivity(Activity.IDLE, ImmutableList.of(Pair.of(1, delivery)), Set.of(), Set.of());
    }
}
