package de.erethon.smartercoppergolems.golem;

import java.util.Locale;

public enum GolemMode {
    VANILLA,
    STACK,
    SORT;

    public GolemMode next() {
        return switch (this) {
            case VANILLA -> STACK;
            case STACK -> SORT;
            case SORT -> VANILLA;
        };
    }

    public String displayName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static GolemMode parse(final String value, final GolemMode fallback) {
        try {
            return value == null ? fallback : valueOf(value.toUpperCase(Locale.ROOT));
        } catch (final IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
