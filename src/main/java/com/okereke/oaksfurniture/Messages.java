package com.okereke.oaksfurniture;

import java.util.Map;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/** Sends the texts from config.yml. Values are inserted as plain text, never parsed as tags. */
final class Messages {
    private volatile Map<String, String> templates = Map.of();

    void use(Map<String, String> newTemplates) {
        templates = Map.copyOf(newTemplates);
    }

    /** Sends one message; {@code pairs} alternates placeholder names and values. */
    void send(Audience to, String key, String... pairs) {
        String template = templates.get(key);
        if (template == null) {
            throw new IllegalArgumentException("Unknown message " + key);
        }
        TagResolver.Builder values = TagResolver.builder();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            values.resolver(Placeholder.unparsed(pairs[i], pairs[i + 1]));
        }
        to.sendMessage(MiniMessage.miniMessage().deserialize(template, values.build()));
    }
}
