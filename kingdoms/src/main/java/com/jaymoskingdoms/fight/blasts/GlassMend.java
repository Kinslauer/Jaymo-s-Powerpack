package com.jaymoskingdoms.fight.blasts;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Specialties;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Broken windows mended (Andy, 2026-12-07, clip "broken glass generation rebuild": the aquarium house's glass had burst,
 * its water ran out over the yard and a villager took to fishing in it, "if they dont have the materials to build then
 * they shouldnt but that kind of glass breaking is an easy fix for anyone, especially the owner"). A settlement's own
 * folk ({@link Specialties#settled}) look round where they stand for a pane missing from a glass wall: a gap (air, or
 * the water that ran out of a tank) in a wall with glass round it and nothing open in the wall's own plane, glass on at
 * least {@link #GLASS_AROUND} of its four sides (so never a doorway, nor a hole in a plain wall). The nearest one walks
 * over and puts the glass back, the same glass as round it, for nothing: no storehouse, no builder needed. A whole
 * window gone is a real rebuild and stays; once its edges are mended, the rest of a part-broken one follows pane by pane.
 */
public final class GlassMend {
	/** How often (ticks) folk near a player look round, how many of them each time, and how far they look (across, up). */
	static final int LOOK_TICKS = 100, LOOKERS = 4, LOOK_ACROSS = 10, LOOK_UP = 5;
	/** How far from a player folk still mend (blocks). */
	static final double NEAR_PLAYER = 48.0;
	/** Glass on this many of a gap's four sides in the wall, at least (the rest solid). */
	static final int GLASS_AROUND = 2;
	/** Close enough to set the pane (blocks), how often the walk is renewed, and how long before giving up (ticks). */
	static final double REACH = 3.5;
	static final int WALK_TICKS = 10, GIVE_UP_TICKS = 600;

	private record Job(BlockPos at, BlockState glass, long until) {
	}

	private static final Map<Villager, Job> JOBS = new WeakHashMap<>();

	private GlassMend() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(GlassMend::tick);
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % WALK_TICKS == 0 && !JOBS.isEmpty()) {
			work();
		}
		if (t % LOOK_TICKS != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!(player.level() instanceof ServerLevel level) || player.isSpectator()) {
				continue;
			}
			List<Villager> folk = new ArrayList<>(level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(NEAR_PLAYER),
				v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !v.isPassenger() && !JOBS.containsKey(v) && !Downed.isDowned(v)
					&& v.getTarget() == null && Specialties.settled(v)));
			for (int i = 0; i < LOOKERS && !folk.isEmpty(); i++) {
				Villager v = folk.remove(level.getRandom().nextInt(folk.size()));
				look(level, v);
			}
		}
	}

	/** {@code v} looks round for a broken pane; the nearest it finds becomes its job (unless another has it already). */
	private static void look(ServerLevel level, Villager v) {
		BlockPos c = v.blockPosition();
		BlockPos best = null;
		BlockState glass = null;
		double bestDist = Double.MAX_VALUE;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dy = -LOOK_UP; dy <= LOOK_UP; dy++) {
			for (int dx = -LOOK_ACROSS; dx <= LOOK_ACROSS; dx++) {
				for (int dz = -LOOK_ACROSS; dz <= LOOK_ACROSS; dz++) {
					p.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
					double d = dx * dx + dy * dy + dz * dz;
					if (d >= bestDist || !Loaded.made(level, p)) {
						continue;
					}
					BlockState fill = gap(level, p);
					if (fill != null && !taken(p)) {
						best = p.immutable();
						glass = fill;
						bestDist = d;
					}
				}
			}
		}
		if (best != null) {
			JOBS.put(v, new Job(best, glass, level.getGameTime() + GIVE_UP_TICKS));
		}
	}

	private static boolean taken(BlockPos at) {
		for (Job job : JOBS.values()) {
			if (job.at().equals(at)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The glass that belongs at {@code at}, if it's a pane missing from a glass wall; null if not, or if any chunk it reads
	 * (it and its neighbours) isn't made yet: reading one that's still generating waited on the server thread for it
	 * (27 s on the Deck when a player arrived in new land).
	 */
	static @Nullable BlockState gap(ServerLevel level, BlockPos at) {
		if (!Loaded.made(level, at.getX() - 1, at.getZ() - 1, at.getX() + 1, at.getZ() + 1)) {
			return null;
		}
		BlockState here = level.getBlockState(at);
		if (!here.isAir() && !here.is(Blocks.WATER)) {
			return null;
		}
		// (the wall runs along x, or along z: its plane's four sides are up, down and the two along it)
		BlockState found = wall(level, at, Direction.EAST);
		return found != null ? found : wall(level, at, Direction.SOUTH);
	}

	private static @Nullable BlockState wall(ServerLevel level, BlockPos at, Direction along) {
		Direction[] sides = {Direction.UP, Direction.DOWN, along, along.getOpposite()};
		Map<Block, Integer> glass = new HashMap<>();
		BlockState most = null;
		int count = 0;
		for (Direction side : sides) {
			BlockPos n = at.relative(side);
			BlockState s = level.getBlockState(n);
			if (glassy(s)) {
				int k = glass.merge(s.getBlock(), 1, Integer::sum);
				count++;
				if (most == null || k > glass.getOrDefault(most.getBlock(), 0)) {
					most = s;
				}
			} else if (!s.isCollisionShapeFullBlock(level, n)) {
				// open in the wall's own plane: a doorway, the window's edge, or no wall at all
				return null;
			}
		}
		if (count < GLASS_AROUND || most == null) {
			return null;
		}
		// (and the wall has a face: across it, at least one side is open or water, or it's a hole inside a solid lump)
		Direction across = along.getClockWise();
		BlockState a = level.getBlockState(at.relative(across)), b = level.getBlockState(at.relative(across.getOpposite()));
		if (a.isCollisionShapeFullBlock(level, at.relative(across)) && b.isCollisionShapeFullBlock(level, at.relative(across.getOpposite()))) {
			return null;
		}
		return most.getBlock().defaultBlockState();
	}

	/** Glass, stained or tinted, as a block or a pane. */
	static boolean glassy(BlockState state) {
		return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("glass");
	}

	/** Each mender walks to the gap and, once there, sets the glass back. */
	private static void work() {
		for (var it = JOBS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Villager, Job> e = it.next();
			Villager v = e.getKey();
			Job job = e.getValue();
			if (!(v.level() instanceof ServerLevel level) || !v.isAlive() || v.isSleeping() || Downed.isDowned(v) || v.getTarget() != null
				|| level.getGameTime() > job.until()) {
				it.remove();
				continue;
			}
			if (gap(level, job.at()) == null) {
				// mended already, or filled some other way
				it.remove();
				continue;
			}
			double dist = Math.sqrt(v.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(job.at())));
			if (dist > REACH) {
				v.getNavigation().moveTo(job.at().getX() + 0.5, job.at().getY(), job.at().getZ() + 0.5, 0.6);
				continue;
			}
			v.getNavigation().stop();
			v.getLookControl().setLookAt(net.minecraft.world.phys.Vec3.atCenterOf(job.at()));
			v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			BlockState glass = Block.updateFromNeighbourShapes(job.glass(), level, job.at());
			level.setBlock(job.at(), glass, Block.UPDATE_ALL);
			level.playSound(null, job.at(), SoundEvents.GLASS_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
			it.remove();
		}
	}
}
