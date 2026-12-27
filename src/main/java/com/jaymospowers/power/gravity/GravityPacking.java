package com.jaymospowers.power.gravity;

import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.BlockCluster;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The ground a Singularity tears up (Andy's pick, 2026-12-27, the part of God Wand's Singularity ours lacked): loose blocks near the
 * black hole come away a few at a time, fly in, and pack into a shell round whatever it caught. As it bursts the shell shatters, and
 * whoever was inside it is hurt the more for every lump ({@link #harm}).
 *
 * <p>The blocks are ordinary torn-out ones ({@link BlockCluster}, as Skyfall's): only soft ground, never an ore or anything that holds
 * something, only with mob griefing on. At most {@link #MOST} a Singularity, {@link #A_TICK} a tick.
 */
final class GravityPacking {
	// ---- tuning ----
	/** The most lumps in one shell, how many come loose at a time (every other tick), and how hard a block may be. */
	static final int MOST = 32, A_TICK = 2;
	static final float HARDEST = 2.0F;
	/** How far out the ground comes loose, up or down from the hole at most, and how long a lump takes to fly in (ticks). */
	static final double REACH = 9.0, UP_DOWN = 12.0;
	static final int FLIGHT = 14;
	/** The shell's half-width, and what each lump in it adds to the burst (health), up to a full shell's {@link #MOST}. */
	static final double SHELL = 2.3;
	static final float A_LUMP = 0.2F;

	private record Lump(int id, Vec3 from, long since) {
	}

	private static final class Shell {
		final List<BlockPos> loose = new ArrayList<>();
		final List<Lump> lumps = new ArrayList<>();
	}

	/** By the hole they are packed round: its owner and where it hangs. */
	private record Hole(UUID owner, Vec3 at) {
	}

	private static final Map<Hole, Shell> SHELLS = new HashMap<>();

	private GravityPacking() {
	}

	/** A Singularity opens at {@code at}: the ground that will come loose is picked, the nearest first. */
	static void open(ServerPlayer player, Vec3 at) {
		ServerLevel level = player.level();
		Shell shell = new Shell();
		SHELLS.put(new Hole(player.getUUID(), at), shell);
		if (!level.getGameRules().get(GameRules.MOB_GRIEFING) || !player.mayBuild()) {
			return;
		}
		double reach = AbilityPower.size(player, REACH);
		int r = Mth.ceil(reach);
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				// every other column, so it pocks the ground and doesn't strip it
				if ((dx + dz & 1) != 0 || dx * dx + dz * dz > reach * reach) {
					continue;
				}
				BlockPos column = BlockPos.containing(at.x + dx, at.y, at.z + dz);
				if (!com.jaymospowers.core.Loaded.made(level, column)) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
				if (Math.abs(top.getY() - at.y) <= UP_DOWN) {
					shell.loose.add(top);
				}
			}
		}
		shell.loose.sort((a, b) -> Double.compare(b.distToCenterSqr(at), a.distToCenterSqr(at)));
	}

	/** Every tick while it hangs: more ground comes loose, and what has flies in and turns round it. */
	static void tick(ServerLevel level, UUID owner, Vec3 at, @Nullable ServerPlayer player, long left) {
		Shell shell = SHELLS.get(new Hole(owner, at));
		if (shell == null) {
			return;
		}
		long now = level.getGameTime();
		if (player != null && left > FLIGHT && left % 2 == 0) {
			for (int taken = 0; taken < A_TICK && shell.lumps.size() < MOST && !shell.loose.isEmpty(); ) {
				BlockPos pos = shell.loose.remove(shell.loose.size() - 1);
				var state = level.getBlockState(pos);
				if (state.is(BlockTags.ORES) || !BlockCluster.takeable(level, pos, HARDEST, player)
					|| !com.jaymospowers.power.arsenal.ArsenalDamocles.mayBreak(player, level, pos, state)) {
					continue;
				}
				BlockCluster lump = BlockCluster.of(level, List.of(pos), new Vec3(0.0, 1.0, 0.0), player);
				if (lump != null) {
					lump.script(true, false);
					shell.lumps.add(new Lump(lump.getId(), lump.position(), now));
					taken++;
				}
			}
		}
		for (int i = 0; i < shell.lumps.size(); i++) {
			Lump lump = shell.lumps.get(i);
			if (level.getEntity(lump.id()) instanceof BlockCluster cluster) {
				float f = Math.min(1.0F, (now - lump.since()) / (float)FLIGHT);
				Vec3 to = spot(at, i, now);
				Vec3 next = lump.from().lerp(to, f * f * (3.0F - 2.0F * f));
				cluster.setDeltaMovement(next.subtract(cluster.position()));
				cluster.setPos(next);
				cluster.syncVelocity = true;
			}
		}
	}

	/** Where lump {@code i} sits in the shell: spread evenly over a ball, the whole of it turning. */
	static Vec3 spot(Vec3 at, int i, long now) {
		double y = 1.0 - 2.0 * (i + 0.5) / MOST, r = Math.sqrt(1.0 - y * y), a = i * 2.399963 + now % 24000L * 0.09;
		// (a cluster stands 0.7 over its feet)
		return at.add(Math.cos(a) * r * SHELL, y * SHELL - 0.7, Math.sin(a) * r * SHELL);
	}

	/** It bursts, or ends with no burst: every lump shatters. How much more it hurts whoever it had. */
	static float harm(ServerLevel level, UUID owner, Vec3 at) {
		Shell shell = SHELLS.remove(new Hole(owner, at));
		if (shell == null) {
			return 0.0F;
		}
		int packed = 0;
		for (Lump lump : shell.lumps) {
			if (level.getEntity(lump.id()) instanceof BlockCluster cluster) {
				packed++;
				cluster.script(false, false);
				cluster.shatter(level);
			}
		}
		return packed * A_LUMP;
	}

	static void clear() {
		SHELLS.clear();
	}
}
