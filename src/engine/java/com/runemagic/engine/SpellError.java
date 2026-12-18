package com.runemagic.engine;

/**
 * A failure that stops the cast, with the cell to show in red (null when it concerns the whole grid).
 * The message is the player-facing text; {@link #code} is for the screen and tests.
 */
public record SpellError(Code code, Cell cell, String message) {

    public enum Code {
        GRID_SIZE,
        UNKNOWN_PIECE,
        WALL,
        CORE_OCCUPIED,
        DISCONNECTED,
        JAM_DIRECTION,
        JAM_SPEED,
        OVERSPEED,
        UNDERSPEED,
        TRIGGER_BYPASSED,
        EMPTY_SPELL,
        TRIGGER_EMPTY,
        NO_SHAPE,
        SHAPE_WITHOUT_ELEMENT,
        TRIGGER_WITHOUT_SHAPE,
        SECOND_CLOCK,
        OVER_CAPACITY,
        MANA_SHORT
    }

    @Override
    public String toString() {
        return message;
    }
}
