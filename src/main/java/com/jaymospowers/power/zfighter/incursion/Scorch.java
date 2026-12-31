package com.jaymospowers.power.zfighter.incursion;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The last ten seconds before two worlds touch (Andy's Pangaea picks, 2026-12-31: "anyone outside gets burned"). The skies meet first, and the heat of
 * it comes down on whoever is out under them: grass and trees near players catch fire a few at a time, and anyone in the open burns. A roof keeps it
 * off, a tree's leaves do for as long as they last, and so does water. What's seen of it, the line of white fire across the sky, is each client's own
 * ({@code SkySeam}).
 */
final class Scorch {
	// ---- tuning ----
	/** How long before they touch it begins (ticks). */
	static final int LASTS = 200;
	/** Held off at the last by somebody (the Farwatch can), it burns no longer than this altogether (ticks). */
	private static final int MOST = 300;
	/** How often it burns whoever's out (ticks), how hard, and for how long they're alight (seconds). */
	private static final int BURNS_EVERY = 20;
	private static final float BURN = 2.0F, ALIGHT = 2.0F;
	/** How many places near each player it tries to light a tick, and how far round them (blocks). */
	private static final int LIGHTS = 2, REACH = 40;
	/** Others this near a player burn too (blocks). */
	private static final double ROUND = 32.0;

	/** The worlds it's coming down on, and for how long it has (ticks). */
	private static final Map<Integer, Integer> BURNT = new HashMap<>();

	private Scorch() {
	}

	static void forget() {
		BURNT.clear();
	}

	/** Whether the skies of {@code state} and the world it falls on have met. */
	static boolean met(Incursion.State state) {
		return state.on() && state.gap() <= Incursion.PACE * LASTS;
	}

	static void tick(MinecraftServer server) {
		List<Incursion.State> all = Incursion.all(server);
		if (all.isEmpty()) {
			BURNT.clear();
			return;
		}
		for (Incursion.State state : all) {
			if (!met(state)) {
				BURNT.remove(state.target());
				continue;
			}
			int since = BURNT.merge(state.target(), 1, Integer::sum);
			ServerLevel level = since > MOST ? null : Incursion.level(server, state.target());
			if (level != null && !level.players().isEmpty()) {
				burn(level, since);
			}
		}
	}

	private static void burn(ServerLevel level, int since) {
		boolean lights = Upheaval.allowed(level);
		Set<LivingEntity> out = new HashSet<>();
		for (ServerPlayer player : List.copyOf(level.players())) {
			if (player.isSpectator() || !Upfall.reaches(level, player.getY())) {
				continue;
			}
			if (since == 1) {
				level.playSound(null, player.getX(), player.getY() + 20.0, player.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.AMBIENT, 4.0F, 0.5F);
			}
			if (since % BURNS_EVERY == 0) {
				level.playSound(null, player.getX(), player.getY() + 6.0, player.getZ(), SoundEvents.FIRE_AMBIENT, SoundSource.AMBIENT, 2.0F, 0.6F);
				out.addAll(level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(ROUND), body -> exposed(level, body)));
			}
			for (int i = 0; lights && i < LIGHTS; i++) {
				light(level, player.blockPosition(), level.getRandom());
			}
		}
		for (LivingEntity body : out) {
			body.igniteForSeconds(ALIGHT);
			body.hurtServer(level, level.damageSources().onFire(), BURN);
		}
	}

	/** Whether the heat gets at {@code body}: out under the sky, not in water, and nothing fire can't hurt. */
	static boolean exposed(ServerLevel level, LivingEntity body) {
		return body.isAlive() && !body.isSpectator() && !(body instanceof ServerPlayer player && player.isCreative()) && !body.fireImmune() && !body.isInWater()
			&& Upfall.reaches(level, body.getY()) && level.canSeeSky(BlockPos.containing(body.getX(), body.getEyeY(), body.getZ()));
	}

	/** Something that grows, somewhere round {@code near} and out under the sky, catches fire. */
	private static void light(ServerLevel level, BlockPos near, RandomSource random) {
		int x = near.getX() + Mth.nextInt(random, -REACH, REACH), z = near.getZ() + Mth.nextInt(random, -REACH, REACH);
		// (never land that isn't loaded and whole)
		if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
			return;
		}
		BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
		BlockState there = level.getBlockState(at);
		if (!there.isAir() && !(there.canBeReplaced() && there.getFluidState().isEmpty()) || !burns(level.getBlockState(at.below()))) {
			return;
		}
		BlockState fire = BaseFireBlock.getState(level, at);
		if (fire.canSurvive(level, at)) {
			level.setBlock(at, fire, Block.UPDATE_ALL);
		}
	}

	/** Whether {@code ground} is something growing: grass, leaves or a trunk. Roofs and streets don't catch by themselves. */
	static boolean burns(BlockState ground) {
		return ground.is(Blocks.GRASS_BLOCK) || ground.is(BlockTags.LEAVES) || ground.is(BlockTags.LOGS);
	}
}
