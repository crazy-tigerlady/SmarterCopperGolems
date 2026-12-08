package de.erethon.smartercoppergolems.chest;

import java.util.Locale;

import de.erethon.smartercoppergolems.golem.GolemMode;

public enum ChestRowArea {
    NOT_FOUND,
    FIRST,
    SECOND,
    THIRD,
    FIRST_TO_SECOND,
    FIRST_TO_THIRD,
    FIRST_OR_THIRD,
    SECOND_TO_THIRD;

    public int firstSlot() {
        return switch (this) {
            case NOT_FOUND -> -1;
            case FIRST, FIRST_TO_SECOND, FIRST_TO_THIRD, FIRST_OR_THIRD -> 0;
            case SECOND, SECOND_TO_THIRD -> 3;
            case THIRD -> 6;
        };
    }

    public int lastSlot() {
        return switch (this) {
            case NOT_FOUND -> -1;
            case FIRST, FIRST_OR_THIRD -> 2;
            case SECOND, FIRST_TO_SECOND -> 5;
            case THIRD, FIRST_TO_THIRD, SECOND_TO_THIRD -> 8;
        };
    }
}
