package com.jaymoskitchen.snow.util;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.snow.SnowHooks;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.network.SnowNetworking;
import com.jaymoskitchen.snow.registry.BlockSounds;
import com.jaymoskitchen.snow.util.SnowFrost;

public final class SnowEngulf {
    public static final float ENGULF_SIZE = 2.0f;
    /** Jump held down digs this often (ticks). */
    private static final long HOLD_EVERY = 6L;
    private static final Identifier NO_MOVE_ID = Snow.id("engulf_no_move");
    private static final Identifier NO_JUMP_ID = Snow.id("engulf_no_jump");
    private static final AttributeModifier NO_MOVE = new AttributeModifier(NO_MOVE_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final AttributeModifier NO_JUMP = new AttributeModifier(NO_JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final Map<LivingEntity, Engulf> ENGULFED = new WeakHashMap<LivingEntity, Engulf>();
    private static final Map<LivingEntity, Long> IMMUNE_UNTIL = new WeakHashMap<LivingEntity, Long>();

    private SnowEngulf() {
    }

    public static void register() {
        Platform.onLevelTick(SnowEngulf::tick);
        Platform.allowDamage((entity, source) -> {
            if (!ENGULFED.containsKey(entity)) {
                return true;
            }
            if (source.is(DamageTypes.IN_WALL)) {
                return false;
            }
            return source.getEntity() == null || source.getDirectEntity() instanceof BigSnowballEntity;
        });
    }

    public static String describe(LivingEntity entity) {
        Engulf e = ENGULFED.get(entity);
        return e == null ? "free" : "progress=" + e.progress + "/" + e.required + " lastJump=" + e.lastJump + " cooldown=" + e.cooldown;
    }

    public static boolean isEngulfed(LivingEntity entity) {
        return ENGULFED.containsKey(entity);
    }

    private static int requiredFor(float size) {
        return Compat.clamp(10 + Math.round((size - 2.0f) * 4.0f), 10, 40);
    }

    /** {@code player} heaved against the snow they're rolled up in (Kingdoms' struggle keys): true if they were in some. */
    public static boolean heave(ServerPlayer player) {
        Engulf e = ENGULFED.get(player);
        if (e == null || e.top == null) {
            return false;
        }
        SnowEngulf.dig(player.level(), player, e, e.top, e.size);
        return true;
    }

    public static boolean tryEngulf(ServerLevel world, LivingEntity target, BigSnowballEntity ball) {
        Player p;
        float size = ball.getSize();
        // (only a ball past the everyday size, a Cryo's, swallows anyone)
        // (and only a soft one: a packed ball knocks them flat)
        if (size <= SnowHooks.EVERYDAY_MAX_SIZE || ball.isPacked() || ENGULFED.containsKey(target) || SnowFrost.isFrozen(target)) {
            return false;
        }
        if (target.getBbHeight() > size * 0.95f || target.getBbWidth() > size * 0.95f) {
            return false;
        }
        if (target instanceof Player && ((p = (Player)target).isCreative() || p.isSpectator())) {
            return false;
        }
        Long immune = IMMUNE_UNTIL.get(target);
        if (immune != null && world.getGameTime() < immune) {
            return false;
        }
        Engulf e = new Engulf();
        e.ball = ball;
        e.size = size;
        e.required = SnowEngulf.requiredFor(size);
        RandomSource random = world.getRandom();
        float half = size / 2.0f;
        float h = target.getBbHeight();
        float w = target.getBbWidth();
        float side = Math.max(0.0f, half - w / 2.0f);
        Vector3f spot = new Vector3f((random.nextFloat() * 2.0f - 1.0f) * side, Mth.lerp((float)random.nextFloat(), (float)(-half + h / 2.0f), (float)(half - h * 0.1f)), (random.nextFloat() * 2.0f - 1.0f) * side);
        Quaternionf turned = new Quaternionf().rotateY(random.nextFloat() * ((float)Math.PI * 2)).rotateX((random.nextFloat() * 2.0f - 1.0f) * 1.2f).rotateZ((random.nextFloat() * 2.0f - 1.0f) * 1.2f);
        Quaternionf inverse = new Quaternionf((Quaternionfc)ball.rollRot).conjugate();
        inverse.transform((Vector3fc)spot, e.local);
        inverse.mul((Quaternionfc)turned, e.localRot);
        ENGULFED.put(target, e);
        target.stopRiding();
        SnowEngulf.setModifier(target, (Holder<Attribute>)Attributes.MOVEMENT_SPEED, NO_MOVE, true);
        SnowEngulf.setModifier(target, (Holder<Attribute>)Attributes.JUMP_STRENGTH, NO_JUMP, true);
        SnowEngulf.sync(target, e, true);
        Vec3 c = ball.position().add(0.0, (double)(size / 2.0f), 0.0);
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), c.x, c.y, c.z, 60, (double)size * 0.4, (double)size * 0.4, (double)size * 0.4, 0.2);
        world.playSound(null, c.x, c.y, c.z, BlockSounds.POWDER_SNOW_PLACE, SoundSource.PLAYERS, 1.5f, 0.6f);
        world.playSound(null, c.x, c.y, c.z, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 1.5f, 0.5f);
        SnowHooks.swallowed(target, ball.maker());
        return true;
    }

