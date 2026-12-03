package com.baymc.dupe;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.ParsingException;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.regex.Pattern;

final class DupeMessages {
    private final YamlConfiguration language;
    private final MiniMessage miniMessage;

    DupeMessages(YamlConfiguration yaml, TagResolver... metadata) {
        language = yaml;
        TagResolver pluginTags = TagResolver.resolver(metadata);
        Component prefix = renderText(MiniMessage.miniMessage(), text(yaml.get("prefix")), pluginTags);
        miniMessage = MiniMessage.builder()
                .tags(TagResolver.resolver(TagResolver.standard(), pluginTags, Placeholder.component("prefix", prefix)))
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

    void send(Audience recipient, String key, TagResolver... replacements) {
        renderLines(key, replacements).forEach(recipient::sendMessage);
    }

    List<Component> renderLines(String key, TagResolver... replacements) {
        // 先解析完整模板, 保留跨行样式和占位符中的换行
        Component message = renderText(miniMessage, text(language.get(key)), replacements);
        var lines = new MessageLines();
        lines.append(message, Style.empty());
        return lines.finish(message);
    }

    private static Component renderText(MiniMessage parser, String template, TagResolver... replacements) {
        try {
            return parser.deserialize(template, replacements);
        } catch (ParsingException invalid) {
            return Component.text(template);
        }
    }

    private static final class MessageLines {
        private static final Pattern LINE_BREAK = Pattern.compile("\\R");
        private final List<Component> lines = new ArrayList<>();
        private TextComponent.Builder current = Component.text();
        private boolean endsWithCarriageReturn;

        void append(Component component, Style inherited) {
            Style style = component.style().merge(inherited, Style.Merge.Strategy.IF_ABSENT_ON_TARGET);
            if (component instanceof TextComponent text) {
                appendText(text.content(), style);
            } else {
                current.append(component.children(List.of()).style(style));
                endsWithCarriageReturn = false;
            }
            for (Component child : component.children()) {
                append(child, style);
            }
        }

        private void appendText(String text, Style style) {
            if (text.isEmpty()) {
                return;
            }
            // CR 和 LF 可能来自相邻的两个组件
            int start = endsWithCarriageReturn && text.startsWith("\n") ? 1 : 0;
            var breaks = LINE_BREAK.matcher(text).region(start, text.length());
            while (breaks.find()) {
                current.append(Component.text(text.substring(start, breaks.start()), style));
                lines.add(current.build().compact());
                current = Component.text();
                start = breaks.end();
            }
            if (start < text.length()) {
                current.append(Component.text(text.substring(start), style));
            }
            endsWithCarriageReturn = text.endsWith("\r");
        }

        List<Component> finish(Component original) {
            if (lines.isEmpty()) {
                return List.of(original);
            }
            lines.add(current.build().compact());
            return lines;
        }
    }
}
