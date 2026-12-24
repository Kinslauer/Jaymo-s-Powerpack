package com.jaymoskitchen.client.snow;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.client.snow.ClientCompat;
import com.jaymoskitchen.client.snow.FlashbackCompat;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.entity.SnowmanEntity;

public final class SnowmanRideClient {
    private static float fovNow = 1.0f;
    private static long lastFrame = System.nanoTime();

    private SnowmanRideClient() {
    }

    public static float fovMultiplier() {
        Entity entity;
        Minecraft client = Minecraft.getInstance();
        float goal = 1.0f;
        if (client.player != null && (entity = client.player.getVehicle()) instanceof SnowmanEntity) {
            SnowmanEntity s = (SnowmanEntity)entity;
            goal = 1.0f + Compat.clamp(s.getBbHeight() * 0.04f, 0.15f, 0.35f);
        }
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (float)(now - lastFrame) / 1.0E9f);
        lastFrame = now;
        fovNow += (goal - fovNow) * Math.min(1.0f, dt * 4.0f);
        return fovNow;
    }

    public static void tick(Minecraft client) {
        SnowmanEntity snowman;
        LocalPlayer player = client.player;
        if (player == null || client.level == null || ClientCompat.hudHidden(client) || FlashbackCompat.inReplay()) {
            return;
        }
        Entity entity = player.getVehicle();
        if (!(entity instanceof SnowmanEntity) || !(snowman = (SnowmanEntity)entity).canBeRidden()) {
            return;
        }
        boolean charging = snowman.getChargeSize() > 0.0f;
        float size = snowman.nextThrowSize();
        Vec3 target = snowman.riderTarget((Player)player);
        Vec3 pos = BigSnowballEntity.lobStart((LivingEntity)snowman, target, size);
        Vec3 vel = BigSnowballEntity.lobVelocity(pos, target);
        DustParticleOptions dot = new DustParticleOptions(charging ? 0xFFFFFF : 7330047, charging ? 1.8f : 1.4f);
        Vec3 landing = null;
        int every = 1;
        int phase = (int)(client.level.getGameTime() % (long)every);
        for (int t = 0; t < 120; ++t) {
            Vec3 next = pos.add(vel = vel.add(0.0, -0.03, 0.0));
            BlockHitResult hit = client.level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, (Entity)player));
            if (hit.getType() != HitResult.Type.MISS) {
                landing = hit.getLocation();
                break;
            }
            pos = next;
            vel = vel.scale(0.99);
            if (t % every != phase || t <= 0) continue;
            client.level.addParticle((ParticleOptions)dot, pos.x, pos.y, pos.z, 0.0, 0.0, 0.0);
        }
        if (landing == null) {
            return;
        }
        float r = Math.max(0.5f, size / 2.0f);
        int n = Math.max(10, (int)(r * 10.0f));
        for (int i = 0; i < n; ++i) {
            double a = ((double)i + (double)(client.level.getGameTime() % 20L) / 20.0) * 6.2831854820251465 / (double)n;
            client.level.addParticle((ParticleOptions)dot, landing.x + Math.cos(a) * (double)r, landing.y + 0.1, landing.z + Math.sin(a) * (double)r, 0.0, 0.0, 0.0);
        }
        client.level.addParticle((ParticleOptions)new DustParticleOptions(charging ? 0xFFFFFF : 7330047, 2.5f), landing.x, landing.y + 0.15, landing.z, 0.0, 0.0, 0.0);
    }
}

