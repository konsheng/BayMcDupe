package com.baymc.dupe;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.ParsingException;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.HashMap;
import java.util.Map;

final class DupeMessages {
    private final Map<String, String> templates = new HashMap<>();
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    DupeMessages(YamlConfiguration yaml) {
        for (String key : yaml.getDefaults().getKeys(false)) {
            if (!(yaml.get(key) instanceof String template)) {
                throw new IllegalArgumentException("messages.yml 中的 " + key + " 必须是文本");
            }
            try {
                miniMessage.deserialize(template);
            } catch (ParsingException invalid) {
                throw new IllegalArgumentException("messages.yml 中的 " + key + " 不是有效的 MiniMessage: "
                        + invalid.getMessage(), invalid);
            }
            templates.put(key, template);
        }
    }

    Component render(String key, TagResolver... replacements) {
        return miniMessage.deserialize(templates.get(key), replacements);
    }
}