    public static void pickUp(BigSnowballEntity ball, Player carrier) {
        for (Map.Entry<LivingEntity, Engulf> entry : ENGULFED.entrySet()) {
            Engulf e = entry.getValue();
            if (e.ball != ball) continue;
            ball.rollRot.transform(e.local);
            ball.rollRot.mul((Quaternionfc)e.localRot, e.localRot);
            e.ball = null;
            e.carrier = carrier;
            SnowEngulf.sync(entry.getKey(), e, true);
        }
    }

    public static void attach(Player carrier, BigSnowballEntity ball) {
        for (Map.Entry<LivingEntity, Engulf> entry : ENGULFED.entrySet()) {
            Engulf e = entry.getValue();
            if (e.carrier != carrier) continue;
            e.carrier = null;
            e.ball = ball;
            e.size = ball.getSize();
            SnowEngulf.sync(entry.getKey(), e, true);
        }
    }

    public static List<LivingEntity> burst(ServerLevel world, BigSnowballEntity ball, DamageSource source, float damage) {
        ArrayList<LivingEntity> inside = new ArrayList<LivingEntity>();
        for (Map.Entry<LivingEntity, Engulf> entry : new ArrayList<Map.Entry<LivingEntity, Engulf>>(ENGULFED.entrySet())) {
            if (entry.getValue().ball != ball) continue;
            inside.add(entry.getKey());
        }
        for (LivingEntity target : inside) {
            SnowEngulf.release(world, target);
            if (!target.isAlive()) continue;
            if (damage > 0.0f) {
                SnowBlow.hurt(world, target, source, damage);
            }
            RandomSource random = world.getRandom();
            target.setDeltaMovement((random.nextDouble() - 0.5) * 0.8, 0.5, (random.nextDouble() - 0.5) * 0.8);
            target.needsSync = true;
            Compat.syncVelocity((Entity)target);
        }
        return inside;
    }

