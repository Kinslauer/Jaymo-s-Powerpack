package com.jaymoskitchen.client.snow;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.client.snow.frost.FrostClient;
import com.jaymoskitchen.snow.util.SnowStorm;

public final class StormClient {
    private static float strength;
    private static float outside;
    private static WindSound sound;

    private StormClient() {
    }

    public static float fog() {
        return strength * (0.45f + 0.55f * outside);
    }

    public static void reset() {
        strength = 0.0f;
        outside = 0.0f;
        sound = null;
    }

    public static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        ClientLevel world = client.level;
        if (player == null || world == null) {
            StormClient.reset();
            return;
        }
        if (client.isPaused()) {
            return;
        }
        boolean storm = SnowStorm.isStormAt((Level)world, player.blockPosition());
        strength = Compat.clamp(strength + (storm ? 0.02f : -0.02f), 0.0f, 1.0f);
        boolean open = world.canSeeSky(BlockPos.containing((double)player.getX(), (double)player.getEyeY(), (double)player.getZ()));
        outside = Compat.clamp(outside + (open ? 0.05f : -0.05f), 0.0f, 1.0f);
        if (strength <= 0.0f) {
            return;
        }
        Vec3 wind = SnowStorm.wind((Level)world);
        if (storm && !player.isSpectator() && !player.getAbilities().flying && !player.isPassenger() && !FrostClient.get(player.getId()).trapped() && SnowStorm.exposed((Level)world, (Entity)player)) {
            SnowStorm.push((Entity)player, wind, strength);
        }
        Vec3 dir = wind.normalize();
        double speed = 0.5 + wind.length() * 12.0;
        int flakes = (int)(strength * 18.0f);
        for (int i = 0; i < flakes; ++i) {
            double z;
            double y;
            double x = player.getX() + (world.getRandom().nextDouble() - 0.5) * 24.0 - dir.x * 6.0;
            if (!world.canSeeSky(BlockPos.containing((double)x, (double)(y = player.getY() + world.getRandom().nextDouble() * 7.0 - 1.0), (double)(z = player.getZ() + (world.getRandom().nextDouble() - 0.5) * 24.0 - dir.z * 6.0)))) continue;
            world.addParticle((ParticleOptions)ParticleTypes.SNOWFLAKE, x, y, z, dir.x * speed, -0.05, dir.z * speed);
        }
        if (sound == null || sound.isStopped()) {
            sound = new WindSound();
            client.getSoundManager().play((SoundInstance)sound);
        }
    }

    private static final class WindSound
    extends AbstractTickableSoundInstance {
        WindSound() {
            super(SoundEvents.ELYTRA_FLYING, SoundSource.WEATHER, SoundInstance.createUnseededRandom());
            this.looping = true;
            this.delay = 0;
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.volume = 0.05f;
            this.pitch = 0.7f;
        }

        public void tick() {
            Minecraft client = Minecraft.getInstance();
            if (client.level == null || strength <= 0.0f) {
                this.stop();
                return;
            }
            float gust = (float)(SnowStorm.wind((Level)client.level).length() / 0.07);
            float want = strength * (0.25f + 0.75f * gust) * (0.3f + 0.7f * outside);
            this.volume = Math.max(0.01f, this.volume + (want - this.volume) * 0.1f);
            this.pitch = 0.6f + 0.4f * gust;
        }
    }
}

