package com.baymc.dupe;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.ParsingException;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;

final class DupeMessages {
    private final YamlConfiguration language;
    private final MiniMessage miniMessage;

    DupeMessages(YamlConfiguration yaml) {
        language = yaml;
        Component prefix = renderText(MiniMessage.miniMessage(), text(yaml.get("prefix")));
        miniMessage = MiniMessage.builder()
                .tags(TagResolver.resolver(TagResolver.standard(), Placeholder.component("prefix", prefix)))
                .build();
    }

    private static String text(Object value) {
        if (value instanceof ConfigurationSection section) {
            value = section.getValues(false);
        }
        if (value instanceof Map<?, ?> fields) {
            StringJoiner lines = new StringJoiner("\n");
            fields.forEach((label, content) -> lines.add(label + ": " + text(content)));
            return lines.toString();
        }
        if (value instanceof Iterable<?> entries) {
            StringJoiner lines = new StringJoiner("\n");
            for (Object entry : entries) {
                lines.add(text(entry));
            }
            return lines.toString();
        }
        return Objects.toString(value, "");
    }

    Component render(String key, TagResolver... replacements) {
        return renderText(miniMessage, text(language.get(key)), replacements);
    }

    private static Component renderText(MiniMessage parser, String template, TagResolver... replacements) {
        try {
            return parser.deserialize(template, replacements);
        } catch (ParsingException invalid) {
            return Component.text(template);
        }
    }
}
