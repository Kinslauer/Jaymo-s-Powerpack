package com.jaymoskitchen.snow.util;

import org.jspecify.annotations.Nullable;
import com.jaymoskitchen.Loaded;
import com.jaymoskitchen.climate.BodyHeat;
import com.jaymoskitchen.snow.SnowHooks;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.snow.network.SnowNetworking;
import com.jaymoskitchen.snow.registry.BlockSounds;
import com.jaymoskitchen.snow.util.SnowEngulf;
import com.jaymoskitchen.snow.util.SnowPlacer;

public final class SnowFrost {
    public static final int FROZEN_STAGE = 6;
    public static final int MAX_FACE = 6;
    private static final long MELT_DELAY = 200L;
    private static final long MELT_EVERY = 140L;
    private static final float POWDER_CHILL = 0.35f;
    private static final int ICED_HITS = 10;
    private static final long ICED_TICKS = 300L;
    private static final int BASE_PRESSES = 10;
    private static final int PRESSES_PER_BOX_HIT = 2;
    private static final int BOX_AFTER_HITS = 10;
    private static final int MAX_PRESSES = 20;
    private static final int TEAMMATE_PUNCH_PROGRESS = 3;
    private static final double TRAP_HIT_RADIUS = 2.5;
    private static final float SHAKE_SWING = 25.0f;
    /** Air this warm (in body heat) thaws snow off a body; a mild sunny day is a little over it. */
    private static final float THAWING_AIR = 10.0f;
    private static final int WARM_EVERY = 40;
    private static final Identifier NO_JUMP_ID = Snow.id("frost_no_jump");
    private static final Identifier NO_MOVE_ID = Snow.id("frost_no_move");
    private static final AttributeModifier NO_JUMP = new AttributeModifier(NO_JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final AttributeModifier NO_MOVE = new AttributeModifier(NO_MOVE_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final Map<LivingEntity, Frost> FROST = new WeakHashMap<LivingEntity, Frost>();

    private SnowFrost() {
    }

    public static void register() {
        Platform.onLevelTick(SnowFrost::tick);
        Platform.onServerStopping(server -> {
            for (Map.Entry<LivingEntity, Frost> e : FROST.entrySet()) {
                Level patt0$temp;
                Frost f = e.getValue();
                if (!f.frozen || !((patt0$temp = e.getKey().level()) instanceof ServerLevel)) continue;
                ServerLevel world = (ServerLevel)patt0$temp;
                for (BlockPos p : f.ice) {
                    if (!world.getBlockState(p).is(Blocks.ICE)) continue;
                    world.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
                }
                f.ice.clear();
                f.frozen = false;
            }
            FROST.clear();
        });
        Platform.afterDeath(entity -> {
            Level patt0$temp = entity.level();
            if (patt0$temp instanceof ServerLevel) {
                ServerLevel world = (ServerLevel)patt0$temp;
                SnowFrost.clearAll(world, entity);
            }
        });
        Platform.afterRespawn(newPlayer -> {
            SnowNetworking.FrostS2C packet = new SnowNetworking.FrostS2C(newPlayer.getId(), 0, 0, false);
            Platform.send(newPlayer, packet);
            Platform.sendToTracking((Entity)newPlayer, packet);
        });
        Platform.allowDamage((entity, source) -> {
            Frost f = FROST.get(entity);
            return f == null || !f.frozen || !source.is(DamageTypes.IN_WALL);
        });
        Platform.onPunchBlock((player, sw, pos) -> {
            for (Map.Entry<LivingEntity, Frost> e : FROST.entrySet()) {
                Frost f = e.getValue();
                if (!f.frozen || e.getKey() == player || !f.ice.contains(pos)) continue;
                f.progress += 3;
                SnowFrost.crack(sw, e.getKey(), f);
                break;
            }
        });
    }

    private static float bodyPoints(float size) {
        if (size < 0.3f) {
            return 0.5f;
        }
        if (size < 1.0f) {
            return 1.0f;
        }
        return 2.0f;
    }

    private static float facePoints(float size) {
        if (size < 0.3f) {
            return 0.5f;
        }
        if (size < 1.0f) {
            return 1.0f;
        }
        return 3.0f;
    }

    /**
     * Snow of {@code size} landing on {@code target} from {@code source} (null: nobody). It piles their coat up and slows
     * them stage by stage; only {@link SnowHooks#freezesSolid Cryo's} snow goes on to ice them over and freeze them solid.
     */
    public static void hit(ServerLevel world, LivingEntity target, float size, boolean faceShot, @Nullable Entity source) {
        if (!SnowFrost.canAffect(target)) {
            return;
        }
        boolean solid = SnowHooks.freezesSolid(source);
        Frost f = SnowFrost.get(target);
        if (f.frozen) {
            SnowFrost.boxHit(world, target, f, size >= 1.0f ? 3 : 1);
            SnowFrost.sync(world, target, f);
            return;
        }
        // a boss is coated and slowed, never iced or frozen solid
        solid &= !target.getType().builtInRegistryHolder().is(ConventionalEntityTypeTags.BOSSES);
        if (faceShot && target instanceof Player) {
            f.facePoints = Math.min(6.0f, f.facePoints + SnowFrost.facePoints(size));
            SnowFrost.faceImpact(world, target);
        }
        f.points = size >= 3.0f ? 6.0f : (size >= 2.0f ? (f.points < 5.0f ? 5.0f : f.points + 1.0f) : (f.points += SnowFrost.bodyPoints(size)));
        if (!solid) {
            f.points = Math.min(f.points, SnowHooks.EVERYDAY_MAX_POINTS);
        }
        f.lastHit = world.getGameTime();
        SnowFrost.chill(target, (int)(Math.min(f.points / 6.0f, 1.0f) * target.getTicksRequiredToFreeze()));
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, target.getX(), target.getY(0.6), target.getZ(), 4 + (int)(f.points * 3.0f), 0.3, 0.5, 0.3, 0.02);
        if (solid && size >= 3.0f) {
            SnowFrost.freeze(world, target, f);
        } else if (solid) {
            SnowFrost.climbed(world, target, f, size >= 1.0f ? 3 : 1);
        }
        SnowFrost.applyStageEffects(target, f);
        SnowFrost.sync(world, target, f);
    }

    /** Chills {@code target} to {@code ticks} of cold, always short of the point where the game's own freezing starts to hurt. */
    public static void chill(LivingEntity target, int ticks) {
        target.setTicksFrozen(Math.max(target.getTicksFrozen(), Math.min(ticks, target.getTicksRequiredToFreeze() - 1)));
    }

    private static void climbed(ServerLevel world, LivingEntity target, Frost f, int iceHits) {
        if (f.frozen) {
            return;
        }
        if (f.iced) {
            f.icedHits += iceHits;
            if (f.icedHits >= 10) {
                SnowFrost.freeze(world, target, f);
            }
            return;
        }
        if (f.points >= 6.0f) {
            SnowFrost.iceOver(world, target, f);
        }
    }

    private static void iceOver(ServerLevel world, LivingEntity target, Frost f) {
        f.iced = true;
        f.icedSince = world.getGameTime();
        f.icedHits = 0;
        f.points = 6.0f;
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), target.getX(), target.getY(0.5), target.getZ(), 30, 0.4, 0.8, 0.4, 0.08);
        world.playSound(null, target.getX(), target.getY(), target.getZ(), BlockSounds.GLASS_PLACE, SoundSource.PLAYERS, 1.0f, 1.4f);
        world.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 0.8f, 1.1f);
    }

    /** A big ball bursting over {@code target}: shuts them in snow-packed ice, or (from anyone but Cryo) only piles their coat up. */
    public static void bury(ServerLevel world, LivingEntity target, float size, @Nullable Entity source) {
        if (!SnowFrost.canAffect(target)) {
            return;
        }
        if (!SnowHooks.freezesSolid(source) || target.getType().builtInRegistryHolder().is(ConventionalEntityTypeTags.BOSSES)) {
            SnowFrost.hit(world, target, size, false, source);
            return;
        }
        Frost f = SnowFrost.get(target);
        if (!f.frozen) {
            SnowFrost.freeze(world, target, f);
        }
        int presses = Compat.clamp(BASE_PRESSES + Math.round((size - 2.0f) * 4.0f), BASE_PRESSES, MAX_PRESSES);
        f.required = Math.max(f.required, presses);
        SnowFrost.boxHit(world, target, f, Math.round(size * 1.5f));
        f.lastHit = world.getGameTime();
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), target.getX(), target.getY(0.5), target.getZ(), 30, 0.8, 1.0, 0.8, 0.15);
        SnowFrost.applyStageEffects(target, f);
        SnowFrost.sync(world, target, f);
    }

    public static void impactAt(ServerLevel world, Vec3 pos, int hits, LivingEntity alreadyHandled) {
        SnowHooks.impacted(world, pos);
        for (Map.Entry<LivingEntity, Frost> entry : new ArrayList<Map.Entry<LivingEntity, Frost>>(FROST.entrySet())) {
            LivingEntity target = entry.getKey();
            Frost f = entry.getValue();
            if (target == alreadyHandled || !f.frozen || target.level() != world || f.ice.isEmpty() || !(Vec3.atCenterOf((Vec3i)((Vec3i)f.ice.getFirst())).distanceToSqr(pos) <= 7.25)) continue;
            SnowFrost.boxHit(world, target, f, hits);
            SnowFrost.sync(world, target, f);
        }
    }

    public static boolean isTrapBlock(ServerLevel world, BlockPos pos) {
        for (Map.Entry<LivingEntity, Frost> e : FROST.entrySet()) {
            Frost f = e.getValue();
            if (!f.frozen || e.getKey().level() != world || f.ice.isEmpty()) continue;
            BlockPos c = f.ice.getFirst();
            if (Math.abs(pos.getX() - c.getX()) > 4 || Math.abs(pos.getZ() - c.getZ()) > 4 || pos.getY() < c.getY() - 2 || pos.getY() > c.getY() + 5) continue;
            return true;
        }
        return false;
    }

    public static String describe(LivingEntity target) {
        Frost f = FROST.get(target);
        if (f == null) {
            return "none";
        }
        return String.format("stage=%d points=%.2f iced=%s frozen=%s", f.stage(), f.points, f.iced, f.frozen);
    }

    public static boolean isFrozen(LivingEntity target) {
        Frost f = FROST.get(target);
        return f != null && f.frozen;
    }

    private static void freeze(ServerLevel world, LivingEntity target, Frost f) {
        f.frozen = true;
        f.iced = false;
        f.points = 6.0f;
        f.required = 10;
        f.progress = 0;
        f.boxHits = 0;
        f.lastJump = true;
        target.setDeltaMovement(Vec3.ZERO);
        target.needsSync = true;
        target.setShiftKeyDown(false);
        f.ice.clear();
        for (BlockPos p : SnowFrost.bodyBlocks(target)) {
            BlockState here = world.getBlockState(p);
            if (!here.isAir() && !here.canBeReplaced() && !here.is(Blocks.POWDER_SNOW) && !here.is(Blocks.SNOW)) continue;
            world.setBlockAndUpdate(p, Blocks.ICE.defaultBlockState());
            f.ice.add(p);
        }
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), target.getX(), target.getY(0.5), target.getZ(), 50, 0.5, 0.8, 0.5, 0.15);
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, target.getX(), target.getY(0.5), target.getZ(), 40, 0.8, 1.0, 0.8, 0.05);
        world.playSound(null, target.getX(), target.getY(), target.getZ(), BlockSounds.GLASS_PLACE, SoundSource.PLAYERS, 1.5f, 0.5f);
        world.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    private static void boxHit(ServerLevel world, LivingEntity target, Frost f, int count) {
        f.boxHits += count;
        boolean boxed = f.boxHits >= 10;
        f.required = Math.min(MAX_PRESSES, f.required + (boxed ? PRESSES_PER_BOX_HIT : 1) * count);
        for (BlockPos p : f.ice) {
            BlockState here = world.getBlockState(p);
            if (!here.isAir() && !here.canBeReplaced()) continue;
            world.setBlockAndUpdate(p, Blocks.ICE.defaultBlockState());
        }
        if (!boxed) {
            world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), target.getX(), target.getY(0.5), target.getZ(), 8, 0.4, 0.7, 0.4, 0.05);
            world.playSound(null, target.getX(), target.getY(), target.getZ(), BlockSounds.GLASS_HIT, SoundSource.PLAYERS, 0.8f, 1.2f);
            return;
        }
        int over = f.boxHits - 10;
        target.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 300, Math.min(4, 1 + over / 4), false, false, true));
        SnowPlacer.snowBox(world, f.ice, Math.min(3, 1 + over / 8));
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), target.getX(), target.getY(0.5), target.getZ(), 15, 0.8, 1.0, 0.8, 0.1);
        world.playSound(null, target.getX(), target.getY(), target.getZ(), BlockSounds.SNOW_PLACE, SoundSource.PLAYERS, 1.0f, 0.7f);
    }

    /** {@code player} heaved against the ice they're frozen in (Kingdoms' struggle keys): true if they were in some. */
    public static boolean heave(ServerPlayer player) {
        Frost f = FROST.get(player);
        if (f == null || !SnowFrost.isFrozen(player)) {
            return false;
        }
        ++f.progress;
        SnowFrost.crack(player.level(), player, f);
        return true;
    }

    private static void crack(ServerLevel world, LivingEntity target, Frost f) {
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), target.getX(), target.getY(0.5), target.getZ(), 10, 0.4, 0.7, 0.4, 0.1);
        float pitch = 0.6f + 0.8f * Math.min(1.0f, (float)f.progress / (float)Math.max(1, f.required));
        world.playSound(null, target.getX(), target.getY(), target.getZ(), BlockSounds.GLASS_HIT, SoundSource.PLAYERS, 1.0f, pitch);
        if (f.progress >= f.required) {
            SnowFrost.breakOut(world, target, f, true);
        }
    }

    private static void breakOut(ServerLevel world, LivingEntity target, Frost f, boolean powder) {
        if (target instanceof ServerPlayer player) {
            SnowHooks.showStruggle(player, SnowHooks.Held.FROZEN, 0, 0);
        }
        for (BlockPos p : f.ice) {
            if (!world.getBlockState(p).is(Blocks.ICE)) continue;
            world.setBlockAndUpdate(p, powder ? Blocks.POWDER_SNOW.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        if (powder) {
            SnowPlacer.powderRing(world, f.ice);
        }
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), target.getX(), target.getY(0.5), target.getZ(), 70, 0.6, 1.0, 0.6, 0.3);
        world.playSound(null, target.getX(), target.getY(), target.getZ(), BlockSounds.GLASS_BREAK, SoundSource.PLAYERS, 1.5f, 0.8f);
        if (f.boxHits >= 10) {
            target.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 200, Math.min(4, 1 + (f.boxHits - 10) / 4), false, false, true));
        }
        f.frozen = false;
        f.ice.clear();
        f.points = 0.0f;
        f.iced = false;
        f.progress = 0;
        f.boxHits = 0;
        target.setTicksFrozen(0);
        SnowFrost.setModifier(target, (Holder<Attribute>)Attributes.MOVEMENT_SPEED, NO_MOVE, false);
        SnowFrost.setModifier(target, (Holder<Attribute>)Attributes.JUMP_STRENGTH, NO_JUMP, false);
        if (powder && target.isAlive() && target instanceof Player) {
            // out, but still caked: it falls away by itself, sooner by a fire
            f.points = 4.0f;
            f.lastHit = world.getGameTime();
        }
        SnowFrost.sync(world, target, f);
    }

    private static void chillInPowderSnow(ServerLevel world, long now) {
        HashSet<LivingEntity> seen = new HashSet<LivingEntity>();
        for (ServerPlayer player : world.players()) {
            for (LivingEntity livingEntity : List.of(player)) {
                boolean inPowder;
                if (!livingEntity.isAlive() || SnowEngulf.isEngulfed(livingEntity) || !seen.add(livingEntity) || !SnowFrost.canAffect(livingEntity)) continue;
                // someone brought over land still being made: reading it would stop the server until it is
                if (!Loaded.made(world, livingEntity.blockPosition())) continue;
                boolean bl = inPowder = world.getBlockState(livingEntity.blockPosition()).is(Blocks.POWDER_SNOW) || world.getBlockState(BlockPos.containing((double)livingEntity.getX(), (double)livingEntity.getEyeY(), (double)livingEntity.getZ())).is(Blocks.POWDER_SNOW);
                if (!inPowder) continue;
                Frost f = SnowFrost.get(livingEntity);
                if (f.frozen) continue;
                // powder snow coats and slows; it never ices anyone over by itself
                f.points = Math.min(Math.max(f.points, SnowHooks.EVERYDAY_MAX_POINTS), Math.max(f.points + 0.35f, livingEntity.getPercentFrozen() * 5.0f));
                f.lastHit = now;
                SnowFrost.applyStageEffects(livingEntity, f);
                SnowFrost.sync(world, livingEntity, f);
            }
        }
    }

    /** Every bit of snow and ice off {@code target}. */
    public static void clearAll(ServerLevel world, LivingEntity target) {
        Frost f = FROST.get(target);
        if (f == null) {
            return;
        }
        if (f.frozen) {
            SnowFrost.breakOut(world, target, f, false);
        }
        f.points = 0.0f;
        f.facePoints = 0.0f;
        f.iced = false;
        SnowFrost.applyStageEffects(target, f);
        SnowFrost.sync(world, target, f);
        FROST.remove(target);
    }

    private static void faceImpact(ServerLevel world, LivingEntity target) {
        double y = target.getEyeY();
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), target.getX(), y, target.getZ(), 25, 0.2, 0.2, 0.2, 0.2);
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, target.getX(), y, target.getZ(), 15, 0.3, 0.3, 0.3, 0.08);
        world.sendParticles((ParticleOptions)ParticleTypes.POOF, target.getX(), y, target.getZ(), 4, 0.1, 0.1, 0.1, 0.02);
        world.playSound(null, target.getX(), y, target.getZ(), BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 1.2f, 1.6f);
    }

    private static void tick(ServerLevel world) {
        long now = world.getGameTime();
        if (now % 20L == 0L) {
            SnowFrost.chillInPowderSnow(world, now);
        }
        for (Map.Entry<LivingEntity, Frost> entry : new ArrayList<Map.Entry<LivingEntity, Frost>>(FROST.entrySet())) {
            LivingEntity target = entry.getKey();
            Frost f = entry.getValue();
            if (target.level() != world) continue;
            if (now % 20L == 0L) {
                SnowFrost.resync(target, f);
            }
            if (f.frozen) {
                boolean iceLeft = f.ice.stream().anyMatch(p -> world.getBlockState(p).is(Blocks.ICE));
                if (!target.isAlive() || !iceLeft) {
                    SnowFrost.breakOut(world, target, f, target.isAlive());
                    continue;
                }
                if (now % 10L == 0L && SnowFrost.nearHeat(world, target, f)) {
                    SnowFrost.thawEffects(world, target, 40);
                    SnowFrost.breakOut(world, target, f, false);
                    continue;
                }
                target.setDeltaMovement(0.0, Math.min(0.0, target.getDeltaMovement().y), 0.0);
                SnowFrost.chill(target, target.getTicksRequiredToFreeze());
                if (target instanceof ServerPlayer) {
                    ServerPlayer player = (ServerPlayer)target;
                    if (SnowHooks.hasStruggle()) {
                        SnowHooks.showStruggle(player, SnowHooks.Held.FROZEN, f.progress, f.required);
                    } else {
                        // no struggle bar to send heaves: a press of jump cracks the ice, and so does holding it, slower
                        boolean jump = player.getLastClientInput().jump();
                        if (jump && (!f.lastJump || now % 6L == 0L)) {
                            ++f.progress;
                            SnowFrost.crack(world, target, f);
                        }
                        f.lastJump = jump;
                    }
                } else if (now % 15L == 0L) {
                    ++f.progress;
                    SnowFrost.crack(world, target, f);
                }
            } else if (f.iced) {
                if (now % 10L == 0L && SnowFrost.nearHeat(world, target, f)) {
                    f.iced = false;
                    f.points = 4.0f;
                    f.lastHit = now;
                    SnowFrost.thawEffects(world, target, 30);
                    SnowFrost.applyStageEffects(target, f);
                    SnowFrost.sync(world, target, f);
                    continue;
                }
                long left = 300L - (now - f.icedSince);
                if (left <= 0L) {
                    SnowFrost.freeze(world, target, f);
                    SnowFrost.applyStageEffects(target, f);
                    SnowFrost.sync(world, target, f);
                    continue;
                }
                if (now % 10L == 0L) {
                    world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), target.getX(), target.getY(0.5), target.getZ(), 2, 0.3, 0.6, 0.3, 0.01);
                }
            } else if (f.points > 0.0f && now % 20L == 0L && SnowFrost.nearHeat(world, target, f)) {
                f.points = Math.max(0.0f, f.points - 1.0f);
                SnowFrost.thawEffects(world, target, 10);
                SnowFrost.sync(world, target, f);
            } else if (f.points > 0.0f && now - f.lastHit > 200L && now % 140L == 0L) {
                f.points = Math.max(0.0f, f.points - 1.0f);
                world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), target.getX(), target.getY(0.55), target.getZ(), 14, (double)target.getBbWidth() * 0.4, (double)target.getBbHeight() * 0.25, (double)target.getBbWidth() * 0.4, 0.02);
                world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, target.getX(), target.getY(0.5), target.getZ(), 6, (double)target.getBbWidth() * 0.4, (double)target.getBbHeight() * 0.3, (double)target.getBbWidth() * 0.4, 0.01);
                world.playSound(null, target.getX(), target.getY(), target.getZ(), BlockSounds.SNOW_FALL, SoundSource.PLAYERS, 0.6f, 1.1f);
                SnowFrost.sync(world, target, f);
            }
            if (now % 10L == 0L) {
                SnowFrost.applyStageEffects(target, f);
            }
            if (f.facePoints >= 1.0f) {
                float yaw = target.getYHeadRot();
                float delta = Mth.wrapDegrees((float)(yaw - f.lastYaw));
                f.lastYaw = yaw;
                if (Math.abs(delta) > 2.0f) {
                    if (Math.signum(delta) != Math.signum(f.swing) && Math.abs(f.swing) >= 25.0f) {
                        f.facePoints = Math.max(0.0f, f.facePoints - 1.0f);
                        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), target.getX(), target.getEyeY(), target.getZ(), 12, 0.25, 0.1, 0.25, 0.1);
                        world.playSound(null, target.getX(), target.getEyeY(), target.getZ(), BlockSounds.SNOW_FALL, SoundSource.PLAYERS, 0.8f, 1.3f);
                        f.swing = 0.0f;
                        SnowFrost.sync(world, target, f);
                    }
                    f.swing = Math.signum(delta) == Math.signum(f.swing) ? f.swing + delta : delta;
                }
            } else {
                f.lastYaw = target.getYHeadRot();
            }
            if (f.frozen || !(f.points <= 0.0f) || !(f.facePoints < 1.0f)) continue;
            SnowFrost.applyStageEffects(target, f);
            FROST.remove(target);
        }
    }

    private static void applyStageEffects(LivingEntity target, Frost f) {
        int stage = f.stage();
        if (stage >= 1) {
            target.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 25, 0, false, false, true));
        }
        if (stage >= 2) {
            target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 25, stage >= 3 ? 1 : 0, false, false, true));
        }
        if (f.frozen) {
            // too numb to strike, as in any shell of ice
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 25, 4, false, false, false));
        }
        SnowFrost.setModifier(target, (Holder<Attribute>)Attributes.JUMP_STRENGTH, NO_JUMP, stage >= 4);
        SnowFrost.setModifier(target, (Holder<Attribute>)Attributes.MOVEMENT_SPEED, NO_MOVE, f.frozen);
    }

    /**
     * Whether where {@code target} stands thaws them: whatever Body Heat counts as warming someone (a fire or hearth near,
     * a warmed room, a hot land; {@link BodyHeat#airAt}), or being on fire. Read afresh every {@link #WARM_EVERY} ticks.
     */
    private static boolean nearHeat(ServerLevel world, LivingEntity target, Frost f) {
        if (target.isOnFire()) {
            return true;
        }
        long now = world.getGameTime();
        if (now >= f.warmReadAt) {
            f.warmReadAt = now + WARM_EVERY;
            f.warm = BodyHeat.airAt(world, target.blockPosition()) >= THAWING_AIR;
        }
        return f.warm;
    }

    /** How much snow is on {@code target}: 0 none, 6 iced over. Server only. */
    public static float points(LivingEntity target) {
        Frost f = FROST.get(target);
        return f == null ? 0.0f : f.points;
    }

    private static void thawEffects(ServerLevel world, LivingEntity target, int amount) {
        world.sendParticles((ParticleOptions)ParticleTypes.CLOUD, target.getX(), target.getY(0.6), target.getZ(), amount / 2, (double)target.getBbWidth() * 0.4, (double)target.getBbHeight() * 0.3, (double)target.getBbWidth() * 0.4, 0.02);
        world.sendParticles((ParticleOptions)ParticleTypes.FALLING_WATER, target.getX(), target.getY(0.5), target.getZ(), amount, (double)target.getBbWidth() * 0.5, (double)target.getBbHeight() * 0.4, (double)target.getBbWidth() * 0.5, 0.0);
        world.playSound(null, target.getX(), target.getY(), target.getZ(), target.isOnFire() ? SoundEvents.FIRE_EXTINGUISH : SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.PLAYERS, 0.5f, 1.6f);
    }

    private static Frost get(LivingEntity target) {
        return FROST.computeIfAbsent(target, t -> {
            Frost f = new Frost();
            f.lastYaw = t.getYHeadRot();
            return f;
        });
    }

    private static List<BlockPos> bodyBlocks(LivingEntity target) {
        ArrayList<BlockPos> list = new ArrayList<BlockPos>();
        AABB b = target.getBoundingBox();
        for (int x = Mth.floor((double)b.minX); x <= Mth.floor((double)(b.maxX - 1.0E-4)); ++x) {
            for (int y = Mth.floor((double)b.minY); y <= Mth.floor((double)(b.maxY - 1.0E-4)); ++y) {
                for (int z = Mth.floor((double)b.minZ); z <= Mth.floor((double)(b.maxZ - 1.0E-4)); ++z) {
                    list.add(new BlockPos(x, y, z));
                }
            }
        }
        if (target instanceof Player) {
            BlockPos feet = target.blockPosition();
            list.clear();
            list.add(feet);
            list.add(feet.above());
        }
        return list;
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

    private static void sync(ServerLevel world, LivingEntity target, Frost f) {
        int stage = f.stage();
        int face = (int)f.facePoints;
        if (stage == f.sentStage && face == f.sentFace && f.frozen == f.sentFrozen) {
            return;
        }
        f.sentStage = stage;
        f.sentFace = face;
        f.sentFrozen = f.frozen;
        SnowNetworking.FrostS2C packet = new SnowNetworking.FrostS2C(target.getId(), stage, face, f.frozen);
        Platform.sendToTracking((Entity)target, packet);
        if (target instanceof ServerPlayer) {
            ServerPlayer self = (ServerPlayer)target;
            Platform.send(self, packet);
        }
    }

    private static void resync(LivingEntity target, Frost f) {
        if (f.sentStage <= 0 && f.sentFace <= 0 && !f.sentFrozen) {
            return;
        }
        SnowNetworking.FrostS2C packet = new SnowNetworking.FrostS2C(target.getId(), f.sentStage, Math.max(0, f.sentFace), f.sentFrozen);
        Platform.sendToTracking((Entity)target, packet);
        if (target instanceof ServerPlayer) {
            ServerPlayer self = (ServerPlayer)target;
            Platform.send(self, packet);
        }
    }

    private static boolean canAffect(LivingEntity target) {
        Player p;
        if (!target.isAlive() || !target.canFreeze()) {
            return false;
        }
        return !(target instanceof Player) || !(p = (Player)target).isSpectator();
    }

    private static final class Frost {
        float points;
        long lastHit;
        float facePoints;
        boolean frozen;
        List<BlockPos> ice = new ArrayList<BlockPos>();
        int boxHits;
        int required;
        int progress;
        boolean lastJump;
        float lastYaw;
        float swing;
        int sentStage = -1;
        int sentFace = -1;
        boolean sentFrozen;
        boolean iced;
        long icedSince;
        int icedHits;
        /** {@link #nearHeat}, and when to read it again. */
        boolean warm;
        long warmReadAt;

        private Frost() {
        }

        int stage() {
            return this.frozen || this.iced ? 6 : Math.min(5, (int)this.points);
        }
    }
}

