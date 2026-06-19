package de.erethon.smartercoppergolems.chest;

public enum ChestRole {
    UNSORTED,
    SORTED;

    public ChestRole next() {
        return switch (this) {
            case UNSORTED -> SORTED;
            case SORTED -> UNSORTED;
        };
    }
}
