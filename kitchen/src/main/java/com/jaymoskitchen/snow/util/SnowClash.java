package com.jaymoskitchen.snow.util;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.Snow;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.entity.SnowmanEntity;
import com.jaymoskitchen.snow.network.SnowNetworking;
import com.jaymoskitchen.snow.registry.BlockSounds;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.util.SnowFrost;

public final class SnowClash {
    public static final int UP = 0;
    public static final int LEFT = 1;
    public static final int DOWN = 2;
    public static final int RIGHT = 3;
    private static final Identifier NO_MOVE_ID = Snow.id("clash_no_move");
    private static final Identifier NO_JUMP_ID = Snow.id("clash_no_jump");
    private static final AttributeModifier NO_MOVE = new AttributeModifier(NO_MOVE_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final AttributeModifier NO_JUMP = new AttributeModifier(NO_JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final int BREAK_TICKS = 15;
    private static Mode mode = Mode.CLASH;
    private static final int FAKE_TICKS = 40;
    private static final List<Clash> CLASHES = new ArrayList<Clash>();
    private static int botMinTicks = 7;
    private static int botMaxTicks = 12;
    private static float botMistake = 0.15f;
    private static final int EAT_TICKS = 12;
    private static final List<Eat> EATS = new ArrayList<Eat>();

    public static Mode mode() {
        return mode;
    }

    public static void setMode(Mode m) {
        mode = m;
    }

    private SnowClash() {
    }

    public static void register() {
        Platform.onLevelTick(SnowClash::tick);
        Platform.onLevelTick(SnowClash::tickEats);
        Platform.onServerStopping(server -> {
            for (Clash c : new ArrayList<Clash>(CLASHES)) {
                SnowClash.cancel(c);
            }
            CLASHES.clear();
            for (Eat e : EATS) {
                if (!e.lose.isRemoved()) {
                    e.lose.discard();
                }
                if (e.win.isRemoved()) continue;
                e.win.setClashing(false);
            }
            EATS.clear();
        });
    }

    public static boolean isClashing(Player player) {
        for (Clash c : CLASHES) {
            if (c.playerA != player && c.playerB != player) continue;
            return true;
        }
        return false;
    }

    public static boolean isClashing(LivingEntity entity) {
        for (Clash c : CLASHES) {
            if (c.playerA != entity && c.playerB != entity) continue;
            return true;
        }
        return false;
    }

    private static @Nullable LivingEntity ownerOf(BigSnowballEntity ball) {
        SnowmanEntity s;
        Player player = ball.getOwner();
        if (player instanceof ServerPlayer) {
            ServerPlayer p = (ServerPlayer)player;
            return p;
        }
        if (ball.getBotOwner() instanceof SnowmanEntity snowman && snowman.getFirstPassenger() instanceof ServerPlayer rider) {
            return rider;
        }
        return ball.getBotOwner();
    }

    public static void setBotDifficulty(int minTicks, int maxTicks, float mistakeChance) {
        botMinTicks = minTicks;
        botMaxTicks = maxTicks;
        botMistake = mistakeChance;
    }

    public static boolean tryStart(ServerLevel world, BigSnowballEntity a, BigSnowballEntity b) {
        LivingEntity pa = SnowClash.ownerOf(a);
        LivingEntity pb = SnowClash.ownerOf(b);
        if (pa == null || pb == null) {
            return false;
        }
        if (!(pa instanceof ServerPlayer) && !(pb instanceof ServerPlayer)) {
            return false;
        }
        if (pa == pb || SnowClash.isClashing(pa) || SnowClash.isClashing(pb) || a.isClashing() || b.isClashing()) {
            return false;
        }
        Clash c = new Clash();
        c.world = world;
        c.ballA = a;
        c.ballB = b;
        c.playerA = pa;
        c.playerB = pb;
        float total = a.getSize() + b.getSize();
        c.needed = Compat.clamp(3 + Math.round(total / 2.0f), 4, 9);
        c.totalTicks = 80 + Math.round(total * 15.0f);
        c.endTick = world.getGameTime() + (long)c.totalTicks;
        c.center = a.position().add(b.position()).scale(0.5);
        c.fake = mode == Mode.FALL || mode == Mode.BREAK;
        c.shatter = mode == Mode.BREAK;
        c.startTick = world.getGameTime();
        if (c.fake) {
            c.totalTicks = c.shatter ? 15 : 40;
            c.endTick = world.getGameTime() + (long)c.totalTicks;
        }
        c.promptA = world.getRandom().nextInt(4);
        c.promptB = world.getRandom().nextInt(4);
        c.botCooldownA = 20 + world.getRandom().nextInt(10);
        c.botCooldownB = 20 + world.getRandom().nextInt(10);
        Vec3 dir = b.position().subtract(a.position());
        c.dir = dir = dir.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : dir.normalize();
        c.base = c.center;
        a.setPos(c.center.subtract(dir.scale((double)(a.getSize() / 2.0f) + 0.05)));
        b.setPos(c.center.add(dir.scale((double)(b.getSize() / 2.0f) + 0.05)));
        a.setClashing(true);
        b.setClashing(true);
        SnowClash.freezePlayer(pa, true);
        SnowClash.freezePlayer(pb, true);
        SnowClash.clashAnim(pa, true);
        SnowClash.clashAnim(pb, true);
        CLASHES.add(c);
        world.playSound(null, c.center.x, c.center.y, c.center.z, SoundEvents.IRON_GOLEM_HURT, SoundSource.PLAYERS, 2.0f, 0.5f);
        world.playSound(null, c.center.x, c.center.y, c.center.z, (SoundEvent)SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.6f, 1.6f);
        SnowClash.clashBurst(world, c.center, total);
        SnowClash.crater(world, c.center, total);
        SnowClash.sync(c);
        return true;
    }

    public static void press(LivingEntity player, int dir) {
        for (Clash c : CLASHES) {
            int side;
            boolean isA;
            boolean bl = isA = c.playerA == player;
            if (!isA && c.playerB != player) continue;
            if (c.fake) {
                return;
            }
            int prompt = isA ? c.promptA : c.promptB;
            int n = side = isA ? 1 : -1;
            if (dir == prompt) {
                c.push += side;
                if (isA) {
                    c.promptA = SnowClash.nextPrompt(c, c.promptA);
                } else {
                    c.promptB = SnowClash.nextPrompt(c, c.promptB);
                }
                c.world.playSound(null, player.getX(), player.getY(), player.getZ(), (SoundEvent)SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.6f, 1.0f + (float)Math.max(0, c.push * side) * 0.1f);
            } else {
                c.push -= side;
                c.world.playSound(null, player.getX(), player.getY(), player.getZ(), (SoundEvent)SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.8f, 0.6f);
            }
            if (c.push >= c.needed) {
                SnowClash.finish(c, true);
            } else if (c.push <= -c.needed) {
                SnowClash.finish(c, false);
            } else {
                SnowClash.sync(c);
            }
            return;
        }
    }

    private static int nextPrompt(Clash c, int last) {
        int p = c.world.getRandom().nextInt(3);
        return p >= last ? p + 1 : p;
    }

    private static void tick(ServerLevel world) {
        for (Clash c : new ArrayList<Clash>(CLASHES)) {
            boolean broken;
            if (c.world != world) continue;
            boolean bl = broken = c.ballA.isRemoved() || c.ballB.isRemoved() || !c.playerA.isAlive() || !c.playerB.isAlive() || c.playerA.isRemoved() || c.playerB.isRemoved() || c.playerA.level() != world || c.playerB.level() != world;
            if (broken) {
                SnowClash.cancel(c);
                continue;
            }
            if (c.fake && world.getGameTime() >= c.endTick) {
                if (c.shatter) {
                    SnowClash.shatter(c);
                    continue;
                }
                SnowClash.drop(c);
                continue;
            }
            if (c.shatter) {
                float k = (float)(world.getGameTime() - c.startTick) / 15.0f;
                for (BigSnowballEntity bigSnowballEntity : new BigSnowballEntity[]{c.ballA, c.ballB}) {
                    float s = bigSnowballEntity.getSize();
                    world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), bigSnowballEntity.getX(), bigSnowballEntity.getY() + (double)(s / 2.0f), bigSnowballEntity.getZ(), (int)(2.0f + k * 10.0f), (double)s * 0.45, (double)s * 0.45, (double)s * 0.45, 0.05 + (double)k * 0.15);
                }
                if ((world.getGameTime() - c.startTick) % 4L == 0L) {
                    world.playSound(null, c.center.x, c.center.y, c.center.z, BlockSounds.POWDER_SNOW_BREAK, SoundSource.PLAYERS, 1.2f, 0.6f + k * 0.6f);
                }
            }
            SnowClash.slide(c);
            if (world.getGameTime() % 3L == 0L) {
                world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), c.center.x, c.center.y, c.center.z, 4, 0.15, 0.3, 0.15, 0.2);
                world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, c.center.x, c.center.y, c.center.z, 2, 0.2, 0.3, 0.2, 0.08);
            }
            if (world.getGameTime() % 8L == 0L) {
                world.playSound(null, c.center.x, c.center.y, c.center.z, BlockSounds.SNOW_HIT, SoundSource.PLAYERS, 1.2f, 0.6f);
            }
            float strength = Math.min(6.0f, c.ballA.getSize() + c.ballB.getSize());
            for (LivingEntity thrower : new LivingEntity[]{c.playerA, c.playerB}) {
                thrower.setDeltaMovement(0.0, Math.min(0.0, thrower.getDeltaMovement().y), 0.0);
                thrower.needsSync = true;
                SnowClash.aura(world, thrower, world.getGameTime(), strength);
            }
            if (c.fake) continue;
            if (!(c.playerA instanceof ServerPlayer) && --c.botCooldownA <= 0) {
                c.botCooldownA = botMinTicks + world.getRandom().nextInt(Math.max(1, botMaxTicks - botMinTicks + 1));
                SnowClash.press(c.playerA, world.getRandom().nextFloat() < botMistake ? (c.promptA + 1) % 4 : c.promptA);
                if (!CLASHES.contains(c)) continue;
            }
            if (!(c.playerB instanceof ServerPlayer) && --c.botCooldownB <= 0) {
                c.botCooldownB = botMinTicks + world.getRandom().nextInt(Math.max(1, botMaxTicks - botMinTicks + 1));
                SnowClash.press(c.playerB, world.getRandom().nextFloat() < botMistake ? (c.promptB + 1) % 4 : c.promptB);
                if (!CLASHES.contains(c)) continue;
            }
            if (world.getGameTime() >= c.endTick) {
                if (c.push == 0) {
                    SnowClash.tie(c);
                    continue;
                }
                SnowClash.finish(c, c.push > 0);
                continue;
            }
            if (world.getGameTime() % 10L != 0L) continue;
            SnowClash.sync(c);
            SnowClash.clashAnim(c.playerA, true);
            SnowClash.clashAnim(c.playerB, true);
        }
    }

    private static void finish(Clash c, boolean aWins) {
        BigSnowballEntity winBall = aWins ? c.ballA : c.ballB;
        BigSnowballEntity loseBall = aWins ? c.ballB : c.ballA;
        LivingEntity winner = aWins ? c.playerA : c.playerB;
        LivingEntity loser = aWins ? c.playerB : c.playerA;
        SnowClash.end(c, aWins ? 1 : 2, aWins ? 2 : 1);
        winBall.setClashing(true);
        loseBall.setClashing(true);
        Eat e = new Eat();
        e.world = c.world;
        e.win = winBall;
        e.lose = loseBall;
        e.loser = loser;
        e.winStart = winBall.getSize();
        e.loseStart = loseBall.getSize();
        e.gain = Math.max(0.0f, Math.min(10.0f, e.winStart + e.loseStart * 0.5f) - e.winStart);
        e.from = winBall.position();
        e.to = loseBall.position().add(0.0, (double)((e.loseStart - e.winStart - e.gain) / 2.0f), 0.0);
        EATS.add(e);
        c.world.playSound(null, c.center.x, c.center.y, c.center.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 2.0f, 0.7f);
        c.world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), c.center.x, c.center.y, c.center.z, 30, 0.4, 0.4, 0.4, 0.3);
        c.world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, winner.getX(), winner.getY() + 1.0, winner.getZ(), 20, 0.4, 0.6, 0.4, 0.05);
    }

    private static void tickEats(ServerLevel world) {
        for (Eat e : new ArrayList<Eat>(EATS)) {
            if (e.world != world) continue;
            if (e.win.isRemoved()) {
                EATS.remove(e);
                if (e.lose.isRemoved()) continue;
                e.lose.discard();
                continue;
            }
            ++e.ticks;
            float t = Math.min(1.0f, (float)e.ticks / 12.0f);
            float ease = t * t * (3.0f - 2.0f * t);
            e.win.setSize(e.winStart + e.gain * ease);
            e.win.setPos(e.from.lerp(e.to, (double)ease));
            Vec3 mid = e.win.position().add(0.0, (double)(e.win.getSize() / 2.0f), 0.0);
            if (!e.lose.isRemoved()) {
                float s = Math.max(0.1f, e.loseStart * (1.0f - ease));
                e.lose.setSize(s);
                e.lose.setPos(e.to.add(0.0, (double)((e.winStart + e.gain - s) / 2.0f), 0.0));
            }
            if (e.ticks % 2 == 0) {
                world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), mid.x, mid.y, mid.z, 8, (double)e.win.getSize() * 0.4, (double)e.win.getSize() * 0.4, (double)e.win.getSize() * 0.4, 0.15);
                world.playSound(null, mid.x, mid.y, mid.z, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 1.0f, 0.6f + t * 0.5f);
            }
            if (!(t >= 1.0f)) continue;
            EATS.remove(e);
            if (!e.lose.isRemoved()) {
                e.lose.discard();
            }
            e.win.setClashing(false);
            world.sendParticles((ParticleOptions)ParticleTypes.EXPLOSION, mid.x, mid.y, mid.z, 1, 0.0, 0.0, 0.0, 0.0);
            world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), mid.x, mid.y, mid.z, 40, 0.5, 0.5, 0.5, 0.3);
            world.playSound(null, mid.x, mid.y, mid.z, BlockSounds.SNOW_PLACE, SoundSource.PLAYERS, 2.0f, 0.6f);
            if (e.loser.isAlive() && !e.loser.isRemoved() && e.loser.level() == world) {
                e.win.launchHoming(e.loser, 2.0f);
                continue;
            }
            e.win.setDeltaMovement(0.0, -0.1, 0.0);
        }
    }

    private static void slide(Clash c) {
        float maxShift = Math.min(c.ballA.getSize(), c.ballB.getSize()) * 0.5f;
        float target = c.needed == 0 ? 0.0f : Compat.clamp((float)c.push / (float)c.needed, -1.0f, 1.0f) * maxShift;
        c.shown += (target - c.shown) * 0.25f;
        double wobble = Math.sin((double)c.world.getGameTime() * 1.7) * 0.02 * (double)(1.0f + Math.abs(target));
        c.center = c.base.add(c.dir.scale((double)c.shown + wobble));
        c.ballA.setPos(c.center.subtract(c.dir.scale((double)(c.ballA.getSize() / 2.0f) + 0.05)));
        c.ballB.setPos(c.center.add(c.dir.scale((double)(c.ballB.getSize() / 2.0f) + 0.05)));
    }

    private static void shatter(Clash c) {
        SnowClash.end(c, 0, 0);
        ServerLevel world = c.world;
        float total = c.ballA.getSize() + c.ballB.getSize();
        for (BigSnowballEntity b : new BigSnowballEntity[]{c.ballA, c.ballB}) {
            float s = b.getSize();
            Vec3 mid = b.position().add(0.0, (double)(s / 2.0f), 0.0);
            boolean packed = b.isPacked();
            b.discard();
            int chunks = Compat.clamp(Math.round(2.0f + s * 2.0f), 3, 10);
            for (int i = 0; i < chunks; ++i) {
                BigSnowballEntity chunk = new BigSnowballEntity((Level)world, mid.x, mid.y, mid.z);
                float cs = Compat.clamp(s * (0.18f + world.getRandom().nextFloat() * 0.17f), 0.25f, 0.9f);
                chunk.setSize(cs);
                chunk.setPacked(packed);
                chunk.setState(0);
                double a = world.getRandom().nextDouble() * Math.PI * 2.0;
                double out = 0.15 + world.getRandom().nextDouble() * 0.25;
                chunk.setPos(mid.x - (double)(cs / 2.0f) + Math.cos(a) * (double)s * 0.3, mid.y - (double)(cs / 2.0f), mid.z + Math.sin(a) * (double)s * 0.3);
                chunk.setDeltaMovement(Math.cos(a) * out, 0.15 + world.getRandom().nextDouble() * 0.25, Math.sin(a) * out);
                world.addFreshEntity((Entity)chunk);
            }
            world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), mid.x, mid.y, mid.z, (int)(40.0f + s * 30.0f), (double)s * 0.5, (double)s * 0.5, (double)s * 0.5, 0.35);
            world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, mid.x, mid.y, mid.z, (int)(15.0f + s * 10.0f), (double)s * 0.5, (double)s * 0.5, (double)s * 0.5, 0.15);
        }
        world.sendParticles((ParticleOptions)ParticleTypes.EXPLOSION, c.center.x, c.center.y, c.center.z, 1, 0.0, 0.0, 0.0, 0.0);
        world.sendParticles((ParticleOptions)ParticleTypes.CLOUD, c.center.x, c.center.y, c.center.z, (int)(10.0f + total * 4.0f), (double)total * 0.3, (double)total * 0.3, (double)total * 0.3, 0.08);
        world.playSound(null, c.center.x, c.center.y, c.center.z, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 2.5f, 0.5f);
        world.playSound(null, c.center.x, c.center.y, c.center.z, (SoundEvent)SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.5f, 1.8f);
    }

    private static void drop(Clash c) {
        SnowClash.end(c, 0, 0);
        BigSnowballEntity[] balls = new BigSnowballEntity[]{c.ballA, c.ballB};
        for (int i = 0; i < 2; ++i) {
            BigSnowballEntity b = balls[i];
            b.setOwner(null);
            b.setState(0);
            b.setDeltaMovement(c.dir.scale(i == 0 ? -0.08 : 0.08).add(0.0, -0.05, 0.0));
            b.needsSync = true;
        }
        c.world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), c.center.x, c.center.y, c.center.z, 25, 0.3, 0.4, 0.3, 0.1);
        c.world.playSound(null, c.center.x, c.center.y, c.center.z, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 1.5f, 0.7f);
    }

    private static void crater(ServerLevel world, Vec3 at, float totalSize) {
        double radius = Compat.clamp(1.5 + (double)totalSize * 0.6, 2.0, 7.0);
        double reach = 3.0 + (double)totalSize * 1.5;
        int r = (int)Math.ceil(radius + 1.0);
        int cx = Mth.floor((double)at.x);
        int cz = Mth.floor((double)at.z);
        boolean any = false;
        for (int dx = -r; dx <= r; ++dx) {
            for (int dz = -r; dz <= r; ++dz) {
                int layers;
                int z;
                int x;
                int topY;
                double d = Math.sqrt(dx * dx + dz * dz) + (double)world.getRandom().nextFloat() * 0.6 - 0.3;
                if (d > radius + 1.0 || at.y - (double)(topY = world.getHeight(Heightmap.Types.WORLD_SURFACE, x = cx + dx, z = cz + dz) - 1) > reach || (double)topY > at.y + 1.0) continue;
                BlockPos pos = new BlockPos(x, topY, z);
                BlockState state = world.getBlockState(pos);
                boolean layer = state.is(Blocks.SNOW);
                boolean block = state.is(Blocks.SNOW_BLOCK);
                if (!layer && !block || SnowFrost.isTrapBlock(world, pos)) continue;
                int n = layers = block ? 8 : (Integer)state.getValue((Property)SnowLayerBlock.LAYERS);
                if (d <= radius) {
                    BlockPos under = pos.below();
                    boolean solidUnder = world.getBlockState(under).isFaceSturdy((BlockGetter)world, under, Direction.UP);
                    double f = Math.max(0.0, d / radius);
                    int target = Compat.clamp(1 + (int)Math.floor((double)(layers - 1) * f * f), 1, layers);
                    if (d < radius * 0.3 && solidUnder) {
                        world.setBlockAndUpdate(pos, ModBlocks.SNOW_TRACK.at(pos));
                    } else if (target < layers) {
                        world.setBlockAndUpdate(pos, (BlockState)Blocks.SNOW.defaultBlockState().setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(target)));
                    }
                    any = true;
                    continue;
                }
                if (!layer || layers >= 8) continue;
                world.setBlockAndUpdate(pos, (BlockState)state.setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(Math.min(8, layers + 1 + world.getRandom().nextInt(2)))));
            }
        }
        if (any) {
            double gy = world.getHeight(Heightmap.Types.WORLD_SURFACE, cx, cz);
            world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), at.x, gy + 0.2, at.z, (int)(40.0 + radius * 20.0), radius * 0.5, 0.2, radius * 0.5, 0.25);
            world.sendParticles((ParticleOptions)ParticleTypes.CLOUD, at.x, gy + 0.2, at.z, (int)(radius * 6.0), radius * 0.5, 0.1, radius * 0.5, 0.05);
            world.playSound(null, at.x, gy, at.z, BlockSounds.SNOW_BREAK, SoundSource.BLOCKS, 2.0f, 0.5f);
        }
    }

    private static void tie(Clash c) {
        SnowClash.end(c, 3, 3);
        float s = Math.max(c.ballA.getSize(), c.ballB.getSize());
        c.world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), c.center.x, c.center.y, c.center.z, (int)(60.0f * s), (double)s, (double)s, (double)s, 0.4);
        c.world.sendParticles((ParticleOptions)ParticleTypes.EXPLOSION, c.center.x, c.center.y, c.center.z, 1, 0.0, 0.0, 0.0, 0.0);
        c.world.playSound(null, c.center.x, c.center.y, c.center.z, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 2.0f, 0.6f);
        c.ballA.discard();
        c.ballB.discard();
    }

    private static void cancel(Clash c) {
        SnowClash.end(c, 0, 0);
        if (!c.ballA.isRemoved()) {
            c.ballA.discard();
        }
        if (!c.ballB.isRemoved()) {
            c.ballB.discard();
        }
        c.world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), c.center.x, c.center.y, c.center.z, 30, 0.6, 0.6, 0.6, 0.2);
    }

    private static void end(Clash c, int resultA, int resultB) {
        CLASHES.remove(c);
        c.ballA.setClashing(false);
        c.ballB.setClashing(false);
        SnowClash.freezePlayer(c.playerA, false);
        SnowClash.freezePlayer(c.playerB, false);
        SnowClash.clashAnim(c.playerA, false);
        SnowClash.clashAnim(c.playerB, false);
        SnowClash.sendState(c.playerA, false, 0, 0, 0, 0, 0, resultA);
        SnowClash.sendState(c.playerB, false, 0, 0, 0, 0, 0, resultB);
    }

    private static void sync(Clash c) {
        if (c.fake) {
            return;
        }
        int left = (int)Math.max(0L, c.endTick - c.world.getGameTime());
        SnowClash.sendState(c.playerA, true, c.promptA, c.push, c.totalTicks, c.needed, left, 0);
        SnowClash.sendState(c.playerB, true, c.promptB, -c.push, c.totalTicks, c.needed, left, 0);
    }

    private static void sendState(LivingEntity e, boolean active, int prompt, int push, int totalTicks, int needed, int ticksLeft, int result) {
        ServerPlayer p;
        if (!(e instanceof ServerPlayer) || (p = (ServerPlayer)e).isRemoved()) {
            return;
        }
        Platform.send(p, new SnowNetworking.ClashS2C(active, prompt, push, totalTicks, needed, ticksLeft, result));
    }

    private static void clashAnim(LivingEntity e, boolean on) {
        ServerPlayer p;
        if (e instanceof ServerPlayer && !(p = (ServerPlayer)e).isRemoved()) {
            SnowNetworking.sendToSelfAndTracking(p, new SnowNetworking.ClashAnimS2C(p.getId(), on));
        }
    }

    private static void clashBurst(ServerLevel world, Vec3 at, float totalSize) {
        world.sendParticles((ParticleOptions)ColorParticleOption.create((ParticleType)ParticleTypes.FLASH, (int)-1), at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
        world.sendParticles((ParticleOptions)ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), at.x, at.y, at.z, (int)(30.0f + totalSize * 10.0f), 0.4, 0.4, 0.4, 0.5);
        int n = 28 + (int)(totalSize * 4.0f);
        double speed = 0.35 + (double)totalSize * 0.05;
        for (int i = 0; i < n; ++i) {
            double a = (double)i * Math.PI * 2.0 / (double)n;
            double dx = Math.cos(a);
            double dz = Math.sin(a);
            world.sendParticles((ParticleOptions)ParticleTypes.CLOUD, at.x + dx * 0.5, at.y, at.z + dz * 0.5, 0, dx, 0.02, dz, speed);
            world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, at.x + dx * 0.4, at.y, at.z + dz * 0.4, 0, dx, 0.05, dz, speed * 1.4);
        }
    }

    private static void aura(ServerLevel world, LivingEntity p, long time, float strength) {
        double r = 0.8;
        double a = (double)time * 0.45;
        double h = (double)time * 0.08 % 1.0 * (double)p.getBbHeight();
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, p.getX() + Math.cos(a) * r, p.getY() + h, p.getZ() + Math.sin(a) * r, 1, 0.02, 0.02, 0.02, 0.0);
        if (time % 10L == 0L) {
            for (int k = 0; k < 12; ++k) {
                double b = (double)k * Math.PI / 6.0;
                world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, p.getX() + Math.cos(b) * 0.5, p.getY() + 0.1, p.getZ() + Math.sin(b) * 0.5, 0, Math.cos(b), 0.02, Math.sin(b), 0.08 + (double)strength * 0.01);
            }
        }
    }

    private static void freezePlayer(LivingEntity p, boolean on) {
        SnowClash.set(p, (Holder<Attribute>)Attributes.MOVEMENT_SPEED, NO_MOVE, on);
        SnowClash.set(p, (Holder<Attribute>)Attributes.JUMP_STRENGTH, NO_JUMP, on);
        Entity entity = p.getVehicle();
        if (entity instanceof SnowmanEntity) {
            SnowmanEntity s = (SnowmanEntity)entity;
            SnowClash.set((LivingEntity)s, (Holder<Attribute>)Attributes.MOVEMENT_SPEED, NO_MOVE, on);
        }
    }

    private static void set(LivingEntity p, Holder<Attribute> attribute, AttributeModifier mod, boolean on) {
        AttributeInstance inst = p.getAttribute(attribute);
        if (inst == null) {
            return;
        }
        boolean has = inst.hasModifier(mod.id());
        if (on && !has) {
            inst.addTransientModifier(mod);
        } else if (!on && has) {
            inst.removeModifier(mod.id());
        }
    }

    public static enum Mode {
        CLASH,
        PHASE,
        FALL,
        BREAK;

    }

    private static final class Clash {
        ServerLevel world;
        BigSnowballEntity ballA;
        BigSnowballEntity ballB;
        LivingEntity playerA;
        LivingEntity playerB;
        int needed;
        int push;
        int totalTicks;
        int botCooldownA;
        int botCooldownB;
        int promptA;
        int promptB;
        long endTick;
        Vec3 center;
        Vec3 base;
        Vec3 dir;
        float shown;
        boolean fake;
        boolean shatter;
        long startTick;

        private Clash() {
        }
    }

    private static final class Eat {
        ServerLevel world;
        BigSnowballEntity win;
        BigSnowballEntity lose;
        LivingEntity loser;
        float winStart;
        float loseStart;
        float gain;
        Vec3 from;
        Vec3 to;
        int ticks;

        private Eat() {
        }
    }
}

