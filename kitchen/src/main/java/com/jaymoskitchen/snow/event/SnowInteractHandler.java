package com.jaymoskitchen.snow.event;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.Platform;
import com.jaymoskitchen.snow.SnowCold;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.network.SnowNetworking;
import com.jaymoskitchen.snow.registry.BlockSounds;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.util.SnowFrost;

public class SnowInteractHandler {
    public static final int TICKS_PER_LAYER = 6;
    public static final int BIG_LAYERS = 4;
    public static final int HOLD_TICKS_FOR_BIG = 24;
    private static final float[] SIZE_FOR_LAYERS = new float[]{0.35f, 0.55f, 0.75f, 1.0f};
    private static final int ANIM_AFTER_TICKS = 3;
    public static Consumer<BlockPos> clientFormHook = pos -> {};
    private static final Map<UUID, Forming> FORMING = new HashMap<UUID, Forming>();

    public static boolean isSnow(BlockState state) {
        return state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK);
    }

    public static void register() {
        Platform.onUseBlock((player, world, hand, hit) -> {
            if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.isShiftKeyDown()) {
                return InteractionResult.PASS;
            }
            BigSnowballEntity rolling = BigSnowballEntity.findPushedBy(world, player);
            if (rolling != null) {
                if (!world.isClientSide()) {
                    rolling.keepPushing(player);
                }
                return InteractionResult.CONSUME;
            }
            if (!player.getMainHandItem().isEmpty() || !SnowInteractHandler.isSnow(world.getBlockState(hit.getBlockPos()))) {
                return InteractionResult.PASS;
            }
            if (world.isClientSide()) {
                clientFormHook.accept(hit.getBlockPos().immutable());
            }
            return InteractionResult.CONSUME;
        });
        Platform.onServerTick(SnowInteractHandler::tick);
    }

    public static void startForming(ServerLevel world, ServerPlayer player, BlockPos pos) {
        SnowInteractHandler.stopForming(player);
        if (!SnowInteractHandler.isSnow(world.getBlockState(pos)) || !player.getMainHandItem().isEmpty()) {
            return;
        }
        if (player.distanceToSqr(Vec3.atCenterOf((Vec3i)pos)) > 49.0) {
            return;
        }
        Forming f = new Forming();
        f.world = world;
        f.pos = pos.immutable();
        f.ball = new BigSnowballEntity((Level)world, (double)pos.getX() + 0.5, SnowInteractHandler.snowTop(world, pos), (double)pos.getZ() + 0.5);
        f.ball.setSize(SIZE_FOR_LAYERS[0]);
        f.ball.setState(1);
        world.addFreshEntity((Entity)f.ball);
        FORMING.put(player.getUUID(), f);
        world.playSound(null, pos, BlockSounds.SNOW_HIT, SoundSource.PLAYERS, 0.7f, 1.4f);
    }

    public static void stopForming(ServerPlayer player) {
        Forming f = FORMING.remove(player.getUUID());
        if (f != null) {
            SnowInteractHandler.finish(f, player);
        }
    }

    private static void tick(MinecraftServer server) {
        if (FORMING.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, Forming> entry : new ArrayList<Map.Entry<UUID, Forming>>(FORMING.entrySet())) {
            boolean ok;
            Forming f = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            boolean bl = ok = player != null && player.isAlive() && player.isShiftKeyDown() && player.level() == f.world && player.getMainHandItem().isEmpty() && !f.ball.isRemoved() && player.distanceToSqr(Vec3.atCenterOf((Vec3i)f.pos)) <= 49.0 && SnowInteractHandler.scoopFrom(f.world, f.pos) != null;
            if (!ok) {
                FORMING.remove(entry.getKey());
                SnowInteractHandler.finish(f, player);
                continue;
            }
            ++f.ticks;
            if (f.ticks == 3 || f.animating && f.ticks % 10 == 0) {
                f.animating = true;
                SnowNetworking.sendToSelfAndTracking(player, new SnowNetworking.ScoopAnimS2C(player.getId(), true));
            }
            float progress = Math.min(1.0f, (float)f.ticks / 24.0f);
            if (f.ticks % 2 == 0) {
                double a = f.world.getRandom().nextDouble() * Math.PI * 2.0;
                f.world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, (double)f.pos.getX() + 0.5 + Math.cos(a) * 0.5, f.ball.getY() + 0.1, (double)f.pos.getZ() + 0.5 + Math.sin(a) * 0.5, 0, -Math.cos(a) * 0.5, 0.25 + (double)progress * 0.5, -Math.sin(a) * 0.5, 0.1);
            }
            if (f.ticks % 6 != 0) continue;
            if (!SnowInteractHandler.takeLayer(f.world, f.pos)) {
                FORMING.remove(entry.getKey());
                SnowInteractHandler.finish(f, player);
                continue;
            }
            ++f.layers;
            SnowCold.scooped(player);
            f.ball.setSize(SIZE_FOR_LAYERS[Math.min(f.layers, 4) - 1]);
            f.ball.setPos((double)f.pos.getX() + 0.5, SnowInteractHandler.snowTop(f.world, f.pos), (double)f.pos.getZ() + 0.5);
            f.world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), (double)f.pos.getX() + 0.5, f.ball.getY() + 0.1, (double)f.pos.getZ() + 0.5, 10, 0.3, 0.05, 0.3, 0.05);
            f.world.playSound(null, f.pos, BlockSounds.SNOW_BREAK, SoundSource.PLAYERS, 0.6f, 0.9f + (float)f.layers * 0.15f);
            f.world.playSound(null, f.pos, BlockSounds.POWDER_SNOW_STEP, SoundSource.PLAYERS, 0.8f, 0.8f + (float)f.layers * 0.15f);
            if (f.layers < 4) continue;
            FORMING.remove(entry.getKey());
            SnowInteractHandler.finish(f, player);
        }
    }

    private static void finish(Forming f, ServerPlayer player) {
        if (f.animating && player != null) {
            SnowNetworking.sendToSelfAndTracking(player, new SnowNetworking.ScoopAnimS2C(player.getId(), false));
        }
        if (f.ball.isRemoved()) {
            return;
        }
        if (f.layers == 0 && SnowInteractHandler.takeLayer(f.world, f.pos)) {
            f.layers = 1;
            if (player != null) {
                SnowCold.scooped(player);
            }
        }
        if (f.layers == 0) {
            f.ball.discard();
            return;
        }
        boolean big = f.layers >= 4;
        float size = SIZE_FOR_LAYERS[Math.min(f.layers, 4) - 1];
        ServerLevel world = f.world;
        double spread = f.layers == 1 ? 0.3 : 0.0;
        double x = (double)f.pos.getX() + 0.5 + (world.getRandom().nextDouble() - 0.5) * spread * 2.0;
        double z = (double)f.pos.getZ() + 0.5 + (world.getRandom().nextDouble() - 0.5) * spread * 2.0;
        double y = SnowInteractHandler.snowTop(world, f.pos);
        f.ball.setSize(size);
        f.ball.setPos(x, y, z);
        f.ball.setState(0);
        if (f.layers == 1) {
            f.ball.setDeltaMovement((world.getRandom().nextDouble() - 0.5) * 0.1, 0.2, (world.getRandom().nextDouble() - 0.5) * 0.1);
        }
        f.ball.needsSync = true;
        world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), x, y + 0.25, z, (int)(18.0f * (1.0f + size * 2.0f)), 0.25 * (double)size * 2.0, 0.15, 0.25 * (double)size * 2.0, 0.15);
        world.sendParticles((ParticleOptions)ParticleTypes.SNOWFLAKE, x, y + 0.3, z, (int)(12.0f + size * 28.0f), 0.35 * (double)size * 2.0, 0.3, 0.35 * (double)size * 2.0, 0.04);
        world.sendParticles(Compat.snowballCrumbs(), x, y + 0.3, z, big ? 20 : 8, 0.2, 0.2, 0.2, 0.1);
        world.playSound(null, f.pos, BlockSounds.SNOW_PLACE, SoundSource.PLAYERS, 1.0f, big ? 0.7f : 1.3f);
        world.playSound(null, f.pos, BlockSounds.POWDER_SNOW_STEP, SoundSource.PLAYERS, 0.8f, big ? 0.8f : 1.5f);
    }

    private static BlockPos scoopFrom(ServerLevel world, BlockPos pos) {
        if (SnowInteractHandler.isSnow(world.getBlockState(pos))) {
            return pos;
        }
        BlockPos best = null;
        int bestLayers = 0;
        for (int dy : new int[]{0, 1, -1}) {
            for (int dx = -1; dx <= 1; ++dx) {
                for (int dz = -1; dz <= 1; ++dz) {
                    if (dx == 0 && dz == 0) continue;
                    BlockPos p = pos.offset(dx, dy, dz);
                    BlockState s = world.getBlockState(p);
                    int layers = s.is(Blocks.SNOW_BLOCK) ? 8 : (s.is(Blocks.SNOW) ? s.getValue(SnowLayerBlock.LAYERS) : 0);
                    if (layers <= bestLayers || SnowFrost.isTrapBlock(world, p)) continue;
                    best = p;
                    bestLayers = layers;
                }
            }
            if (best == null) continue;
            return best;
        }
        return null;
    }

    private static boolean takeLayer(ServerLevel world, BlockPos clicked) {
        BlockState state;
        BlockPos pos = SnowInteractHandler.scoopFrom(world, clicked);
        if (pos == null) {
            return false;
        }
        if (!pos.equals(clicked)) {
            world.sendParticles((ParticleOptions)new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), (double)pos.getX() + 0.5, (double)pos.getY() + 0.15, (double)pos.getZ() + 0.5, 6, 0.25, 0.05, 0.25, 0.04);
        }
        if ((state = world.getBlockState(pos)).is(Blocks.SNOW_BLOCK)) {
            world.setBlockAndUpdate(pos, (BlockState)Blocks.SNOW.defaultBlockState().setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(7)));
            return true;
        }
        if (!state.is(Blocks.SNOW)) {
            return false;
        }
        int layers = (Integer)state.getValue((Property)SnowLayerBlock.LAYERS);
        if (layers > 1) {
            world.setBlockAndUpdate(pos, (BlockState)state.setValue((Property)SnowLayerBlock.LAYERS, (Comparable)Integer.valueOf(layers - 1)));
        } else if (world.getBlockState(pos.below()).isFaceSturdy((BlockGetter)world, pos.below(), Direction.UP)) {
            world.setBlockAndUpdate(pos, ModBlocks.SNOW_TRACK.at(pos));
        } else {
            world.removeBlock(pos, false);
        }
        return true;
    }

    private static double snowTop(ServerLevel world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (state.is(Blocks.SNOW_BLOCK)) {
            return (double)pos.getY() + 1.0;
        }
        if (state.is(Blocks.SNOW)) {
            return (double)pos.getY() + (double)((Integer)state.getValue((Property)SnowLayerBlock.LAYERS)).intValue() * 0.125;
        }
        return pos.getY();
    }

    private static final class Forming {
        ServerLevel world;
        BlockPos pos;
        BigSnowballEntity ball;
        int ticks;
        int layers;
        boolean animating;

        private Forming() {
        }
    }
}

