package com.baymc.dupe;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.ParsingException;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.HashMap;
import java.util.Map;

final class DupeMessages {
    private final Map<String, String> templates = new HashMap<>();
    private final MiniMessage miniMessage;

    DupeMessages(YamlConfiguration yaml) {
        Component prefix = parse(MiniMessage.miniMessage(), "prefix", readTemplate(yaml, "prefix"));
        miniMessage = MiniMessage.builder()
                .tags(TagResolver.resolver(TagResolver.standard(), Placeholder.component("prefix", prefix)))
                .build();
        for (String key : yaml.getDefaults().getKeys(false)) {
            if (key.equals("prefix")) {
                continue;
            }
            String template = readTemplate(yaml, key);
            parse(miniMessage, key, template);
            templates.put(key, template);
        }
    }

    private static String readTemplate(YamlConfiguration yaml, String key) {
        if (yaml.get(key) instanceof String template) {
            return template;
        }
        throw new IllegalArgumentException("messages.yml 中的 " + key + " 必须是文本");
    }

    private static Component parse(MiniMessage parser, String key, String template) {
        try {
            return parser.deserialize(template);
        } catch (ParsingException invalid) {
            throw new IllegalArgumentException("messages.yml 中的 " + key + " 不是有效的 MiniMessage: "
                    + invalid.getMessage(), invalid);
        }
    }

    Component render(String key, TagResolver... replacements) {
        return miniMessage.deserialize(templates.get(key), replacements);
    }
}
