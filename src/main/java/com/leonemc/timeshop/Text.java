package com.leonemc.timeshop;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/** Shared text parsing for config formats and messages. */
final class Text {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character('&')
            .hexCharacter('#')
            .hexColors()
            .build();

    private Text() {
    }

    /**
     * Parses legacy '&' formatting codes into an Adventure component.
     * Item lore is italic by default on the client, so an unset italic state is
     * marked as not italic. Explicit formatting such as '&o' is preserved.
     */
    static Component parse(String raw) {
        Component component = LEGACY.deserialize(raw == null ? "" : raw);
        if (component.decoration(TextDecoration.ITALIC) == TextDecoration.State.NOT_SET) {
            component = component.decoration(TextDecoration.ITALIC, false);
        }
        return component;
    }

    /** Serializes a component back into editable '&' formatted text. */
    static String serialize(Component component) {
        return LEGACY.serialize(component == null ? Component.empty() : component);
    }
}