    private static void tick(ServerLevel world) {
        if (ENGULFED.isEmpty()) {
            return;
        }
        long now = world.getGameTime();
        Vector3f offset = new Vector3f();
        for (Map.Entry<LivingEntity, Engulf> entry : new ArrayList<Map.Entry<LivingEntity, Engulf>>(ENGULFED.entrySet())) {
            ServerPlayer p2;
            double bz;
            double by;
            double bx;
            float size;
            LivingEntity target = entry.getKey();
            Engulf e = entry.getValue();
            if (target.level() != world) continue;
            if (e.ball != null) {
                BigSnowballEntity ball = e.ball;
                if (ball.isRemoved() || ball.level() != world) {
                    SnowEngulf.release(world, target);
                    continue;
                }
                size = ball.getSize();
                bx = ball.getX();
                by = ball.getY();
                bz = ball.getZ();
                ball.rollRot.transform((Vector3fc)e.local, offset);
            } else {
                Player carrier = e.carrier;
                if (carrier == null || !carrier.isAlive() || carrier.isRemoved() || carrier.level() != world || !SnowballChunkItem.isTwoHanded(carrier.getMainHandItem())) {
                    SnowEngulf.release(world, target);
                    continue;
                }
                size = SnowballChunkItem.getSize(carrier.getMainHandItem());
                bx = carrier.getX();
                by = carrier.getEyeY() + 0.4;
                bz = carrier.getZ();
                offset.set((Vector3fc)e.local);
            }
            if (!target.isAlive()) {
                SnowEngulf.release(world, target);
                continue;
            }
            double x = bx + (double)offset.x;
            double z = bz + (double)offset.z;
            double y = Math.max(by, by + (double)(size / 2.0f) + (double)offset.y - (double)(target.getBbHeight() / 2.0f));
            if (target instanceof ServerPlayer) {
                p2 = (ServerPlayer)target;
                if (target.distanceToSqr(x, y, z) > 0.0025) {
                    p2.teleportTo(x, y, z);
                }
            } else {
                target.setPos(x, y, z);
            }
            target.setDeltaMovement(Vec3.ZERO);
            target.needsSync = true;
            target.fallDistance = 0.0;
            if (target.canFreeze()) {
                SnowFrost.chill(target, target.getTicksFrozen() + 3);
            }
            if (size > e.size + 0.01f) {
                e.size = size;
                e.required = SnowEngulf.requiredFor(size);
                if (e.progress > 0 && target instanceof Player) {
                    world.playSound(null, x, y, z, BlockSounds.POWDER_SNOW_PLACE, SoundSource.PLAYERS, 1.0f, 0.7f);
                }
                e.progress = 0;
                e.cooldown = 10;
            }
            Vec3 top = new Vec3(bx, by + (double)size, bz);
            if (target instanceof ServerPlayer) {
                ServerPlayer player = (ServerPlayer)target;
                e.top = top;
                if (SnowHooks.hasStruggle()) {
                    SnowHooks.showStruggle(player, SnowHooks.Held.SWALLOWED, e.progress, e.required);
                } else {
                    // no struggle bar to send heaves: a press of jump digs, and so does holding it, slower
                    boolean jump = player.getLastClientInput().jump();
                    if (jump && (!e.lastJump || now % HOLD_EVERY == 0L)) {
                        SnowEngulf.dig(world, target, e, top, size);
                    }
                    e.lastJump = jump;
                }
            } else if (now % 15L == 0L) {
                SnowEngulf.dig(world, target, e, top, size);
            }
            if (!ENGULFED.containsKey(target)) continue;
            if (target instanceof Monster) {
                double reach;
                Iterator iterator;
                Monster mob = (Monster)target;
                if (now % 20L == 0L && (iterator = world.getEntitiesOfClass(Player.class, new AABB(bx - (reach = (double)(size / 2.0f) + 1.2), by - 1.0, bz - reach, bx + reach, by + (double)size + 1.0, bz + reach), p -> p.isAlive() && !p.isSpectator() && !p.isCreative() && !ENGULFED.containsKey(p)).iterator()).hasNext()) {
                    Player victim = (Player)iterator.next();
                    mob.doHurtTarget(world, (Entity)victim);
                    Compat.swing((LivingEntity)mob);
                }
            }
            if (e.cooldown > 0) {
                --e.cooldown;
                continue;
            }
        }
    }

