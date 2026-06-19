package de.erethon.smartercoppergolems.golem;

import de.erethon.smartercoppergolems.SmarterCopperGolems;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

public final class GolemModeStore {
    private final NamespacedKey modeKey;
    private final GolemMode defaultMode;

    public GolemModeStore(final SmarterCopperGolems plugin) {
        this.modeKey = new NamespacedKey(plugin, "golem-mode");
        this.defaultMode = GolemMode.parse(plugin.getConfig().getString("default-mode"), GolemMode.SORT);
    }

    public GolemMode get(final CopperGolem golem) {
        return get(golem.getBukkitEntity());
    }

    public GolemMode get(final Entity entity) {
        PersistentDataContainer data = entity.getPersistentDataContainer();
        return GolemMode.parse(data.get(modeKey, PersistentDataType.STRING), defaultMode);
    }

    public GolemMode cycle(final Entity entity) {
        GolemMode next = get(entity).next();
        entity.getPersistentDataContainer().set(modeKey, PersistentDataType.STRING, next.name());
        return next;
    }
}
