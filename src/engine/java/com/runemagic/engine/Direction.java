package com.runemagic.engine;

/** Rotation direction = polarity. Clockwise pushes/damages, counter-clockwise pulls/drains/holds. */
public enum Direction {
    CW, CCW;

    public Direction reversed() {
        return this == CW ? CCW : CW;
    }

    public String label() {
        return this == CW ? "clockwise" : "counter-clockwise";
    }
}
