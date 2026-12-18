package com.runemagic.engine;

/**
 * Where a cast's mana comes from when two sources can pay: the item's own reserve first, then outside stock
 * (for a Deployer, the honey in adjacent tanks).
 *
 * @param fromReserve mana taken from the item
 * @param fromStock   mana taken from outside
 */
public record ManaDraw(int fromReserve, int fromStock) {

    /** The draw for a cast of {@code cost}, or null if reserve and stock together fall short. */
    public static ManaDraw plan(int reserve, int stock, int cost) {
        if (cost <= 0) return new ManaDraw(0, 0);
        int r = Math.min(Math.max(reserve, 0), cost);
        int s = cost - r;
        return s > Math.max(stock, 0) ? null : new ManaDraw(r, s);
    }
}