    private static void dig(ServerLevel world, LivingEntity target, Engulf e, Vec3 top, float size) {
        ++e.progress;
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), top.x, top.y, top.z, 6, (double)size * 0.25, 0.1, (double)size * 0.25, 0.1);
        world.playSound(null, top.x, top.y, top.z, BlockSounds.SNOW_HIT, SoundSource.PLAYERS, 0.8f, 0.7f + 0.6f * Math.min(1.0f, (float)e.progress / (float)e.required));
        if (e.progress < e.required) {
            return;
        }
        BigSnowballEntity ball = e.ball;
        SnowEngulf.release(world, target);
        Vec3 out = SnowEngulf.popOutSpot(world, target, top, size);
        Vec3 push = new Vec3(out.x - top.x, 0.0, out.z - top.z);
        Vec3 vec3 = push = push.lengthSqr() < 1.0E-4 ? Vec3.ZERO : push.normalize().scale(0.35);
        if (target instanceof ServerPlayer) {
            ServerPlayer p = (ServerPlayer)target;
            p.teleportTo(out.x, out.y, out.z);
        } else {
            target.setPos(out.x, out.y, out.z);
        }
        top = out.add(0.0, (double)(target.getBbHeight() / 2.0f), 0.0);
        target.setDeltaMovement(push.x, 0.35, push.z);
        target.needsSync = true;
        Compat.syncVelocity((Entity)target);
        if (ball != null && !ball.isRemoved()) {
            ball.setSize(Math.max(1.5f, size * 0.85f));
        }
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), top.x, top.y, top.z, 50, (double)size * 0.3, 0.3, (double)size * 0.3, 0.25);
        world.playSound(null, top.x, top.y, top.z, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 1.5f, 0.8f);
    }

    private static Vec3 popOutSpot(ServerLevel world, LivingEntity target, Vec3 top, float size) {
        double start = world.getRandom().nextDouble() * Math.PI * 2.0;
        double dist = (double)(size / 2.0f + target.getBbWidth() / 2.0f) + 0.2;
        double groundY = top.y - (double)size;
        for (int i = 0; i < 8; ++i) {
            double a = start + (double)i * Math.PI / 4.0;
            Vec3 spot = new Vec3(top.x + Math.cos(a) * dist, groundY, top.z + Math.sin(a) * dist);
            if (!world.noCollision((Entity)target, target.getDimensions(target.getPose()).makeBoundingBox(spot))) continue;
            return spot;
        }
        return top.add(0.0, 0.1, 0.0);
    }

    private static void release(ServerLevel world, LivingEntity target) {
        Engulf e = ENGULFED.remove(target);
        if (e == null) {
            return;
        }
        SnowEngulf.setModifier(target, (Holder<Attribute>)Attributes.MOVEMENT_SPEED, NO_MOVE, false);
        SnowEngulf.setModifier(target, (Holder<Attribute>)Attributes.JUMP_STRENGTH, NO_JUMP, false);
        IMMUNE_UNTIL.put(target, world.getGameTime() + 40L);
        if (target instanceof ServerPlayer player) {
            SnowHooks.showStruggle(player, SnowHooks.Held.SWALLOWED, 0, 0);
        }
        SnowEngulf.sync(target, e, false);
    }

    private static void sync(LivingEntity target, Engulf e, boolean on) {
        SnowNetworking.EngulfS2C packet = new SnowNetworking.EngulfS2C(target.getId(), on, e.ball == null ? -1 : e.ball.getId(), (Quaternionfc)new Quaternionf((Quaternionfc)e.localRot));
        Platform.sendToTracking((Entity)target, packet);
        if (target instanceof ServerPlayer) {
            ServerPlayer self = (ServerPlayer)target;
            Platform.send(self, packet);
        }
    }

    private static void setModifier(LivingEntity target, Holder<Attribute> attribute, AttributeModifier mod, boolean on) {
        AttributeInstance instance = target.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        boolean has = instance.hasModifier(mod.id());
        if (on && !has) {
            instance.addTransientModifier(mod);
        } else if (!on && has) {
            instance.removeModifier(mod.id());
        }
    }

    private static final class Engulf {
        @Nullable BigSnowballEntity ball;
        @Nullable Player carrier;
        float size;
        int progress;
        int required;
        boolean lastJump = true;
        int cooldown;
        /** The top of the ball round them, from the last tick. */
        @Nullable Vec3 top;
        final Vector3f local = new Vector3f();
        final Quaternionf localRot = new Quaternionf();

        private Engulf() {
        }
    }
}

