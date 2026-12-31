package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.web.reef.ReefBlocks;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A nest of his (Andy's pick, 2026-12-30): one night a mound of the living black stands not far from town, beating like a heart, with a few
 * of the townsfolk his drakes carried off in cocoons inside. Go in and cut them out: hard going, unless you have the white's light round you
 * ({@link WhiteCapsule}). At dawn the mound sinks away, and anybody still in it walks out his.
 */
final class ShellNest implements ShellThings.Thing {
	// ---- tuning ----
	/** How far off it stands, how wide (half) and how high (blocks). */
	private static final double FROM = 26.0, TO = 46.0;
	static final int WIDE = 6, HIGH = 6;
	/** How near the people he's carried off were; how many at the least and the most, and how often (nights) one more. */
	private static final double NEAR = 64.0;
	private static final int LEAST = 2, MOST = 5, EVERY = 2;
	/** How far off somebody has to be to be carried off without anybody seeing it (blocks). */
	private static final double UNSEEN = 10.0;
	/** The ground under it may rise or fall this much, and this share of where it stands must be open. */
	private static final int SLOPE = 3;
	private static final double OPEN = 0.9;
	/** How often it beats (ticks). */
	private static final int BEATS = 32;
	private static final int BLACK = 0x16121C;

	/** On the Overworld: where the mound is. */
	private static final AttachmentType<BlockPos> NEST = AttachmentRegistry.create(JaymosPowers.id("black_shell_nest"), b -> b.persistent(BlockPos.CODEC));
	/** On whoever's in a cocoon: where it stands. */
	static final AttachmentType<BlockPos> HELD = AttachmentRegistry.create(JaymosPowers.id("black_shell_held"), b -> b.persistent(BlockPos.CODEC));

	private final List<Mob> held = new ArrayList<>();

	@Override
	public boolean begins(ServerLevel home, ShellThings.Night night) {
		this.held.clear();
		if (home.hasAttached(NEST)) {
			return false;
		}
		List<Mob> folk = new ArrayList<>(home.getEntitiesOfClass(Mob.class, AABB.ofSize(night.at, NEAR * 2.0, 60.0, NEAR * 2.0),
			mob -> ShellNights.takeable(mob) && !mob.isPassenger() && unseen(home, mob)));
		if (folk.isEmpty()) {
			return false;
		}
		BlockPos at = null;
		for (int i = 0; i < 24 && at == null; i++) {
			double turn = home.getRandom().nextDouble() * Math.PI * 2.0, away = FROM + home.getRandom().nextDouble() * (TO - FROM);
			at = stands(home, night.at.add(Math.cos(turn) * away, 0.0, Math.sin(turn) * away));
		}
		if (at == null) {
			return false;
		}
		Collections.shuffle(folk, new Random(home.getRandom().nextLong()));
		grows(home, at, folk.subList(0, Math.min(folk.size(), night.more(LEAST, EVERY, MOST))));
		return true;
	}

	private static boolean unseen(ServerLevel home, Mob mob) {
		for (ServerPlayer player : home.players()) {
			if (player.isAlive() && !player.isSpectator() && player.distanceTo(mob) < UNSEEN) {
				return false;
			}
		}
		return true;
	}

	/** Open, nearly level ground by {@code at}, or null. */
	private static @Nullable BlockPos stands(ServerLevel home, Vec3 at) {
		BlockPos middle = ShellNights.ground(home, at);
		if (middle == null || !home.getFluidState(middle).isEmpty() || !home.getFluidState(middle.below()).isEmpty()) {
			return null;
		}
		for (Direction way : Direction.Plane.HORIZONTAL) {
			BlockPos edge = ShellNights.ground(home, Vec3.atBottomCenterOf(middle.relative(way, WIDE)));
			if (edge == null || Math.abs(edge.getY() - middle.getY()) > SLOPE) {
				return null;
			}
		}
		int open = 0, all = 0;
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-WIDE, 1, -WIDE), middle.offset(WIDE, HIGH, WIDE))) {
			if (mound(pos.getX() - middle.getX(), pos.getY() - middle.getY(), pos.getZ() - middle.getZ())) {
				all++;
				if (room(home, pos)) {
					open++;
				}
			}
		}
		return open >= all * OPEN ? middle.immutable() : null;
	}

	private static boolean mound(int x, int y, int z) {
		return (x * x + z * z) / ((WIDE + 0.4) * (WIDE + 0.4)) + (double) Math.max(0, y) * Math.max(0, y) / (HIGH * HIGH) <= 1.0;
	}

	private static boolean room(ServerLevel home, BlockPos pos) {
		BlockState state = home.getBlockState(pos);
		return state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty();
	}

	/** Up it comes at {@code at}, with {@code folk} in it. */
	void grows(ServerLevel home, BlockPos at, List<Mob> folk) {
		home.setAttached(NEST, at);
		BlockState black = ReefBlocks.LIVING_BLACK.defaultBlockState();
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-WIDE, -SLOPE, -WIDE), at.offset(WIDE, HIGH, WIDE))) {
			if (mound(pos.getX() - at.getX(), pos.getY() - at.getY(), pos.getZ() - at.getZ()) && room(home, pos)) {
				home.setBlock(pos, black, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
		for (int i = 0; i < folk.size(); i++) {
			double turn = Math.PI * 2.0 * i / folk.size();
			BlockPos foot = at.offset((int) Math.round(Math.cos(turn) * 3.0), SLOPE, (int) Math.round(Math.sin(turn) * 3.0));
			while (foot.getY() > at.getY() - SLOPE && passes(home, foot.below())) {
				foot = foot.below();
			}
			// (they look out at whoever's coming)
			Direction out = Direction.getApproximateNearest(Math.cos(turn), 0.0, Math.sin(turn));
			hold(home, folk.get(i), foot, out);
			this.held.add(folk.get(i));
		}
		Vec3 top = Vec3.atBottomCenterOf(at);
		MagicFx.pool(home, top.add(0.0, 0.1, 0.0), WIDE + 3.0F, BLACK, 60);
		home.playSound(null, top.x, top.y, top.z, SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 3.0F, 0.7F);
	}

	private static boolean passes(ServerLevel home, BlockPos pos) {
		return home.getBlockState(pos).is(ReefBlocks.LIVING_BLACK) || room(home, pos);
	}

	/** {@code mob} is his, in a cocoon at {@code foot}. */
	static void hold(ServerLevel home, Mob mob, BlockPos foot, Direction out) {
		mob.stopRiding();
		mob.ejectPassengers();
		if (mob.isSleeping()) {
			mob.stopSleeping();
		}
		ReefCocoon.put(home, foot, out);
		Vec3 at = Vec3.atBottomCenterOf(foot);
		mob.snapTo(at.x, at.y, at.z, out.toYRot(), 0.0F);
		mob.setYBodyRot(out.toYRot());
		mob.setYHeadRot(out.toYRot());
		mob.setDeltaMovement(Vec3.ZERO);
		mob.setNoAi(true);
		Taken.take(home, mob, Taken.HOME);
		mob.setAttached(HELD, foot.immutable());
	}

	/** (Every tick for whoever's in one.) True while {@code mob} is still held; the moment the cocoon's gone they're free. */
	static boolean holds(ServerLevel level, Mob mob) {
		BlockPos foot = mob.getAttached(HELD);
		if (foot == null) {
			return false;
		}
		if (level.getBlockState(foot).is(ReefCocoon.COCOON) && mob.distanceToSqr(Vec3.atBottomCenterOf(foot)) < 9.0) {
			return true;
		}
		out(level, mob);
		Taken.free(level, mob, level.getNearestPlayer(mob, 12.0) instanceof ServerPlayer near ? near : null);
		return true;
	}

	/** They're out of it, whichever way, and it's gone. */
	static void out(ServerLevel level, Mob mob) {
		BlockPos foot = mob.removeAttached(HELD);
		if (foot != null) {
			mob.setNoAi(false);
			ReefCocoon.clear(level, foot);
		}
	}

	@Override
	public boolean tick(ServerLevel home, ShellThings.Night night) {
		BlockPos at = home.getAttached(NEST);
		if (at == null) {
			return false;
		}
		if (night.ticks % BEATS == 0) {
			Vec3 middle = Vec3.atCenterOf(at);
			home.playSound(null, middle.x, middle.y + 2.0, middle.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 4.0F, 0.6F);
			home.sendParticles(MagicFx.wisp(BLACK, 1.6F), middle.x, middle.y + HIGH, middle.z, 10, 2.0, 1.0, 2.0, 0.01);
		}
		return night.ticks % 20 != 0 || this.held.stream().anyMatch(mob -> mob.isAlive() && mob.hasAttached(HELD));
	}

	/** It sinks away, and whoever nobody cut out walks off his. */
	@Override
	public void ends(ServerLevel home, ShellThings.Night night) {
		for (Mob mob : this.held) {
			if (mob.isAlive() && !mob.isRemoved()) {
				out(home, mob);
			}
		}
		this.held.clear();
		sinks(home);
	}

	private static void sinks(ServerLevel home) {
		BlockPos at = home.getAttached(NEST);
		if (at == null || home.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) == null) {
			return;
		}
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-WIDE, -SLOPE, -WIDE), at.offset(WIDE, HIGH, WIDE))) {
			BlockState state = home.getBlockState(pos);
			if (state.is(ReefBlocks.LIVING_BLACK) || state.is(ReefCocoon.COCOON)) {
				home.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
		home.removeAttached(NEST);
		MagicFx.pool(home, Vec3.atBottomCenterOf(at).add(0.0, 0.1, 0.0), WIDE + 2.0F, BLACK, 60);
		home.playSound(null, at, SoundEvents.SLIME_BLOCK_BREAK, SoundSource.HOSTILE, 2.0F, 0.4F);
	}

	/** One left standing when the game was closed, or whose land wasn't there at dawn, goes as soon as it can. */
	static void tidy(ServerLevel home) {
		if (home.hasAttached(NEST) && !"nest".equals(ShellThings.on())) {
			sinks(home);
		}
	}
}
