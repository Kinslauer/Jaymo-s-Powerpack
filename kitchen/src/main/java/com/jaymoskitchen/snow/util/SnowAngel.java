package com.jaymoskitchen.snow.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.network.SnowNetworking;
import com.jaymoskitchen.snow.registry.BlockSounds;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.registry.ModSounds;
import com.jaymoskitchen.snow.registry.SnowAngelBlockEntity;
import com.jaymoskitchen.snow.util.AngelShape;
import com.jaymoskitchen.snow.util.SnowFrost;

public final class SnowAngel {
    public static final int LIE_DOWN_TICKS = 10;
    public static final int FALL_TICKS = 8;
    public static final float LOOK_UP_PITCH = -65.0f;
    private static final double MAX_DRIFT = 0.6;
    private static final int FLAP_COOLDOWN = 2;
    private static final Map<UUID, Integer> LOOKING_UP = new HashMap<UUID, Integer>();
    private static final Map<UUID, Lying> LYING = new HashMap<UUID, Lying>();
    private static final Set<UUID> RELEASE_FIRST = new HashSet<UUID>();

    private SnowAngel() {
    }

    public static void register() {
        Platform.onServerTick(SnowAngel::tick);
        Platform.onStartTracking((tracked, player) -> {
            Lying l = LYING.get(tracked.getUUID());
            if (l == null) {
                return;
            }
            Platform.send(player, new SnowNetworking.AngelS2C(tracked.getId(), true, l.facing.toYRot()));
            Platform.send(player, new SnowNetworking.AngelFlapS2C(tracked.getId(), l.up, l.arms, l.legs));
        });
        Platform.onDisconnect(player -> {
            UUID id = player.getUUID();
            LYING.remove(id);
            LOOKING_UP.remove(id);
            RELEASE_FIRST.remove(id);
        });
    }

    public static boolean isLying(ServerPlayer player) {
        return LYING.containsKey(player.getUUID());
    }

    public static String describe(ServerPlayer player) {
        Lying l = LYING.get(player.getUUID());
        return l == null ? "standing (looking up " + String.valueOf(LOOKING_UP.getOrDefault(player.getUUID(), 0)) + " ticks)" : String.format("lying %d ticks, head to the %s, arms %.0f legs %.0f sweeps %d parts %d", l.ticks, l.facing.getOpposite().getSerializedName(), Float.valueOf(l.arms), Float.valueOf(l.legs), l.sweeps, l.parts.size());
    }

