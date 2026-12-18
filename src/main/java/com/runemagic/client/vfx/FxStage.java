package com.runemagic.client.vfx;

/** The kinds of server event forwarded to the set pieces; the packet is the matching record. */
public enum FxStage {
    /** {@code FxImpact} (reactions included), {@code FxPillar}, {@code FxBarrage}, {@code FxZenith}. */
    IMPACT, PILLAR, BARRAGE, ZENITH,
    /** A {@code TrapFx} whose trap is gone (triggered or expired). */
    TRAP
}
