package com.runemagic.client.vfx;

/** What a client draws of a new barrage. No Minecraft types, so it is unit-tested. */
final class BarrageGate {

    /** Most barrages of other casters with a flare, shells and sounds at once; the player's own always play in full. */
    static final int MAX_OTHERS = 4;

    private BarrageGate() {
    }

    /** The landing tells are a dodge window and always drawn; only the show is capped. */
    static void route(boolean own, long liveOthers, Runnable tells, Runnable show) {
        tells.run();
        if (own || liveOthers < MAX_OTHERS) show.run();
    }
}
