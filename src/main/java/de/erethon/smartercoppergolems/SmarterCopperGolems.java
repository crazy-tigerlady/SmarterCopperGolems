package de.erethon.smartercoppergolems;

import de.erethon.smartercoppergolems.chest.ChestRoleStore;
import de.erethon.smartercoppergolems.config.InteractionRequirement;
import de.erethon.smartercoppergolems.config.Messages;
import de.erethon.smartercoppergolems.golem.CopperGolemBehaviorInstaller;
import de.erethon.smartercoppergolems.golem.GolemListener;
import de.erethon.smartercoppergolems.golem.GolemModeStore;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public final class SmarterCopperGolems extends JavaPlugin {
    @Override
    public void onEnable() {
        saveDefaultConfig();

        Messages messages = new Messages(getConfig());
        GolemModeStore modeStore = new GolemModeStore(this);
        ChestRoleStore chestRoleStore = new ChestRoleStore(this, messages);
        CopperGolemBehaviorInstaller installer = new CopperGolemBehaviorInstaller(modeStore, chestRoleStore);
        InteractionRequirement golemModeRequirement = InteractionRequirement.load(getConfig(), "interactions.golem-mode");
        InteractionRequirement chestSortingRequirement = InteractionRequirement.load(getConfig(), "interactions.chest-sorting");
        Bukkit.getPluginManager().registerEvents(
            new GolemListener(installer, modeStore, chestRoleStore, golemModeRequirement, chestSortingRequirement, messages), this
        );
        Bukkit.getWorlds().forEach(world -> world.getEntities().forEach(installer::install));
    }
}