    private static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            UUID id = p.getUUID();
            Lying l = LYING.get(id);
            if (l != null) {
                SnowAngel.tickLying(p, l);
                continue;
            }
            if (!p.isShiftKeyDown()) {
                RELEASE_FIRST.remove(id);
            }
            if (RELEASE_FIRST.contains(id) || !SnowAngel.canLieDown(p)) {
                LOOKING_UP.remove(id);
                continue;
            }
            int t = LOOKING_UP.merge(id, 1, Integer::sum);
            if (t < 10) continue;
            LOOKING_UP.remove(id);
            SnowAngel.lieDown(p);
        }
    }

    private static boolean canLieDown(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator() || p.isPassenger() || !p.onGround() || !p.isShiftKeyDown() || p.isUsingItem()) {
            return false;
        }
        if (p.getXRot() > -65.0f || !p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty()) {
            return false;
        }
        Vec3 v = p.getDeltaMovement();
        if (v.x * v.x + v.z * v.z > 0.003) {
            return false;
        }
        return SnowAngel.isSnowUnder((Level)p.level(), p.blockPosition());
    }

    public static boolean isSnowUnder(Level world, BlockPos feet) {
        BlockState here = world.getBlockState(feet);
        if (here.is(Blocks.SNOW) || ModBlocks.isPressedSnow(here)) {
            return true;
        }
        return here.isAir() && world.getBlockState(feet.below()).is(Blocks.SNOW_BLOCK);
    }

    /** {@code p} lies back into the snow they stand on, however they came to lie down. False if there's none under them. */
    public static boolean begin(ServerPlayer p) {
        if (LYING.containsKey(p.getUUID())) {
            return true;
        }
        if (!p.isAlive() || p.isSpectator() || p.isPassenger() || !p.onGround() || !SnowAngel.isSnowUnder(p.level(), p.blockPosition())) {
            return false;
        }
        SnowAngel.lieDown(p);
        return true;
    }

    private static void lieDown(ServerPlayer p) {
        ServerLevel world = p.level();
        Lying l = new Lying();
        l.world = world;
        l.facing = Direction.fromYRot((double)p.getYRot());
        l.seed = world.getRandom().nextLong() | 1L;
        BlockPos feet = p.blockPosition();
        l.anchor = new Vec3((double)feet.getX() + 0.5, p.getY(), (double)feet.getZ() + 0.5);
        p.teleportTo(l.anchor.x, l.anchor.y, l.anchor.z);
        LYING.put(p.getUUID(), l);
        SnowNetworking.sendToSelfAndTracking(p, new SnowNetworking.AngelS2C(p.getId(), true, l.facing.toYRot()));
        world.playSound(null, l.anchor.x, l.anchor.y, l.anchor.z, SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.3f, 0.6f);
    }

    private static void land(ServerPlayer p, Lying l) {
        l.parts = SnowAngel.press(l.world, BlockPos.containing((Position)l.anchor), l.facing, l.seed, 0.0f, 0.0f, 0, 1.0f);
        Direction head = l.facing.getOpposite();
        Vec3 center = l.anchor.add(0.0, 0.12, 0.0);
        BlockParticleOption snow = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
        for (int i = 0; i < 24; ++i) {
            float py = 4.0f + (float)i * 1.6f;
            float px = 24.0f + (float)(i % 2 == 0 ? -1 : 1) * (py < 13.0f ? 5.0f : (py < 26.0f ? 5.5f : 4.5f));
            Vec3 at = AngelShape.toWorld(center, head, px, Math.min(py, 40.0f));
            l.world.sendParticles((ParticleOptions)snow, at.x, at.y, at.z, 2, 0.05, 0.02, 0.05, 0.12);
        }
        Vec3 chest = AngelShape.toWorld(center, head, 24.0f, 16.0f);
        l.world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, chest.x, chest.y + 0.2, chest.z, 14, 0.5, 0.15, 0.7, 0.03);
        l.world.sendParticles((ParticleOptions)ParticleTypes.POOF, chest.x, chest.y + 0.1, chest.z, 4, 0.4, 0.05, 0.6, 0.01);
        l.world.playSound(null, chest.x, chest.y, chest.z, ModSounds.SNOW_CRUNCH_LOUD, SoundSource.PLAYERS, 1.0f, 0.8f);
        l.world.playSound(null, chest.x, chest.y, chest.z, BlockSounds.SNOW_FALL, SoundSource.PLAYERS, 1.0f, 0.7f);
    }

    private static void tickLying(ServerPlayer p, Lying l) {
        boolean knocked;
        ++l.ticks;
        if (l.ticks == 8) {
            SnowAngel.land(p, l);
        }
        Input in = p.getLastClientInput();
        boolean landed = l.ticks >= 8;
        boolean wantsUp = landed && l.ticks > 11 && (in.forward() || in.backward() || in.jump());
        double dx = p.getX() - l.anchor.x;
        double dz = p.getZ() - l.anchor.z;
        boolean bl = knocked = dx * dx + dz * dz > 0.36 || Math.abs(p.getY() - l.anchor.y) > 1.0;
        if (!p.isAlive() || p.isRemoved() || p.level() != l.world || p.isSpectator() || p.isPassenger() || wantsUp || knocked) {
            SnowAngel.getUp(p, l, wantsUp);
            return;
        }
        boolean press = in.left() && !l.lastLeft || in.right() && !l.lastRight;
        l.lastLeft = in.left();
        l.lastRight = in.right();
        if (landed && press && l.ticks - l.lastFlap >= 2) {
            SnowAngel.flap(p, l);
        }
    }

    private static void flap(ServerPlayer p, Lying l) {
        l.lastFlap = l.ticks;
        l.up = !l.up;
        ++l.sweeps;
        float oldArms = l.arms;
        float oldLegs = l.legs;
        if (l.up) {
            l.arms = Math.min(165.0f, l.arms + Math.max(20.0f, (165.0f - l.arms) * 0.55f));
            l.legs = Math.min(34.0f, l.legs + Math.max(5.0f, (34.0f - l.legs) * 0.55f));
        }
        for (BlockPos pos : l.parts) {
            SnowAngelBlockEntity angel;
            BlockEntity be = l.world.getBlockEntity(pos);
            if (!(be instanceof SnowAngelBlockEntity) || !(angel = (SnowAngelBlockEntity)be).has(l.seed)) continue;
            angel.put(new AngelShape.Angel(l.seed, l.arms, l.legs, l.sweeps, BlockPos.containing((Position)l.anchor).getX(), BlockPos.containing((Position)l.anchor).getZ(), l.facing.getOpposite(), 1.0f));
        }
        SnowNetworking.sendToSelfAndTracking(p, new SnowNetworking.AngelFlapS2C(p.getId(), l.up, l.arms, l.legs));
        Direction head = l.facing.getOpposite();
        Vec3 center = l.anchor.add(0.0, 0.1, 0.0);
        BlockParticleOption snow = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
        float from = l.up ? 0.0f : l.arms;
        float to = l.up ? l.arms : 0.0f;
        for (int side = -1; side <= 1; side += 2) {
            float[] h;
            for (int i = 0; i <= 4; ++i) {
                float a = from + (to - from) * (float)i / 4.0f;
                h = AngelShape.hand(l.seed, side, a);
                Vec3 at = AngelShape.toWorld(center, head, h[0], h[1]);
                l.world.sendParticles((ParticleOptions)snow, at.x, at.y, at.z, 2, 0.06, 0.02, 0.06, 0.1);
            }
            float[] f = AngelShape.foot(l.seed, side, l.up ? l.legs : 0.0f);
            Vec3 foot = AngelShape.toWorld(center, head, f[0], f[1]);
            l.world.sendParticles((ParticleOptions)snow, foot.x, foot.y, foot.z, 3, 0.08, 0.02, 0.08, 0.08);
            h = AngelShape.hand(l.seed, side, to);
            Vec3 hand = AngelShape.toWorld(center, head, h[0], h[1]);
            l.world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, hand.x, hand.y + 0.1, hand.z, 3, 0.1, 0.05, 0.1, 0.02);
        }
        l.world.playSound(null, center.x, center.y, center.z, ModSounds.SNOW_CRUNCH, SoundSource.PLAYERS, 0.6f, (l.up ? 1.15f : 0.95f) + l.world.getRandom().nextFloat() * 0.15f);
        if (!l.full && l.arms >= 164.5f) {
            l.full = true;
            Vec3 chest = AngelShape.toWorld(center, head, 24.0f, 14.0f);
            l.world.playSound(null, chest.x, chest.y, chest.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9f, 1.4f);
            l.world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, chest.x, chest.y + 0.5, chest.z, 24, 1.0, 0.2, 1.0, 0.01);
            l.world.sendParticles((ParticleOptions)ParticleTypes.END_ROD, chest.x, chest.y + 0.3, chest.z, 6, 0.9, 0.1, 0.9, 0.01);
        }
    }

    private static void getUp(ServerPlayer p, Lying l, boolean onPurpose) {
        LYING.remove(p.getUUID());
        if (p.isShiftKeyDown() || onPurpose) {
            RELEASE_FIRST.add(p.getUUID());
        }
        SnowNetworking.sendToSelfAndTracking(p, new SnowNetworking.AngelS2C(p.getId(), false, l.facing.toYRot()));
        if (l.ticks >= 8 && p.level() == l.world) {
            Vec3 c = l.anchor;
            l.world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), c.x, c.y + 0.1, c.z, 10, 0.3, 0.05, 0.3, 0.05);
            l.world.playSound(null, c.x, c.y, c.z, BlockSounds.SNOW_STEP, SoundSource.PLAYERS, 1.0f, 0.9f);
        }
    }

    public static List<BlockPos> press(ServerLevel world, BlockPos feet, Direction facing, long seed, float arms, float legs, int sweeps, float size) {
        Direction head = facing.getOpposite();
        AngelShape.Angel angel = new AngelShape.Angel(seed, arms, legs, sweeps, feet.getX(), feet.getZ(), head, size);
        ArrayList<BlockPos> placed = new ArrayList<BlockPos>();
        for (int dx = -1; dx <= 1; ++dx) {
            for (int dz = -1; dz <= 1; ++dz) {
                BlockEntity blockEntity;
                BlockPos at = SnowAngel.snowSpot(world, feet.offset(dx, 0, dz));
                if (at == null || SnowFrost.isTrapBlock(world, at)) continue;
                if (!world.getBlockState(at).is(ModBlocks.SNOW_ANGEL)) {
                    BlockState block = ModBlocks.SNOW_ANGEL.defaultBlockState();
                    if (!block.canSurvive((LevelReader)world, at)) continue;
                    world.setBlockAndUpdate(at, block);
                }
                if (!((blockEntity = world.getBlockEntity(at)) instanceof SnowAngelBlockEntity)) continue;
                SnowAngelBlockEntity be = (SnowAngelBlockEntity)blockEntity;
                be.put(angel);
                placed.add(at.immutable());
            }
        }
        return placed;
    }

    private static @Nullable BlockPos snowSpot(ServerLevel world, BlockPos at) {
        for (BlockPos p : new BlockPos[]{at, at.below(), at.above()}) {
            BlockState s = world.getBlockState(p);
            if (s.is(Blocks.SNOW) || ModBlocks.isPressedSnow(s)) {
                return p;
            }
            if (!s.isAir() && (!s.canBeReplaced() || !s.getFluidState().isEmpty()) || !world.getBlockState(p.below()).is(Blocks.SNOW_BLOCK)) continue;
            return p;
        }
        return null;
    }

    private static final class Lying {
        ServerLevel world;
        Vec3 anchor;
        Direction facing;
        int ticks;
        long seed;
        float arms;
        float legs;
        int sweeps;
        boolean up;
        boolean lastLeft;
        boolean lastRight;
        boolean full;
        int lastFlap = -100;
        List<BlockPos> parts = List.of();

        private Lying() {
        }
    }
}

