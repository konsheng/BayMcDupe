package com.baymc.dupe;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.StringReader;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DupeMessagesTest {
    @Test
    void rendersYamlListEntriesAsLinesWithOptionalPrefixAndDynamicTags() {
        var config = YamlConfiguration.loadConfiguration(new StringReader("""
                prefix: '[Server] '
                success:
                  - '<green>Copied <copies></green>'
                  - 42
                  - true
                  - ''
                  - '<prefix><item>'
                """));
        var message = new DupeMessages(config).render("success", Placeholder.unparsed("copies", "2"),
                Placeholder.component("item", Component.text("<red>Gem")));
        assertEquals("Copied 2\n42\ntrue\n\n[Server] <red>Gem", PlainTextComponentSerializer.plainText().serialize(message));
    }

    @Test
    void rendersCustomMessageKeys() {
        var config = YamlConfiguration.loadConfiguration(new StringReader("""
                extra-message:
                  - 'First line'
                  - nested: 'value'
                """));
        var message = new DupeMessages(config).render("extra-message");
        assertEquals("First line\nnested: value", PlainTextComponentSerializer.plainText().serialize(message));
    }

    @Test
    void preservesUnparseableTextAndStillRendersOtherTemplates() {
        var config = new YamlConfiguration();
        config.set("prefix", "§7[Server] ");
        config.set("notice", "§aOK");
        config.set("ready", "<prefix><green>Ready</green>");

        var messages = new DupeMessages(config);
        assertEquals(Component.text("§aOK"), messages.render("notice"));
        var expected = Component.text("§7[Server] ").append(Component.text("Ready", NamedTextColor.GREEN));
        assertEquals(expected.compact(), messages.render("ready").compact());
    }

    @Test
    void resolvesDynamicTagsInCustomMessages() {
        var config = new YamlConfiguration();
        config.set("success", "<hover:show_text:'<item>'><copies></hover>");

        var messages = new DupeMessages(config);
        var item = Component.text("<red>Fixture");
        var result = messages.render("success", Placeholder.component("item", item), Placeholder.unparsed("copies", "2"));
        assertEquals(Component.text("2").hoverEvent(HoverEvent.showText(item)), result);
    }

    @Test
    void usesStyledPrefixAlongsideDynamicValuesOnlyWhenRequested() {
        var config = new YamlConfiguration();
        config.set("prefix", "<gold>[Server] </gold>");
        config.set("success", "<prefix><green><copies> x <item></green>");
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
        var config = new YamlConfiguration();
        config.set("usage", "<prefix>Help");
        config.set("prefix", "[Local] ");
        assertEquals(Component.text("[Local] Help"), new DupeMessages(config).render("usage").compact());

        config.set("prefix", "");
        assertEquals(Component.text("Help"), new DupeMessages(config).render("usage").compact());
    }
}
