package com.jaymoskingdoms.client.disasters;

import com.jaymoskingdoms.disasters.Storms;
import com.jaymoskingdoms.sailing.Winds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Powder kicked up off snowy ground, on this side only (after Hoarfrost by Pocky, MIT; our own code): running feet throw
 * it up behind them, and gusts lift streams of it off open snow and carry them along the wind ({@link Winds}). Blasts throw
 * theirs from the server ({@code SnowGround.blast}).
 */
public final class SnowPowderClient {
	/** Running: the least speed (blocks a tick) that kicks powder, and how far from the camera (blocks) anyone does. */
	static final double RUN_SPEED = 0.2, RUN_SEEN = 32.0;
	/** Gusts: from this much wind (after shelter) powder lifts; this many streams a tick at a gale, this far round the camera. */
	static final float LIFT_FROM = 0.85F, LIFT_FULL = 1.3F;
	static final int STREAMS = 4;
	static final double LIFT_RANGE = 14.0;

	private SnowPowderClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(SnowPowderClient::tick);
	}

	static boolean snowy(BlockState state) {
		return state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused() || CalamitiesClient.sprites == null) {
			return;
		}
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		RandomSource random = level.getRandom();
		for (Player p : level.players()) {
			if (p.onGround() && p.position().closerThan(eye, RUN_SEEN)) {
				run(minecraft, level, p, random);
			}
		}
		if (level.dimension() == Level.OVERWORLD) {
			lift(minecraft, level, eye, random);
		}
	}

	/** Running feet on snow kick a little powder up behind them. */
	private static void run(Minecraft minecraft, ClientLevel level, Player p, RandomSource random) {
		Vec3 move = p.getDeltaMovement();
		double speed = move.horizontalDistance();
		if (speed < RUN_SPEED || p.isShiftKeyDown()) {
			return;
		}
		BlockPos feet = p.blockPosition();
		if (!snowy(level.getBlockState(feet)) && !snowy(level.getBlockState(feet.below()))) {
			return;
		}
		int n = 1 + random.nextInt(2);
		for (int i = 0; i < n; i++) {
			minecraft.particleEngine.add(new GustParticle(level, p.getX() + (random.nextDouble() - 0.5) * 0.5, p.getY() + 0.1, p.getZ() + (random.nextDouble() - 0.5) * 0.5,
				-move.x * 0.3 + (random.nextDouble() - 0.5) * 0.05, 0.06 + random.nextDouble() * 0.06, -move.z * 0.3 + (random.nextDouble() - 0.5) * 0.05,
				CalamitiesClient.sprites.get(random), GustParticle.SNOW, 0.05F + random.nextFloat() * 0.05F, 18 + random.nextInt(10), 0.96F, 0.97F, 1.0F, 0.75F));
		}
	}

	/** A gust lifts streams of powder off open snow round the camera. */
	private static void lift(Minecraft minecraft, ClientLevel level, Vec3 eye, RandomSource random) {
		float wind = Winds.clientStrength(level, eye.x, eye.z) * Math.min(1.0F, Winds.shelter(level, eye.x, eye.y, eye.z));
		float blow = Mth.clamp((wind - LIFT_FROM) / (LIFT_FULL - LIFT_FROM), 0.0F, 1.0F);
		if (blow <= 0.0F) {
			return;
		}
		int n = Math.round(STREAMS * blow + random.nextFloat() - 0.5F);
		double drive = 0.3 + Storms.clientWindSpeed * 4.0;
		double wx = Math.cos(Storms.clientWindAngle) * drive, wz = Math.sin(Storms.clientWindAngle) * drive;
		for (int i = 0; i < n; i++) {
			int x = Mth.floor(eye.x + (random.nextDouble() - 0.5) * 2.0 * LIFT_RANGE - wx * 8.0), z = Mth.floor(eye.z + (random.nextDouble() - 0.5) * 2.0 * LIFT_RANGE - wz * 8.0);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			BlockPos top = new BlockPos(x, y, z);
			if (Math.abs(y - eye.y) > 10.0 || !snowy(level.getBlockState(top)) && !snowy(level.getBlockState(top.below()))) {
				continue;
			}
			// a short run of specks one behind another reads as a stream
			for (int k = 0; k < 3; k++) {
				minecraft.particleEngine.add(new GustParticle(level, x + random.nextDouble() - wx * k * 0.6, y + 0.1 + random.nextDouble() * 0.5,
					z + random.nextDouble() - wz * k * 0.6, wx, 0.02 + random.nextDouble() * 0.03, wz, CalamitiesClient.sprites.get(random), GustParticle.SNOW,
					0.04F + random.nextFloat() * 0.05F, 24 + random.nextInt(14), 0.96F, 0.97F, 1.0F, 0.7F));
			}
		}
	}
}
