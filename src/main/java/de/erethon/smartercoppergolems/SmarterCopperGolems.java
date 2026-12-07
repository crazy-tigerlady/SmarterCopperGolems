package de.erethon.smartercoppergolems;

import de.erethon.smartercoppergolems.chest.ChestRoleStore;
import de.erethon.smartercoppergolems.chest.ChestBreakListener;
import de.erethon.smartercoppergolems.chest.ChestIndexListener;
import de.erethon.smartercoppergolems.config.InteractionRequirement;
import de.erethon.smartercoppergolems.config.Messages;
import de.erethon.smartercoppergolems.golem.CopperGolemBehaviorInstaller;
import de.erethon.smartercoppergolems.golem.GolemListener;
import de.erethon.smartercoppergolems.golem.GolemModeStore;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.logging.Logger;

public final class SmarterCopperGolems extends JavaPlugin {
    private static Logger logger;
    @Override
    public void onEnable() {
        logger  = this.getLogger();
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
        Bukkit.getPluginManager().registerEvents(
            new ChestBreakListener(chestRoleStore), this
        );
        Bukkit.getPluginManager().registerEvents(
            new ChestIndexListener(chestRoleStore), this
        );
        for (World world : Bukkit.getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                chestRoleStore.indexChunk(chunk);
            }
        }
        Bukkit.getWorlds().forEach(world -> world.getEntities().forEach(installer::install));
    }

    public static void log(String text) {
        if (logger != null) logger.info(text);
    }
}
