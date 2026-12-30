package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.WebNet;
import com.jaymospowers.power.web.WebSmash;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The slinger's own side of swinging into a wall ({@link WebSmash}). Going fast on a web, off one, on a zip or on the web
 * wings, it looks for glass along the way and asks the server about it well before the body gets there, so the answer is
 * already in when it does. Then, just before the tick that would run into the glass, it takes the glass out of its own
 * world (the body isn't stopped by it), tells the server which blocks they were, and keeps most of the speed. With no
 * answer, or a no, the glass stops the body as any wall does. Running into something harder is told to the server too.
 */
final class WebSmashClient {
	/** How far ahead it looks: this many ticks of flight, at most this many blocks. */
	private static final double LOOK_TICKS = 14.0, LOOK_MOST = 28.0;
	/** An answer holds for glass this near the one asked about (blocks), and for this long (ticks). */
	private static final double ANSWER_NEAR = 5.0;
	private static final int ANSWER_TICKS = 200;
	/** With no answer by then (ticks), it asks again. */
	private static final int ASK_AGAIN = 20;
	/** How finely the body's way is walked through (blocks). */
	private static final double STEP = 0.25;
	/** A zip aimed at a window lets go of its line this near to it (blocks) and flies on. */
	static final double ZIP_THROUGH = 3.0;

	/** What was asked, when, and the answer (null: none yet). */
	private static final class Asked {
		final BlockPos pos;
		final int at;
		Boolean may;

		Asked(BlockPos pos, int at) {
			this.pos = pos;
			this.at = at;
		}
	}

	private static final List<Asked> ASKED = new ArrayList<>();
	/** The speed set at the end of the last tick, while carried by the web. */
	private Vec3 going = Vec3.ZERO;

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(WebSmash.Leave.TYPE, (payload, context) -> {
			for (Asked asked : ASKED) {
				if (asked.pos.equals(payload.pos())) {
					asked.may = payload.may();
				}
			}
		});
	}

	void reset() {
		ASKED.clear();
		going = Vec3.ZERO;
	}

	/** Last thing in the tick, once everything that moves a slinger has set the speed of the next one. */
	void tick(LocalPlayer player, WebSwing swing) {
		ASKED.removeIf(asked -> player.tickCount < asked.at || player.tickCount - asked.at > (asked.may == null ? ASK_AGAIN : ANSWER_TICKS));
		boolean carried = swing.attached() || swing.flying || swing.pull != null || swing.wingsTicks > 0;
		if (carried && player.horizontalCollision && going != Vec3.ZERO) {
			// what the wall took away: only that part went into it (a body brushing along a wall lost next to nothing)
			Vec3 lost = new Vec3(going.x - (player.getX() - player.xo), 0.0, going.z - (player.getZ() - player.zo));
			if (lost.length() >= WebSmash.WALL_SPEED) {
				ClientPlayNetworking.send(new WebSmash.Wall(lost));
			}
		}
		Vec3 v = player.getDeltaMovement();
		going = carried ? v : Vec3.ZERO;
		if (!carried) {
			return;
		}
		if (swing.pull != null && swing.pull.entityId() < 0) {
			// aimed right at a window: ask while the line's still on its way to it
			ask(player, aimed(swing.pull));
		}
		if (v.length() < WebSmash.GLASS_SPEED) {
			return;
		}
		List<BlockPos> way = through(player, v);
		if (!way.isEmpty() && allowed(way.getFirst())) {
			Level level = player.level();
			for (BlockPos pos : way) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
			ClientPlayNetworking.send(new WebSmash.Through(way, v));
			Vec3 on = v.scale(WebSmash.KEEP);
			player.setDeltaMovement(on);
			going = on;
			return;
		}
		Vec3 from = player.getBoundingBox().getCenter();
		BlockHitResult hit = player.level().clip(new ClipContext(from, from.add(v.normalize().scale(Math.min(LOOK_MOST, v.length() * LOOK_TICKS))),
			ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (hit.getType() == HitResult.Type.BLOCK) {
			ask(player, hit.getBlockPos());
		}
	}

	/** The block a zip's line is stuck to. */
	private static BlockPos aimed(WebNet.Pull pull) {
		Vec3 at = pull.anchor();
		if (pull.face() >= 0 && pull.face() < net.minecraft.core.Direction.values().length) {
			at = at.subtract(net.minecraft.core.Direction.values()[pull.face()].getUnitVec3().scale(0.05));
		}
		return BlockPos.containing(at);
	}

	/** Whether the zip goes in through a window: it's aimed at glass that may break, and Sneak (which perches there) is up. */
	boolean zipsThrough(LocalPlayer player, WebNet.Pull pull) {
		if (pull.entityId() >= 0 || player.isShiftKeyDown()) {
			return false;
		}
		BlockPos pos = aimed(pull);
		return WebSmash.glass(player.level(), pos, player.level().getBlockState(pos)) && allowed(pos);
	}

	private static boolean allowed(BlockPos pos) {
		for (Asked asked : ASKED) {
			if (asked.may != null && asked.may && asked.pos.distSqr(pos) <= ANSWER_NEAR * ANSWER_NEAR) {
				return true;
			}
		}
		return false;
	}

	/** Asks about the glass at {@code pos}, unless it isn't glass or has been asked about. */
	private static void ask(LocalPlayer player, BlockPos pos) {
		if (!WebSmash.glass(player.level(), pos, player.level().getBlockState(pos))) {
			return;
		}
		for (Asked asked : ASKED) {
			if (asked.pos.distSqr(pos) <= ANSWER_NEAR * ANSWER_NEAR) {
				return;
			}
		}
		ASKED.add(new Asked(pos.immutable(), player.tickCount));
		ClientPlayNetworking.send(new WebSmash.Ask(pos.immutable()));
	}

	/**
	 * The glass the body goes through next tick at {@code v}, and a little round it so the hole fits the body: up to the
	 * first thing in its way that isn't glass. Empty when the body itself meets none.
	 */
	private static List<BlockPos> through(LocalPlayer player, Vec3 v) {
		Level level = player.level();
		AABB body = player.getBoundingBox().deflate(0.05);
		int steps = (int)Math.ceil(v.length() / STEP) + 1;
		Set<BlockPos> met = new LinkedHashSet<>(), round = new LinkedHashSet<>();
		walk:
		for (int i = 0; i <= steps; i++) {
			AABB at = body.move(v.scale(i / (double)steps));
			for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(at.minX, at.minY, at.minZ), BlockPos.containing(at.maxX, at.maxY, at.maxZ))) {
				BlockState state = level.getBlockState(pos);
				if (state.isAir()) {
					continue;
				}
				if (WebSmash.glass(level, pos, state)) {
					met.add(pos.immutable());
				} else if (blocks(level, pos, state, at)) {
					break walk;
				}
			}
			AABB wide = at.inflate(WebSmash.WIDER);
			for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(wide.minX, wide.minY, wide.minZ), BlockPos.containing(wide.maxX, wide.maxY, wide.maxZ))) {
				if (WebSmash.glass(level, pos, level.getBlockState(pos))) {
					round.add(pos.immutable());
				}
			}
		}
		if (met.isEmpty()) {
			return List.of();
		}
		met.addAll(round);
		List<BlockPos> all = new ArrayList<>(met);
		return all.size() > WebSmash.MOST ? new ArrayList<>(all.subList(0, WebSmash.MOST)) : all;
	}

	/** Whether the block at {@code pos} would stop a body at {@code at}. */
	private static boolean blocks(Level level, BlockPos pos, BlockState state, AABB at) {
		for (AABB part : state.getCollisionShape(level, pos).toAabbs()) {
			if (part.move(pos).intersects(at)) {
				return true;
			}
		}
		return false;
	}
}
