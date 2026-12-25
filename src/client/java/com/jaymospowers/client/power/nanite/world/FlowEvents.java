package com.jaymospowers.client.power.nanite.world;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import com.jaymospowers.power.nanite.form.FormRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.SlipRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Moments when a body made of nanites meets the shape of the world, noticed for every player in view (from how they
 * move, so it works for other players too):
 * <ul>
 * <li>a step up: they rose onto a step or a ledge while staying on the ground (the nanites pour up its face);</li>
 * <li>a step down: they walked off an edge (the nanites pour over it);</li>
 * <li>the gaps they're streaming through right now (bars, a fence, a door with holes), see {@link GapMap}.</li>
 * </ul>
 */
public final class FlowEvents {
	private FlowEvents() {
	}

	/** A step: up (positive, blocks risen) or down (negative: walked off an edge), numbered so each one plays once. */
	public record Step(int id, float rise, float dirX, float dirZ, long gameTime) {
	}

	private static final class Track {
		double y = Double.NaN;
		boolean onGround = true;
		@Nullable Step step;
		@Nullable GapMap gaps;
		long seenTick;
	}

	private static final Map<Integer, Track> TRACKS = new HashMap<>();
	private static int nextId = 1;

	/** Once a tick, after everyone has moved. */
	public static void tick(final Minecraft minecraft) {
		final ClientLevel level = minecraft.level;
		if (level == null) {
			TRACKS.clear();
			return;
		}
		final long now = level.getGameTime();
		for (Player player : level.players()) {
			final Track track = TRACKS.computeIfAbsent(player.getId(), id -> new Track());
			track.seenTick = now;
			final double y = player.getY();
			final boolean onGround = player.onGround();
			final boolean body = flows(player);
			if (body && !Double.isNaN(track.y) && !player.isPassenger()) {
				final double rise = y - track.y;
				double dx = player.getX() - player.xo;
				double dz = player.getZ() - player.zo;
				final double flat = Math.sqrt(dx * dx + dz * dz);
				if (flat > 1.0E-4) {
					dx /= flat;
					dz /= flat;
				}
				if (track.onGround && onGround && rise > 0.3 && rise < 2.6) {
					track.step = new Step(nextId++, (float) rise, (float) dx, (float) dz, now);
				} else if (track.onGround && !onGround && rise <= 0.0 && flat > 0.03 && player.getDeltaMovement().y <= 0.0) {
					// walked off an edge (not a jump)
					track.step = new Step(nextId++, -1.0F, (float) dx, (float) dz, now);
				}
			}
			track.y = y;
			track.onGround = onGround;
			// pushing through leaves: bits of them knocked loose as the nanites brush through
			if (com.jaymospowers.client.power.nanite.NanoLook.drawsCubes(player) && SlipRules.canSlip(player)) {
				rustle(level, player);
			}
			// the gaps: only while streaming through, pushing in, or right up against them (cheap to rule out first)
			track.gaps = null;
			if (NanoAttachments.get(player).form() == NanoForm.SWARM && com.jaymospowers.client.power.nanite.NanoLook.drawsCubes(player)) {
				// a scout swarm funnels through the holes it flies through
				track.gaps = GapMap.forSwarm(player, player.getX(), player.getY() + 0.3, player.getZ(), 0.75);
				continue;
			}
			if (body && SlipRules.canSlip(player)) {
				final boolean sinking = player.isShiftKeyDown();
				if (SlipRules.touching(level, player.getBoundingBox().inflate(0.35, 0.05, 0.35), true) != null
					|| sinking && SlipRules.touching(level, player.getBoundingBox().expandTowards(0.0, -0.3, 0.0), true, SlipRules.GAP_Y) != null) {
					track.gaps = GapMap.around(player, sinking && SlipRules.touching(level, player.getBoundingBox().expandTowards(0.0, -0.3, 0.0)
						.deflate(0.05, 0.0, 0.05), true, SlipRules.GAP_Y) != null && player.getDeltaMovement().horizontalDistanceSqr() < 1.0E-3);
				}
			}
		}
		final Iterator<Track> it = TRACKS.values().iterator();
		while (it.hasNext()) {
			if (now - it.next().seenTick > 40) {
				it.remove();
			}
		}
	}

	/** A body that flows over the world this way: made of nanites, in its own shape. */
	/** The sides of a block, in the order grains number them: -x, +x, -y, +y, -z, +z. */
	private static final net.minecraft.core.Direction[] SIDES = {net.minecraft.core.Direction.WEST, net.minecraft.core.Direction.EAST,
		net.minecraft.core.Direction.DOWN, net.minecraft.core.Direction.UP, net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.SOUTH};

	/** Bits of leaves (or roots) knocked loose where a nanite body pushes through them: more, the faster it goes. */
	private static void rustle(final ClientLevel level, final Player player) {
		final double vx = player.getX() - player.xo;
		final double vy = player.getY() - player.yo;
		final double vz = player.getZ() - player.zo;
		final double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
		if (speed < 0.02) {
			return;
		}
		int budget = speed > 0.2 ? 6 : speed > 0.1 ? 3 : level.getGameTime() % 2 == 0 ? 1 : 0;
		if (budget == 0) {
			return;
		}
		final AABB box = player.getBoundingBox();
		final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		final RandomSource random = level.getRandom();
		final double floor = player.onGround() ? player.getY() + 0.01 : com.jaymospowers.client.power.nanite.look.Dust.NO_FLOOR;
		// (a few tries at a random spot in the body: the leaves it's in at that spot, if any)
		for (int tries = 0; tries < budget * 3 && budget > 0; tries++) {
			final double x = box.minX + random.nextDouble() * box.getXsize();
			final double y = box.minY + random.nextDouble() * box.getYsize();
			final double z = box.minZ + random.nextDouble() * box.getZsize();
			pos.set(x, y, z);
			final BlockState state = level.getBlockState(pos);
			if (!state.is(SlipRules.SOFT)) {
				continue;
			}
			// (only off its sides open to the air: bits from inside the hedge would never be seen)
			int open = 0;
			for (int side = 0; side < 6; side++) {
				final BlockState next = level.getBlockState(pos.relative(SIDES[side]));
				if (!next.is(SlipRules.SOFT) && !next.isSolidRender()) {
					open |= 1 << side;
				}
			}
			final BlockPos at = pos.immutable();
			com.jaymospowers.client.power.nanite.look.Dust.rustle(at, state, x, y, z, (float) vx * 20.0F, (float) vz * 20.0F, floor, open);
			budget--;
		}
	}

	private static boolean flows(final Player player) {
		if (player.isSpectator() || player.getAbilities().flying) {
			return false;
		}
		if (player.level().isClientSide() && !FormRules.clientHasPowers.getAsBoolean() && !com.jaymospowers.client.power.nanite.NanoLook.drawsCubes(player)) {
			return false;
		}
		final NanoForm form = NanoAttachments.get(player).form();
		return form == NanoForm.HUMAN && com.jaymospowers.client.power.nanite.NanoLook.drawsCubes(player);
	}

	/** This player's latest step, if it's still fresh (from the last couple of ticks). */
	public static @Nullable Step step(final int entityId, final long gameTime) {
		final Track track = TRACKS.get(entityId);
		if (track == null || track.step == null || gameTime - track.step.gameTime() > 2) {
			return null;
		}
		return track.step;
	}

	/** The gaps this player is streaming through right now, or null. */
	public static @Nullable GapMap gaps(final int entityId) {
		final Track track = TRACKS.get(entityId);
		return track == null ? null : track.gaps;
	}

	public static void clear() {
		TRACKS.clear();
		GapMap.clearCache();
	}
}
