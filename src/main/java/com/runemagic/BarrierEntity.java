package com.runemagic;

import com.runemagic.DeliveryFx.Kind;
import com.runemagic.SpellCaster.Cast;
import com.runemagic.SpellCaster.Hit;
import com.runemagic.SpellCaster.Reach;
import com.runemagic.engine.Spell;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A Ward barrier: a surface in the air, never blocks. Its effect acts on each creature once, at first touch; it turns
 * hostile creatures back and stops hostile projectiles until barrier_health is absorbed or barrier_seconds run out.
 */
public class BarrierEntity extends Entity {

    private static final TagHolder BOSSES = new TagHolder();

    private Cast cast;
    private Spell.Effect effect;
    private Surface surface;
    private int life;
    private double health;
    private boolean touched;
    /** Which side of the surface each nearby hostile was on last tick (+1 or -1). */
    private final Map<UUID, Integer> sides = new HashMap<>();

    public BarrierEntity(EntityType<? extends BarrierEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** A barrier's geometry: signed distance to its surface, and whether a point is within its extent. */
    interface Surface {
        double distance(Vec3 p);

        boolean within(Vec3 p, double pad);

        /** Whether being inside the surface counts as touching it (domes and rings). */
        default boolean volume() {
            return false;
        }

        Vec3 normal(Vec3 p);

        AABB bounds();

        List<Vec3> outline();
    }

    static void raise(Cast c, Spell.Effect e, Vec3 eye, Vec3 aim) {
        BarrierEntity b = ModEntities.BARRIER.get().create(c.level);
        b.cast = c;
        b.effect = e;
        b.surface = surface(c, e, eye, aim);
        b.life = (int) Math.max(1, Math.round(e.stat("barrier_seconds", 6) * 20));
        b.health = Math.max(1, e.stat("barrier_health", 10));
        b.setPos(b.surface.bounds().getCenter());
        c.level.addFreshEntity(b);
        DeliveryFx.fire(Kind.BARRIER_UP, b, b.position(), e);
    }

    private static Surface surface(Cast c, Spell.Effect e, Vec3 eye, Vec3 aim) {
        Vec3 feet = c.caster.position();
        Vec3 flat = flatten(aim);
        return switch (Deliveries.shape(e)) {
            case "line" -> new Wall(feet.add(flat.scale(3)), flat, Math.max(1, e.stat("range", 8)) / 2);
            case "cone" -> new Arc(c, Math.max(1.5, e.stat("range", 3)), e.stat("angle_degrees", 90));
            case "sphere" -> new Dome(SpellCaster.center(c.caster), e.stat("radius", 3));
            case "chain" -> ribbon(c, e);
            default -> new Disc(SpellCaster.aimEnd(c, eye, aim, Math.max(2, e.stat("range", 8))), aim.normalize(), e.stat("plate_radius", 1));
        };
    }

    private static Surface ribbon(Cast c, Spell.Effect e) {
        List<LivingEntity> linked = new ArrayList<>(List.of(c.caster));
        double reach = e.stat("jump_range", 4);
        int jumps = (int) Math.round(e.stat("jumps", 3));
        for (int j = 0; j < jumps; j++) {
            LivingEntity from = linked.get(linked.size() - 1);
            LivingEntity next = null;
            for (LivingEntity x : c.level.getEntitiesOfClass(LivingEntity.class, from.getBoundingBox().inflate(reach),
                    x -> x.isAlive() && !linked.contains(x) && SpellCaster.ally(c, x) && x.distanceTo(from) <= reach)) {
                if (next == null || x.distanceToSqr(from) < next.distanceToSqr(from)) next = x;
            }
            if (next == null) break;
            linked.add(next);
        }
        if (linked.size() == 1) return new Ring(c.caster.position(), 1.5);
        List<Wall> walls = new ArrayList<>();
        for (int i = 1; i < linked.size(); i++) {
            Vec3 a = linked.get(i - 1).position(), b = linked.get(i).position();
            Vec3 along = flatten(b.subtract(a));
            walls.add(new Wall(a.add(b).scale(0.5), new Vec3(-along.z, 0, along.x), a.distanceTo(b) / 2));
        }
        return new Ribbon(walls);
    }

    private static Vec3 flatten(Vec3 v) {
        Vec3 f = new Vec3(v.x, 0, v.z);
        return f.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : f.normalize();
    }

    record Disc(Vec3 centre, Vec3 n, double radius) implements Surface {
        public double distance(Vec3 p) {
            return p.subtract(centre).dot(n);
        }

        public boolean within(Vec3 p, double pad) {
            Vec3 to = p.subtract(centre);
            return to.subtract(n.scale(to.dot(n))).length() <= radius + pad;
        }

        public Vec3 normal(Vec3 p) {
            return n;
        }

        public AABB bounds() {
            return new AABB(centre, centre).inflate(radius);
        }

        public List<Vec3> outline() {
            Vec3 u = flatten(new Vec3(-n.z, 0, n.x)), w = n.cross(u);
            List<Vec3> out = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6;
                out.add(centre.add(u.scale(Math.cos(a) * radius)).add(w.scale(Math.sin(a) * radius)));
            }
            return out;
        }
    }

