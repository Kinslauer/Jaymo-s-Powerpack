package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Jaymo's Powers' invasions (Andy's Z Fighter beat sheet, row R; wave 5, q22 and q23): a kingdom warned of an army
 * landing tonight gets ready. Its seat's bell rings, its children and elders go indoors and stay in, and its guards and
 * archers go out to the walls (the keep's posts, or a ring at the town's edge) and look out. Powers calls these by
 * reflection.
 */
public final class SiegeNight {
	/** How far round the seat its people and guards are looked for; how near home must be to run to it. */
	static final double WATCHED = 96.0;
	static final int HOME_NEAR = 64;
	/** With no keep, the guards stand on a ring this many posts round, this far in from the town's edge. */
	static final int RING_POSTS = 8, RING_IN = 4;
	/** A guard this near his post stops and looks out. */
	static final double POST_REACH = 2.0;

	private SiegeNight() {
	}

	/** The realm whose seat is {@code seat}, or null. */
	private static @Nullable Faction at(MinecraftServer server, BlockPos seat) {
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && f.seat().equals(seat)) {
				return f;
			}
		}
		return null;
	}

	/** The ruler of the realm at {@code seat}, if he is about (loaded), else null. */
	public static @Nullable LivingEntity ruler(ServerLevel level, BlockPos seat) {
		Faction f = at(level.getServer(), seat);
		Optional<UUID> leader = f == null ? Optional.empty() : f.leader();
		return leader.isPresent() && level.getEntity(leader.get()) instanceof LivingEntity l && l.isAlive() ? l : null;
	}

	/**
	 * The realm at {@code seat} readies for the night ({@code until}: how long its people stay in): its children and elders
	 * go home (or away from the seat, with no home near) and stay there, and its idle guards and archers man the walls.
	 * Call it again and again through the night (it keeps them at it). False if there's no realm there.
	 */
	public static boolean ready(ServerLevel level, BlockPos seat, long until) {
		Faction f = at(level.getServer(), seat);
		if (f == null || !level.isPositionEntityTicking(seat)) {
			return false;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(seat).inflate(WATCHED), v -> v.isAlive() && (v.isBaby() || OldAge.elder(v)))) {
			Optional<GlobalPos> home = v.getBrain().getMemoryInternal(MemoryModuleType.HOME);
			if (home == null) {
				home = Optional.empty();
			}
			BlockPos to;
			if (home.isPresent() && home.get().dimension() == level.dimension() && home.get().pos().closerThan(v.blockPosition(), HOME_NEAR)) {
				to = home.get().pos();
			} else {
				// (no home near: in toward the seat, where the walls are)
				Vec3 in = Vec3.atCenterOf(seat).subtract(v.position()).multiply(1.0, 0.0, 1.0);
				Vec3 spot = in.lengthSqr() < 16.0 ? v.position() : v.position().add(in.normalize().scale(Math.min(12.0, in.length() - 4.0)));
				int x = Mth.floor(spot.x), z = Mth.floor(spot.z);
				to = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			}
			Frights.shelter(level, v, to, until);
		}
		man(level, f);
		return true;
	}

	/** The idle guards and archers go out to the walls (the keep's posts, else a ring in from the town's edge), each to his own, and look out. */
	private static void man(ServerLevel level, Faction f) {
		List<BlockPos> posts = new ArrayList<>();
		Castle.Keep keep = Factions.keep(level.getServer(), f.id());
		if (keep != null) {
			posts.addAll(keep.posts());
		}
		if (posts.isEmpty()) {
			double r = Math.max(12.0, WalledTowns.radius(level, f) - RING_IN);
			for (int i = 0; i < RING_POSTS; i++) {
				double a = Math.PI * 2.0 * i / RING_POSTS;
				int x = Mth.floor(f.seat().getX() + Math.cos(a) * r), z = Mth.floor(f.seat().getZ() + Math.sin(a) * r);
				posts.add(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z));
			}
		}
		int n = 0;
		for (Worker w : Workers.near(level, new AABB(f.seat()).inflate(WATCHED), x -> x.mob().isAlive() && x.factionId() == f.id()
			&& (x.role() == Folk.GUARD || x.role() == Folk.ARCHER))) {
			PathfinderMob mob = w.mob();
			if (!Workers.IDLE.contains(w.task()) || mob.getTarget() != null || mob.isPassenger() || mob.isVehicle() || w instanceof Folk folk && WarParties.isSoldier(folk)) {
				continue;
			}
			BlockPos post = posts.get(n++ % posts.size());
			if (mob.distanceToSqr(Vec3.atBottomCenterOf(post)) > POST_REACH * POST_REACH) {
				mob.getNavigation().moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 1.0);
			} else {
				// (he looks out, away from the seat)
				Vec3 out = Vec3.atCenterOf(post).subtract(Vec3.atCenterOf(f.seat())).multiply(1.0, 0.0, 1.0);
				mob.getNavigation().stop();
				mob.getLookControl().setLookAt(Vec3.atCenterOf(post).add(out.lengthSqr() < 1.0E-3 ? Vec3.ZERO : out.normalize().scale(10.0)));
			}
		}
	}

	/**
	 * One stroke of the bell at {@code seat}: the seat's own bell swung if it has one ({@code swing}: the alarm, so the
	 * vanilla villagers near hide too), else a bell heard there all the same.
	 */
	public static void toll(ServerLevel level, BlockPos seat, boolean swing) {
		BlockPos bell = WarAlert.findBell(level, seat);
		if (bell != null && swing && level.getBlockState(bell).getBlock() instanceof BellBlock block) {
			block.attemptToRing(level, bell, null);
			return;
		}
		level.playSound(null, bell != null ? bell : seat, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 3.0F, swing ? 1.0F : 0.85F);
	}

}
