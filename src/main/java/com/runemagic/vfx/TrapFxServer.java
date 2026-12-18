package com.runemagic.vfx;

import com.runemagic.Config;
import com.runemagic.engine.Spell;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Live traps as state each player is kept in sync with (docs/VFX.md, traps). The owner and allies see the full
 * glyph within {@link CastFxServer#RANGE}; players the owner could harm see only a faint ring, and only within
 * {@code trapVisibleRange}. Everyone else receives nothing: the filtering is the server's, never the client's.
 * Views are re-checked every {@link #SYNC_TICKS}, so players who arrive later see the traps still live, and a trap
 * that fires, expires or loses its owner (dead, gone, in another level: its timer no longer runs) is taken off every
 * client that had it.
 */
public final class TrapFxServer {

    static final int SYNC_TICKS = 10;
    /** A trap whose timer stopped running (its caster left) is dropped this long after its lifetime. */
    private static final int GRACE_TICKS = 40;

    private static final class Trap {
        final int id;
        final ServerLevel level;
        final Entity owner;
        final Vec3 at;
        final float radius;
        final long armedAt, expires;
        final FxEffect effect;
        /** What each player was last sent: true full, false faint. */
        final Map<UUID, Boolean> sent = new HashMap<>();

        Trap(int id, ServerLevel level, Entity owner, Vec3 at, float radius, long armedAt, long expires, FxEffect effect) {
            this.id = id;
            this.level = level;
            this.owner = owner;
            this.at = at;
            this.radius = radius;
            this.armedAt = armedAt;
            this.expires = expires;
            this.effect = effect;
        }
    }

    private static final Map<Integer, Trap> LIVE = new LinkedHashMap<>();
    private static int nextId;

    private TrapFxServer() {
    }

    /** A trap was laid: returns its id for {@link #remove}. Sent at once to whoever may see it. */
    public static int place(ServerLevel level, Entity owner, Spell.Effect effect, Vec3 at, long armedAt, long expires) {
        int id = ++nextId;
        Trap t = new Trap(id, level, owner, at, (float) effect.stat("trigger_radius", 1.5), armedAt, expires,
                CastFxServer.describe(effect));
        LIVE.put(id, t);
        sync(t);
        return id;
    }

    /** The trap fired, expired or was pushed out: every client that shows it lets it go. */
    public static void remove(int id) {
        Trap t = LIVE.remove(id);
        if (t == null) return;
        for (UUID u : t.sent.keySet()) {
            ServerPlayer p = find(t, u);
            if (p != null) CastFxServer.deliver(p, TrapFx.gone(id));
        }
        t.sent.clear();
    }

    public static void tick(MinecraftServer server) {
        if (LIVE.isEmpty() || server.getTickCount() % SYNC_TICKS != 0) return;
        for (Trap t : List.copyOf(LIVE.values())) {
            if (t.level.getGameTime() > t.expires + GRACE_TICKS || !ownerPresent(t)) remove(t.id);
            else sync(t);
        }
    }

    public static void reset() {
        LIVE.clear();
    }

    /** Number of live traps (tests). */
    public static int live() {
        return LIVE.size();
    }

    /** The same test as the trap's own timer (SpellCaster.later): once it fails the trap is dead. */
    private static boolean ownerPresent(Trap t) {
        return !t.owner.isRemoved() && t.owner.isAlive() && t.owner.level() == t.level;
    }

    /** Sends each player what changed in its view of {@code t}. */
    private static void sync(Trap t) {
        Map<UUID, Boolean> now = new HashMap<>();
        List<ServerPlayer> shown = new ArrayList<>();
        for (ServerPlayer p : CastFxServer.players.apply(t.level)) {
            if (p.level() != t.level || p instanceof net.neoforged.neoforge.common.util.FakePlayer) continue;
            Boolean view = view(t, p);
            if (view == null) continue;
            now.put(p.getUUID(), view);
            if (!view.equals(t.sent.get(p.getUUID()))) shown.add(p);
        }
        long time = t.level.getGameTime();
        for (ServerPlayer p : shown) {
            boolean full = now.get(p.getUUID());
            CastFxServer.deliver(p, new TrapFx(t.id, true, full, t.at, t.radius, (int) Math.max(0, t.armedAt - time),
                    (int) Math.max(1, t.expires - time), full ? t.effect : null));
        }
        for (UUID u : t.sent.keySet()) {
            if (now.containsKey(u)) continue;
            ServerPlayer p = find(t, u);
            if (p != null) CastFxServer.deliver(p, TrapFx.gone(t.id));
        }
        t.sent.clear();
        t.sent.putAll(now);
    }

    /** A player who was sent the trap: in its level, or (moved on) anywhere on the server. */
    private static ServerPlayer find(Trap t, UUID u) {
        for (ServerPlayer p : CastFxServer.players.apply(t.level)) if (p.getUUID().equals(u)) return p;
        return t.level.getServer().getPlayerList().getPlayer(u);
    }

    /** True: the full glyph; false: the faint ring; null: nothing. */
    private static Boolean view(Trap t, ServerPlayer p) {
        double d = p.position().distanceTo(t.at);
        if (CastFxServer.friendly(t.owner, p)) return d <= CastFxServer.RANGE ? Boolean.TRUE : null;
        return d <= Config.TRAP_VISIBLE_RANGE.get() ? Boolean.FALSE : null;
    }
}
