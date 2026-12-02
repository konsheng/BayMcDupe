package com.baymc.dupe;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.ParsingException;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DupeMessagesTest {
    @Test
    void rejectsLegacyFormattingBeforeAnyCommandUsesTheTemplate() {
        var defaults = new YamlConfiguration();
        defaults.set("prefix", "");
        defaults.set("success", "OK");
        var config = new YamlConfiguration();
        config.setDefaults(defaults);
        config.set("success", "§aOK");

        var error = assertThrows(IllegalArgumentException.class, () -> new DupeMessages(config));
        assertTrue(error.getMessage().contains("messages.yml"));
        assertTrue(error.getMessage().contains("success"));
        assertInstanceOf(ParsingException.class, error.getCause());
    }

    @Test
    void rendersMissingKeysFromDefaultsAndResolvesDynamicTagsInCustomMessages() {
        var defaults = new YamlConfiguration();
        defaults.set("prefix", "");
        defaults.set("usage", "<yellow>Help");
        defaults.set("success", "OK");
        var config = new YamlConfiguration();
        config.setDefaults(defaults);
        config.set("success", "<hover:show_text:'<item>'><copies></hover>");

        var messages = new DupeMessages(config);
        assertEquals(Component.text("Help", NamedTextColor.YELLOW), messages.render("usage"));
        var item = Component.text("<red>Fixture");
        var result = messages.render("success", Placeholder.component("item", item), Placeholder.unparsed("copies", "2"));
        assertEquals(Component.text("2").hoverEvent(HoverEvent.showText(item)), result);
    }

    @Test
    void usesStyledPrefixAlongsideDynamicValuesOnlyWhenRequested() {
        var defaults = new YamlConfiguration();
        defaults.set("prefix", "<gold>[Server] </gold>");
        defaults.set("success", "<prefix><green><copies> x <item></green>");
        defaults.set("usage", "<prefix>Help");
        var config = new YamlConfiguration();
        config.setDefaults(defaults);
        config.set("usage", "Custom help");

        var messages = new DupeMessages(config);
        var result = messages.render("success", Placeholder.unparsed("copies", "2"),
                Placeholder.component("item", Component.text("<red>Gem")));
        var expected = Component.empty().append(Component.text("[Server] ", NamedTextColor.GOLD))
                .append(Component.text("2 x <red>Gem", NamedTextColor.GREEN));
        assertEquals(expected.compact(), result.compact());
        assertEquals(Component.text("Custom help"), messages.render("usage"));
    }

    @Test
    void customPrefixCanBeChangedOrDisabledWithoutLeavingASpace() {
        var defaults = new YamlConfiguration();
        defaults.set("prefix", "[Default] ");
        defaults.set("usage", "<prefix>Help");
        var config = new YamlConfiguration();
        config.setDefaults(defaults);
        config.set("prefix", "[Local] ");
        assertEquals(Component.text("[Local] Help"), new DupeMessages(config).render("usage").compact());

        config.set("prefix", "");
        assertEquals(Component.text("Help"), new DupeMessages(config).render("usage").compact());
    }

    @Test
    void rejectsInvalidPrefixesAtLoadTimeWithTheConfigurationKey() {
        var defaults = new YamlConfiguration();
        defaults.set("prefix", "[Default] ");
        var config = new YamlConfiguration();
        config.setDefaults(defaults);
        for (Object invalid : List.of(42, "§cInvalid")) {
            config.set("prefix", invalid);
            var error = assertThrows(IllegalArgumentException.class, () -> new DupeMessages(config));
            assertTrue(error.getMessage().contains("messages.yml"));
            assertTrue(error.getMessage().contains("prefix"));
        }
    }
}
