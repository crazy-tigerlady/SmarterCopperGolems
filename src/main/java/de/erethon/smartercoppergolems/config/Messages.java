package de.erethon.smartercoppergolems.config;

import de.erethon.smartercoppergolems.chest.ChestRole;
import de.erethon.smartercoppergolems.golem.GolemMode;
import io.papermc.paper.adventure.PaperAdventure;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.file.FileConfiguration;

public final class Messages {
    private final FileConfiguration config;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    public Messages(final FileConfiguration config) {
        this.config = config;
    }

    public Component golemMode(final GolemMode mode) {
        return render("messages.golem-mode", "<gray>Copper Golem mode: <gold><mode>", Placeholder.unparsed("mode", mode.displayName()));
    }

    public Component chestMode(final ChestRole role) {
        String fallback = role == ChestRole.SORTED
            ? "<gray>Chest mode: <green>sorted</green> <dark_gray>(first column defines lanes)"
            : "<gray>Chest mode: <yellow>unsorted</yellow>";
        return render("messages.chest-mode-" + role.name().toLowerCase(), fallback);
    }

    public Component insufficientItems(final InteractionRequirement requirement) {
        return render(
            "messages.insufficient-items",
            "<red>Need <amount> <item>",
            Placeholder.unparsed("amount", Integer.toString(requirement.amount())),
            Placeholder.unparsed("item", requirement.item().name().toLowerCase().replace('_', ' '))
        );
    }

    public net.minecraft.network.chat.Component sortedChestName(final net.minecraft.network.chat.Component existing) {
        Component name = miniMessage.deserialize(
            config.getString("messages.sorted-chest-name", "<existing> <gray>(Sorted)</gray>"),
            TagResolver.resolver("existing", Tag.inserting(PaperAdventure.asAdventure(existing)))
        );
        return PaperAdventure.asVanilla(name);
    }

    private Component render(final String path, final String fallback, final TagResolver... placeholders) {
        return miniMessage.deserialize(config.getString(path, fallback), TagResolver.resolver(placeholders));
    }
}
