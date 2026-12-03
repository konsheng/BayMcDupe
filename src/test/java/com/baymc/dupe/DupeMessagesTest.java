package com.baymc.dupe;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.List;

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
        var lines = new DupeMessages(config).renderLines("success", Placeholder.unparsed("copies", "2"),
                Placeholder.component("item", Component.text("<red>Gem")));
        assertEquals(List.of("Copied 2", "42", "true", "", "[Server] <red>Gem"),
                lines.stream().map(PlainTextComponentSerializer.plainText()::serialize).toList());
    }

    @Test
    void rendersCustomMessageKeys() {
        var config = YamlConfiguration.loadConfiguration(new StringReader("""
                extra-message:
                  - 'First line'
                  - nested: 'value'
                """));
        var lines = new DupeMessages(config).renderLines("extra-message");
        assertEquals(List.of(Component.text("First line"), Component.text("nested: value")), compact(lines));
    }

    @Test
    void preservesUnparseableTextAndStillRendersOtherTemplates() {
        var config = new YamlConfiguration();
        config.set("prefix", "§7[Server] ");
        config.set("notice", "§aOK");
        config.set("ready", "<prefix><green>Ready</green>");

        var messages = new DupeMessages(config);
        assertEquals(List.of(Component.text("§aOK")), compact(messages.renderLines("notice")));
        var expected = Component.text("§7[Server] ").append(Component.text("Ready", NamedTextColor.GREEN));
        assertEquals(List.of(expected.compact()), compact(messages.renderLines("ready")));
    }

    @Test
    void resolvesDynamicTagsInCustomMessages() {
        var config = new YamlConfiguration();
        config.set("success", "<hover:show_text:'<item>'><copies></hover>");

        var messages = new DupeMessages(config);
        var item = Component.text("<red>Fixture");
        var result = messages.renderLines("success", Placeholder.component("item", item), Placeholder.unparsed("copies", "2"));
        assertEquals(List.of(Component.text("2").hoverEvent(HoverEvent.showText(item))), compact(result));
    }

    @Test
    void usesStyledPrefixAlongsideDynamicValuesOnlyWhenRequested() {
        var config = new YamlConfiguration();
        config.set("prefix", "<gold>[Server] </gold>");
        config.set("success", "<prefix><green><copies> x <item></green>");
        config.set("usage", "Custom help");

        var messages = new DupeMessages(config);
        var result = messages.renderLines("success", Placeholder.unparsed("copies", "2"),
                Placeholder.component("item", Component.text("<red>Gem")));
        var expected = Component.empty().append(Component.text("[Server] ", NamedTextColor.GOLD))
                .append(Component.text("2 x <red>Gem", NamedTextColor.GREEN));
        assertEquals(List.of(expected.compact()), compact(result));
        assertEquals(List.of(Component.text("Custom help")), compact(messages.renderLines("usage")));
    }

    @Test
    void customPrefixCanBeChangedOrDisabledWithoutLeavingASpace() {
        var config = new YamlConfiguration();
        config.set("usage", "<prefix>Help");
        config.set("prefix", "[Local] ");
        assertEquals(List.of(Component.text("[Local] Help")), compact(new DupeMessages(config).renderLines("usage")));

        config.set("prefix", "");
        assertEquals(List.of(Component.text("Help")), compact(new DupeMessages(config).renderLines("usage")));
    }

    @Test
    void keepsColorAndEventsAcrossListEntriesAndMiniMessageNewlines() {
        var config = new YamlConfiguration();
        config.set("usage", List.of("<green><click:run_command:'/dupe'><hover:show_text:'<hint>'>First",
                "Second<newline>Third</hover></click></green>"));
        var hint = Component.text("Hover\ntext");
        var result = new DupeMessages(config).renderLines("usage", Placeholder.component("hint", hint));
        var expected = List.of("First", "Second", "Third").stream()
                .map(word -> Component.text(word, NamedTextColor.GREEN)
                        .clickEvent(ClickEvent.runCommand("/dupe")).hoverEvent(HoverEvent.showText(hint)))
                .toList();
        assertEquals(expected, compact(result));
    }

    @Test
    void splitsMultilinePrefixAndPlaceholdersWithoutFlatteningItemNames() {
        var config = new YamlConfiguration();
        config.set("prefix", "Header<newline>");
        config.set("notice", "<prefix><item><reason>");
        var item = Component.translatable("item.minecraft.emerald");
        var result = new DupeMessages(config).renderLines("notice",
                Placeholder.component("item", item.append(Component.newline())),
                Placeholder.unparsed("reason", "First\r\n\r\n<red>Last\n"));
        assertEquals(List.of(Component.text("Header"), item, Component.text("First"), Component.empty(),
                Component.text("<red>Last"), Component.empty()), compact(result));
    }

    @Test
    void treatsCarriageReturnAndLineFeedInAdjacentComponentsAsOneBreak() {
        var config = new YamlConfiguration();
        config.set("notice", "<first><second>");
        var result = new DupeMessages(config).renderLines("notice",
                Placeholder.component("first", Component.text("One\r", NamedTextColor.RED)),
                Placeholder.component("second", Component.text("\nTwo", NamedTextColor.BLUE)));
        assertEquals(List.of(Component.text("One", NamedTextColor.RED), Component.text("Two", NamedTextColor.BLUE)),
                compact(result));
    }

    private static List<Component> compact(List<Component> lines) {
        return lines.stream().map(Component::compact).toList();
    }
}