    /** A vertical rectangle 3 blocks high: {@code base} is the middle of its foot, {@code n} its horizontal normal. */
    record Wall(Vec3 base, Vec3 n, double halfWidth) implements Surface {
        public double distance(Vec3 p) {
            return p.subtract(base).dot(n);
        }

        public boolean within(Vec3 p, double pad) {
            Vec3 to = p.subtract(base);
            return Math.abs(to.x * -n.z + to.z * n.x) <= halfWidth + pad && to.y >= -pad && to.y <= 3 + pad;
        }

        public Vec3 normal(Vec3 p) {
            return n;
        }

        public AABB bounds() {
            Vec3 t = new Vec3(-n.z, 0, n.x).scale(halfWidth);
            return new AABB(base.subtract(t), base.add(t).add(0, 3, 0));
        }

        public List<Vec3> outline() {
            List<Vec3> out = new ArrayList<>();
            for (double s = -halfWidth; s <= halfWidth; s += 1)
                for (int y = 0; y <= 3; y++) out.add(base.add(-n.z * s, y, n.x * s));
            return out;
        }
    }

    record Ribbon(List<Wall> walls) implements Surface {
        private Wall nearest(Vec3 p) {
            Wall best = walls.get(0);
            double d = Double.MAX_VALUE;
            for (Wall w : walls) {
                double here = (w.within(p, 0.75) ? 0 : 1e6) + Math.abs(w.distance(p));
                if (here < d) {
                    d = here;
                    best = w;
                }
            }
            return best;
        }

        public double distance(Vec3 p) {
            return nearest(p).distance(p);
        }

        public boolean within(Vec3 p, double pad) {
            return walls.stream().anyMatch(w -> w.within(p, pad));
        }

        public Vec3 normal(Vec3 p) {
            return nearest(p).n();
        }

        public AABB bounds() {
            AABB box = walls.get(0).bounds();
            for (Wall w : walls) box = box.minmax(w.bounds());
            return box;
        }

        public List<Vec3> outline() {
            return walls.stream().flatMap(w -> w.outline().stream()).toList();
        }
    }

    record Dome(Vec3 centre, double radius) implements Surface {
        public double distance(Vec3 p) {
            return p.distanceTo(centre) - radius;
        }

        public boolean within(Vec3 p, double pad) {
            return true;
        }

        public boolean volume() {
            return true;
        }

        public Vec3 normal(Vec3 p) {
            Vec3 to = p.subtract(centre);
            return to.lengthSqr() < 1e-9 ? new Vec3(0, 1, 0) : to.normalize();
        }

        public AABB bounds() {
            return new AABB(centre, centre).inflate(radius);
        }

