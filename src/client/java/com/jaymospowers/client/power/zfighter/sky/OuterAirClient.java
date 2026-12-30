package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.zfighter.outer.OuterAir;
import com.jaymospowers.power.zfighter.outer.OuterKind;
import com.jaymospowers.power.zfighter.outer.OuterWorld;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import com.jaymospowers.power.zfighter.outer.OuterWeather;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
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
		ClientPlayNetworking.registerGlobalReceiver(OuterWeather.Called.TYPE, (payload, ctx) -> OuterWeather.calledUp(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> OuterWeather.calledUp(null));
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
			if (want > 0.01F) {
				rgb = HighSkyClient.mix(world.colours()[2], 0x000000, 0.72F);
				sight = DARK;
			}
			giant(level, eye, want);
		}
		OuterWeather.Now now = OuterWeather.at(minecraft.player);
		OuterWeather.Spell spell = now.spell();
		// (its own rain and snow, not home's)
		level.setRainLevel(spell.falls * now.strength());
		if (want < 0.01F && spell.sight > 0.0F && (thick < 0.35F || rgb == spell.rgb)) {
			// (thin, it's far off; thick, it's all there is. Under a roof there's less of it)
			want = now.strength() * (level.canSeeSky(BlockPos.containing(eye)) ? 1.0F : 0.45F);
			rgb = spell.rgb;
			sight = spell.sight;
		}
		if (now.strength() > 0.05F && !minecraft.player.isSpectator()) {
			weather(minecraft, level, eye, now);
		}
		thick += Mth.clamp(want - thick, -EASE, EASE);
	}

	/** What's in the air, and the shove of it. */
	private static void weather(Minecraft minecraft, ClientLevel level, Vec3 eye, OuterWeather.Now now) {
		RandomSource random = level.getRandom();
		OuterWeather.Spell spell = now.spell();
		double wx = Math.cos(now.way()), wz = Math.sin(now.way()), blows = spell.shove * 26.0;
		int many = Math.round((LowEndMode.on() ? 3 : 12) * now.strength());
		for (int i = 0; i < many; i++) {
			Vec3 at = eye.add((random.nextDouble() - 0.5) * 30.0 - wx * blows * 6.0, (random.nextDouble() - 0.35) * 14.0, (random.nextDouble() - 0.5) * 30.0 - wz * blows * 6.0);
			ParticleOptions of = switch (spell) {
				case DUST -> random.nextInt(4) == 0 ? ParticleTypes.CLOUD : new DustParticleOptions(OuterWorld.of(minecraft.player).kind.high, 1.4F);
				case BLIZZARD -> ParticleTypes.SNOWFLAKE;
				case WIND, LIGHTNING -> i > 1 ? null : ParticleTypes.CLOUD;
				case SPORES -> random.nextBoolean() ? ParticleTypes.SPORE_BLOSSOM_AIR : ParticleTypes.WARPED_SPORE;
				case ASH -> random.nextInt(14) == 0 ? ParticleTypes.LAVA : random.nextBoolean() ? ParticleTypes.ASH : ParticleTypes.WHITE_ASH;
				case PETALS -> i % 3 != 0 ? null : ParticleTypes.CHERRY_LEAVES;
				case HEAT -> i > 0 ? null : ParticleTypes.WHITE_ASH;
				default -> null;
			};
			if (of != null && level.canSeeSky(BlockPos.containing(at))) {
				level.addParticle(of, at.x, at.y, at.z, wx * blows, spell == OuterWeather.Spell.HEAT ? 0.05 : -0.02, wz * blows);
			}
		}
		// (your own game moves you, so the shove is given here: not ducking, aboard, flying or under a roof)
		if (spell.shove > 0.0F && !minecraft.player.isShiftKeyDown() && !minecraft.player.isPassenger() && !minecraft.player.getAbilities().flying && OuterWeather.open(minecraft.player)) {
			double gusts = spell.shove * now.strength() * (0.55 + 0.45 * Math.sin(level.getGameTime() * 0.05) * Math.sin(level.getGameTime() * 0.013 + 1.0));
			minecraft.player.push(wx * gusts, 0.0, wz * gusts);
		}
		if (spell.shove > 0.01F && level.getGameTime() % 200 == 0) {
			minecraft.player.playSound(SoundEvents.ELYTRA_FLYING, 0.12F * now.strength(), 0.7F + random.nextFloat() * 0.3F);
		}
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
