package com.jaymoskitchen.client.snow;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.registry.ModSounds;

public final class SnowSteps {
    private static final double STRIDE = 0.65;
    private static final double RANGE = 32.0;
    private static final Map<LivingEntity, Vec3> LAST = new WeakHashMap<LivingEntity, Vec3>();

    private SnowSteps() {
    }

    public static void clear() {
        LAST.clear();
    }

    public static void tick(Minecraft client) {
        ClientLevel world = client.level;
        if (world == null || client.player == null || client.isPaused()) {
            return;
        }
        for (LivingEntity e2 : world.getEntitiesOfClass(LivingEntity.class, client.player.getBoundingBox().inflate(32.0), e -> e.isAlive() && !e.isSpectator() && e.onGround())) {
            Vec3 pos = e2.position();
            Vec3 last = LAST.get(e2);
            if (last == null || last.distanceToSqr(pos) > 16.0) {
                LAST.put(e2, pos);
                continue;
            }
            if (pos.subtract(last).horizontalDistance() < 0.65) continue;
            LAST.put(e2, pos);
            if (!SnowSteps.onSnow(world, pos)) continue;
            float volume = e2.isShiftKeyDown() ? 0.12f : 0.35f;
            float pitch = Compat.clamp(1.15f - e2.getBbWidth() * 0.3f, 0.7f, 1.2f) + world.getRandom().nextFloat() * 0.15f;
            world.playLocalSound(pos.x, pos.y, pos.z, ModSounds.SNOW_CRUNCH, SoundSource.NEUTRAL, volume, pitch, false);
        }
    }

    private static boolean onSnow(ClientLevel world, Vec3 pos) {
        BlockPos here = BlockPos.containing((double)pos.x, (double)(pos.y + 0.01), (double)pos.z);
        BlockState at = world.getBlockState(here);
        if (at.is(Blocks.SNOW) || ModBlocks.isPressedSnow(at)) {
            return true;
        }
        BlockState below = world.getBlockState(here.below());
        return below.is(Blocks.SNOW_BLOCK) || below.is(Blocks.POWDER_SNOW);
    }
}