        public List<Vec3> outline() {
            List<Vec3> out = new ArrayList<>();
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI / 12;
                out.add(centre.add(Math.cos(a) * radius, 0, Math.sin(a) * radius));
                out.add(centre.add(Math.cos(a) * radius * 0.7, radius * 0.7, Math.sin(a) * radius * 0.7));
            }
            return out;
        }
    }

    record Ring(Vec3 base, double radius) implements Surface {
        public double distance(Vec3 p) {
            return Math.hypot(p.x - base.x, p.z - base.z) - radius;
        }

        public boolean within(Vec3 p, double pad) {
            return p.y >= base.y - pad && p.y <= base.y + 2.5 + pad;
        }

        public boolean volume() {
            return true;
        }

        public Vec3 normal(Vec3 p) {
            return flatten(p.subtract(base));
        }

        public AABB bounds() {
            return new AABB(base, base.add(0, 2.5, 0)).inflate(radius, 0, radius);
        }

        public List<Vec3> outline() {
            List<Vec3> out = new ArrayList<>();
            for (int i = 0; i < 16; i++) out.add(base.add(Math.cos(i * Math.PI / 8) * radius, 1, Math.sin(i * Math.PI / 8) * radius));
            return out;
        }
    }

    /** The hand shield: an arc of a cylinder around the caster, turning with their aim. */
    record Arc(Cast c, double radius, double angle) implements Surface {
        public double distance(Vec3 p) {
            return Math.hypot(p.x - c.caster.getX(), p.z - c.caster.getZ()) - radius;
        }

        public boolean within(Vec3 p, double pad) {
            double dy = p.y - c.caster.getY();
            if (dy < -0.5 - pad || dy > 2.5 + pad) return false;
            double half = Math.toRadians(Math.min(angle, 360) / 2) + pad / radius;
            double cos = normal(p).dot(flatten(c.caster.getLookAngle()));
            return half >= Math.PI || cos >= Math.cos(half);
        }

        public Vec3 normal(Vec3 p) {
            return flatten(p.subtract(c.caster.position()));
        }

        public AABB bounds() {
            return new AABB(c.caster.position(), c.caster.position().add(0, 2.5, 0)).inflate(radius, 0, radius);
        }

        public List<Vec3> outline() {
            List<Vec3> out = new ArrayList<>();
            Vec3 f = flatten(c.caster.getLookAngle());
            for (int i = -4; i <= 4; i++)
                out.add(c.caster.position().add(f.yRot((float) Math.toRadians(angle / 8 * i)).scale(radius)).add(0, 1.2, 0));
            return out;
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (cast == null || !Deliveries.present(cast)) {
            discard();
            return;
        }
        if (--life < 0 || health <= 0) {
            discard();
            DeliveryFx.fire(Kind.BARRIER_DOWN, this, position(), effect);
            if (!touched) SpellCaster.expire(cast, effect, position(), cast.caster.getLookAngle());
            return;
        }
        setPos(surface.bounds().getCenter());
        AABB near = surface.bounds().inflate(3);
        List<Hit> hits = new ArrayList<>();
        for (LivingEntity x : cast.level.getEntitiesOfClass(LivingEntity.class, near,
                x -> x == cast.caster || SpellCaster.valid(cast, x))) {
            if (touches(x)) hits.add(new Hit(x, 1));
            turnBack(x);
        }
        if (!hits.isEmpty()) {
            boolean first = !touched;
            touched = true;
            if (first) DeliveryFx.fire(Kind.BARRIER_TOUCH, this, SpellCaster.center(hits.get(0).target()), effect);
            SpellCaster.touch(cast, effect, new Reach(hits, SpellCaster.center(hits.get(0).target())), position(), cast.caster.getLookAngle(), first);
        }
        stopProjectiles(near);
        if (tickCount % 5 == 0) {
            for (Vec3 p : surface.outline()) cast.level.sendParticles(SpellCaster.look(effect), p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    private boolean touches(LivingEntity x) {
        double pad = x.getBbWidth() / 2;
        for (double h : new double[]{0.1, x.getBbHeight() / 2, x.getBbHeight() * 0.9}) {
            Vec3 p = x.position().add(0, h, 0);
            if (!surface.within(p, pad)) continue;
            double d = surface.distance(p);
            if (surface.volume() ? d <= pad : Math.abs(d) <= pad + 0.5) return true;
        }
        return false;
    }

    private void turnBack(LivingEntity x) {
        if (x == cast.caster || SpellCaster.ally(cast, x) || !SpellCaster.harmAllowed(cast, x) || BOSSES.is(x)) return;
        Vec3 p = SpellCaster.center(x);
        double d = surface.distance(p), margin = x.getBbWidth() / 2 + 0.1;
        Integer was = sides.get(x.getUUID());
        if (was == null || !surface.within(p, margin)) {
            sides.put(x.getUUID(), d < 0 ? -1 : 1);
            return;
        }
        double depth = d * was;
        if (depth >= margin) return;
        Vec3 out = surface.normal(p).scale(was);
        Vec3 to = x.position().add(out.scale(margin - depth));
        x.teleportTo(to.x, to.y, to.z);
        Vec3 v = x.getDeltaMovement();
        double inward = v.dot(out);
        if (inward < 0) x.setDeltaMovement(v.subtract(out.scale(inward)));
        x.hurtMarked = true;
    }

    private void stopProjectiles(AABB near) {
        for (Projectile p : cast.level.getEntitiesOfClass(Projectile.class, near, Entity::isAlive)) {
            Entity owner = p.getOwner();
            if (owner instanceof LivingEntity le && (SpellCaster.ally(cast, le) || !SpellCaster.harmAllowed(cast, le))) continue;
            Vec3 v = p.getDeltaMovement();
            if (v.lengthSqr() < 0.01) continue;
            Vec3 a = p.position().subtract(v), b = p.position().add(v);
            double da = surface.distance(a), db = surface.distance(b);
            if (da * db > 0 || !surface.within(a.lerp(b, Math.abs(da) / (Math.abs(da) + Math.abs(db) + 1e-9)), 0.3)) continue;
            health -= p instanceof AbstractArrow arrow ? Math.max(1, arrow.getBaseDamage() * v.length()) : 4;
            p.discard();
            DeliveryFx.fire(Kind.BARRIER_BLOCK, this, p.position(), effect);
            if (health <= 0) return;
        }
    }

    /** Bosses are not turned back, as they are not pushed. */
    private static final class TagHolder {
        private final net.minecraft.tags.TagKey<EntityType<?>> tag = net.minecraft.tags.TagKey.create(
                net.minecraft.core.registries.Registries.ENTITY_TYPE, net.minecraft.resources.ResourceLocation.parse("c:bosses"));

        boolean is(Entity e) {
            return e.getType().is(tag);
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
