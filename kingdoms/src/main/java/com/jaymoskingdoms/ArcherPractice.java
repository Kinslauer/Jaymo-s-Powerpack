package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Off-duty {@link WallArchers} and town archers practicing at the Archery Range (or any {@link Blocks#TARGET} lane
 * in the settlement): they step up to a firing lane, loose a volley of practice arrows at the target, and walk
 * downrange to recover their spent arrows.
 */
public final class ArcherPractice {
	static final int EVERY = 20;
	static final double WATCHED = 80.0, HOSTILE_CHECK = 32.0;
	/** Practice hours (daytime off-watch). */
	static final long FROM = 3000L, TO = 9000L;
	/** Shots per volley, ticks between shots, shooting distance and arrival reach. */
	static final int VOLLEY = 3, SHOT_GAP = 40;
	static final double LANE_DIST = 9.0, REACH = 2.4, WALK_SPEED = 0.65;
	static final long TRIP_MAX = 800L, REST_TICKS = 1400L;

	private static final int WALK_LANE = 0, SHOOT = 1, RECOVER = 2;

	private static final class Session {
		final BlockPos target;
		final BlockPos lane;
		final long started;
		int phase = WALK_LANE;
		int shots;
		long nextShot;
		final List<UUID> arrows = new ArrayList<>();

		Session(BlockPos target, BlockPos lane, long started) {
			this.target = target;
			this.lane = lane;
			this.started = started;
		}
	}

	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	private static final Map<UUID, Long> REST = new HashMap<>();

	private ArcherPractice() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ArcherPractice::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SESSIONS.clear();
			REST.clear();
		});
	}

	/** True while {@code mob} is running a target practice volley so {@link WallArchers} lets them step downrange. */
	public static boolean practicing(PathfinderMob mob) {
		return SESSIONS.containsKey(mob.getUUID());
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		long tod = Royals.timeOfDay(level);
		boolean hours = tod >= FROM && tod < TO;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			boolean calm = !Raids.raided(f.id()) && !Economy.underAttack(server, f)
				&& level.getEntitiesOfClass(PathfinderMob.class, new AABB(f.seat()).inflate(HOSTILE_CHECK),
					m -> m.isAlive() && m instanceof Enemy).isEmpty();
			List<Worker> archers = Workers.near(level, new AABB(f.seat()).inflate(WATCHED),
				w -> w.isAlive() && w.role() == Folk.ARCHER && !Downed.isDowned(w.mob()));
			for (Worker w : archers) {
				PathfinderMob mob = w.mob();
				if (YardLife.matched(mob)) {
					// (shooting a match with a player at the butts: YardLife)
					continue;
				}
				Session s = SESSIONS.get(mob.getUUID());
				if (s != null) {
					if (!calm || !hours || mob.getTarget() != null || now - s.started > TRIP_MAX) {
						finish(level, mob, s, now);
					} else {
						step(level, mob, s, now);
					}
				} else if (calm && hours && now >= REST.getOrDefault(mob.getUUID(), 0L)
					&& mob.getTarget() == null && !mob.isSleeping() && !mob.isPassenger()
					&& !BarracksDrills.isOnShift(level, mob)) {
					tryStart(level, f, mob, now);
				}
			}
		}
	}

	private static void tryStart(ServerLevel level, Faction f, PathfinderMob archer, long now) {
		BlockPos target = findTarget(level, f, archer.blockPosition());
		if (target == null) {
			return;
		}
		BlockPos lane = findLane(level, target, archer.blockPosition());
		if (lane == null) {
			return;
		}
		SESSIONS.put(archer.getUUID(), new Session(target, lane, now));
	}

	private static void step(ServerLevel level, PathfinderMob archer, Session s, long now) {
		if (!level.getBlockState(s.target).is(Blocks.TARGET)) {
			finish(level, archer, s, now);
			return;
		}
		switch (s.phase) {
			case WALK_LANE -> {
				Vec3 laneAt = Vec3.atCenterOf(s.lane);
				if (archer.position().distanceToSqr(laneAt) > REACH * REACH) {
					archer.getNavigation().moveTo(laneAt.x, laneAt.y, laneAt.z, WALK_SPEED);
					return;
				}
				archer.getNavigation().stop();
				s.phase = SHOOT;
				s.nextShot = now;
			}
			case SHOOT -> {
				archer.getNavigation().stop();
				Vec3 aim = Vec3.atCenterOf(s.target);
				archer.getLookControl().setLookAt(aim.x, aim.y, aim.z);
				if (now >= s.nextShot) {
					looseArrow(level, archer, s, aim);
					s.shots++;
					s.nextShot = now + SHOT_GAP;
					if (s.shots >= VOLLEY) {
						s.phase = RECOVER;
					}
				}
			}
			case RECOVER -> {
				Vec3 targetAt = Vec3.atCenterOf(s.target);
				if (archer.position().distanceToSqr(targetAt) > REACH * REACH) {
					archer.getNavigation().moveTo(targetAt.x, targetAt.y, targetAt.z, WALK_SPEED);
					return;
				}
				archer.getNavigation().stop();
				archer.getLookControl().setLookAt(targetAt.x, targetAt.y, targetAt.z);
				archer.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				for (UUID arrowId : s.arrows) {
					if (level.getEntity(arrowId) instanceof AbstractArrow arrow && arrow.isAlive()) {
						arrow.discard();
					}
				}
				level.playSound(null, s.target, SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.5F, 1.2F);
				finish(level, archer, s, now);
			}
			default -> finish(level, archer, s, now);
		}
	}

	private static void looseArrow(ServerLevel level, PathfinderMob archer, Session s, Vec3 aim) {
		ItemStack ammo = new ItemStack(Items.ARROW);
		Arrow arrow = new Arrow(level, archer, ammo, null);
		arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		double dx = aim.x - archer.getX();
		double dy = aim.y - arrow.getY();
		double dz = aim.z - archer.getZ();
		double flat = Math.sqrt(dx * dx + dz * dz);
		archer.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Projectile.spawnProjectileUsingShoot(arrow, level, ammo, dx, dy + flat * 0.14, dz, 1.8F, 2.2F);
		level.playSound(null, archer.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 0.85F, 1.0F);
		s.arrows.add(arrow.getUUID());
	}

	private static void finish(ServerLevel level, PathfinderMob archer, Session s, long now) {
		for (UUID arrowId : s.arrows) {
			if (level.getEntity(arrowId) instanceof AbstractArrow arrow && arrow.isAlive()) {
				arrow.discard();
			}
		}
		SESSIONS.remove(archer.getUUID());
		REST.put(archer.getUUID(), now + REST_TICKS);
	}

	private static @Nullable BlockPos findTarget(ServerLevel level, Faction f, BlockPos from) {
		BlockPos anchor = f.seat();
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (b.entry().equals("archery_range") || b.entry().equals("training_hall") || b.entry().equals("barracks")) {
				anchor = new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY(), (b.min().getZ() + b.max().getZ()) / 2);
				break;
			}
		}
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(anchor.offset(-20, -4, -20), anchor.offset(20, 6, 20))) {
			if (Loaded.made(level, p) && level.getBlockState(p).is(Blocks.TARGET)) {
				double d = p.distSqr(from);
				if (d < bestD) {
					bestD = d;
					best = p.immutable();
				}
			}
		}
		return best;
	}

	private static @Nullable BlockPos findLane(ServerLevel level, BlockPos target, BlockPos archerPos) {
		int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int[] dir : dirs) {
			BlockPos p = target.offset((int)(dir[0] * LANE_DIST), 0, (int)(dir[1] * LANE_DIST));
			if (Loaded.made(level, p) && level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()
				&& !level.getBlockState(p.below()).isAir()) {
				double d = p.distSqr(archerPos);
				if (d < bestD) {
					bestD = d;
					best = p.immutable();
				}
			}
		}
		return best;
	}
}
