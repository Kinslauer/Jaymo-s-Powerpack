package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.zfighter.outer.OuterAir;
import com.jaymospowers.power.zfighter.outer.OuterKind;
import com.jaymospowers.power.zfighter.outer.OuterWorld;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** The air of the {@link OuterWorld}s as you see it: how it closes in down in the dark of a giant, what drifts in it, and the columns of it going back up. */
@Environment(EnvType.CLIENT)
public final class OuterAirClient {
	/** How far you see in the dark of a giant, and how fast the air closes in (a share a tick). */
	private static final float DARK = 34.0F, EASE = 0.04F;
	/** How near a column of rising air must be to be drawn (blocks). */
	private static final double DRAWN = 70.0;

	/** How closed in it is now (0 to 1), and the fog's own colour and reach when it is. */
	private static float thick, sight = DARK;
	private static int rgb;

	private OuterAirClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(OuterAirClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.player == null || !OuterWorld.on(level)) {
			thick = 0.0F;
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		OuterWorld world = OuterWorld.of(minecraft.player);
		float want = 0.0F;
		if (world.kind == OuterKind.GIANT) {
			want = (float) OuterAir.deep(eye.y);
			rgb = HighSkyClient.mix(world.colours()[2], 0x000000, 0.72F);
			sight = DARK;
			giant(level, eye, want);
		}
		thick += Mth.clamp(want - thick, -EASE, EASE);
	}

	private static void giant(ClientLevel level, Vec3 eye, float deep) {
		RandomSource random = level.getRandom();
		int many = LowEndMode.on() ? 1 : 4;
		if (deep > 0.5F) {
			// (glints of what's coming down)
			for (int i = 0; i < many; i++) {
				level.addParticle(random.nextInt(9) == 0 ? ParticleTypes.END_ROD : ParticleTypes.WHITE_ASH, eye.x + (random.nextDouble() - 0.5) * 34.0, eye.y + random.nextDouble() * 14.0,
					eye.z + (random.nextDouble() - 0.5) * 34.0, 0.0, -0.35, 0.0);
			}
		}
		double[] rise = OuterAir.rise(eye.x, eye.z);
		if (eye.y < OuterAir.THICK + 30 && Math.hypot(eye.x - rise[0], eye.z - rise[1]) < DRAWN) {
			for (int i = 0; i < many * 2; i++) {
				double turn = random.nextDouble() * Math.PI * 2.0, off = 0.6 + random.nextDouble() * 2.8;
				level.addAlwaysVisibleParticle(random.nextInt(3) == 0 ? ParticleTypes.CLOUD : ParticleTypes.CAMPFIRE_COSY_SMOKE, rise[0] + Math.cos(turn) * off, eye.y - 14.0 + random.nextDouble() * 26.0,
					rise[1] + Math.sin(turn) * off, -Math.sin(turn) * 0.04, 0.28 + random.nextDouble() * 0.2, Math.cos(turn) * 0.04);
			}
		}
	}

	/** This frame's fog, closed in as the air is. */
	public static void fog(FogData fog) {
		if (thick <= 0.001F) {
			return;
		}
		float t = thick * thick * (3.0F - 2.0F * thick);
		fog.environmentalStart = Mth.lerp(t, fog.environmentalStart, 0.0F);
		fog.environmentalEnd = Mth.lerp(t, fog.environmentalEnd, Math.min(fog.environmentalEnd, sight));
		fog.skyEnd = Mth.lerp(t, fog.skyEnd, Math.min(fog.skyEnd, sight));
		fog.cloudEnd = Mth.lerp(t, fog.cloudEnd, Math.min(fog.cloudEnd, sight));
		fog.color.set(Mth.lerp(t, fog.color.x(), (rgb >> 16 & 0xFF) / 255.0F), Mth.lerp(t, fog.color.y(), (rgb >> 8 & 0xFF) / 255.0F), Mth.lerp(t, fog.color.z(), (rgb & 0xFF) / 255.0F), fog.color.w());
	}
}
