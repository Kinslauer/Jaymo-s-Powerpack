package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.zfighter.farwatch.FarwatchStation;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Patrol's people in the Farwatch's hold (Andy's pick, 2026-12-29: "bunks in the rock"), each at a post of their own
 * ({@code farwatch.PatrolQuarters}): on the door, at the duty desk, at a table. They're patrolmen like any other to talk to, and whoever's at the desk
 * can do more ({@link #desk}). They're in while somebody's near, the same faces each day, and never saved.
 */
public final class PatrolPost {
	/** On whoever has a post. */
	private static final String TAG = "jaymospowers.patrol_post";
	private static final double SLACK = 1.6, LOOKS = 7.0, GUARDS = 14.0;
	/** How long one stays to spar with, at most (ticks). */
	private static final long SPARS = 20 * 60 * 10;
	private static final long DAY = 24000L;
	/** Somebody's at a post with a player this near it, and goes with nobody this near them (blocks). */
	private static final double IN = 60.0, OUT = 100.0;

	/** One post: what it is, the rank of whoever has it, where, and which way they face. */
	public record Post(String key, int rank, Vec3 at, float yaw) {
	}

	private static final Map<String, PathfinderMob> HERE = new HashMap<>();
	private static boolean making;

	private PatrolPost() {
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!making && entity.entityTags().contains(TAG) && !HERE.containsValue(entity)) {
				// (left standing when the world was last saved)
				level.getServer().execute(entity::discard);
			}
		});
	}

	/** Everyone's at their post; whoever isn't there yet comes in. */
	public static void keep(ServerLevel level, List<Post> posts) {
		HERE.values().removeIf(man -> {
			if (!man.isRemoved() && man.isAlive() && !FarwatchStation.near(level, man.position(), OUT)) {
				man.discard();
			}
			return man.isRemoved() || !man.isAlive();
		});
		// (whoever's joined lately is about the tables and the bunks)
		List<PatrolRecruits.Recruit> recruits = PatrolRecruits.in(level.getServer());
		int next = 0;
		for (int i = 0; i < posts.size(); i++) {
			Post post = posts.get(i);
			PatrolRecruits.Recruit one = post.rank() < PatrolSquad.LEADS && !post.key().startsWith("door") && next < recruits.size() ? recruits.get(next++) : null;
			if (HERE.containsKey(post.key()) || !FarwatchStation.near(level, post.at(), IN) || !Loaded.made(level, BlockPos.containing(post.at()))) {
				continue;
			}
			int name = (i * 3 + 1) % ZFighterPatrol.NAMES;
			making = true;
			try {
				if (ZFighterNpcs.villager(level, post.at(), post.yaw(), ZFighterPatrol.TAG, "entity.jaymospowers.patrolman_" + name, name % 4 == 1) instanceof PathfinderMob man) {
					man.addTag(TAG);
					HERE.put(post.key(), man);
					man.setAttached(ZFighterPatrol.VISIT, new ZFighterPatrol.Visit(BlockPos.containing(post.at()), (level.getServer().overworld().getGameTime() / DAY + 1) * DAY,
						ZFighterPatrol.Cause.POST, Optional.empty()));
					ZFighterPatrol.enlist(man, name, post.rank());
					if (one != null) {
						PatrolRecruits.wear(man, one);
					}
				}
			} finally {
				making = false;
			}
		}
	}

	/** Whether anybody's at one. */
	public static boolean any() {
		return !HERE.isEmpty();
	}

	/** They go. */
	public static void empty() {
		HERE.values().forEach(PathfinderMob::discard);
		HERE.clear();
	}

	/** {@code man} keeps to his post, and looks up at whoever comes by. */
	static void step(ServerLevel level, PathfinderMob man, ZFighterPatrol.Visit visit) {
		Vec3 post = Vec3.atBottomCenterOf(visit.pod());
		man.setTarget(null);
		if (man.position().distanceTo(post) > SLACK) {
			man.getNavigation().moveTo(post.x, post.y, post.z, 0.7);
			return;
		}
		man.getNavigation().stop();
		Player near = level.getNearestPlayer(man, LOOKS);
		if (near != null) {
			man.getLookControl().setLookAt(near, 30.0F, 30.0F);
		}
	}

	/**
	 * One of the Patrol of {@code rank}, with {@code mates} without a gift, stands guard at {@code at} for {@code ticks} (away from the rock: by a pod on a
	 * falling world, on a day gone by): whoever's an enemy near them is fought. Null without MCA.
	 */
	public static @Nullable PathfinderMob guard(ServerLevel level, Vec3 at, float yaw, int rank, int mates, int ticks) {
		int name = level.getRandom().nextInt(ZFighterPatrol.NAMES);
		if (!(ZFighterNpcs.villager(level, at, yaw, ZFighterPatrol.TAG, "entity.jaymospowers.patrolman_" + name, name % 4 == 1) instanceof PathfinderMob man)) {
			return null;
		}
		long leave = level.getGameTime() + ticks;
		man.setAttached(ZFighterPatrol.VISIT, new ZFighterPatrol.Visit(BlockPos.containing(at), leave, ZFighterPatrol.Cause.GUARD, Optional.empty()));
		ZFighterPatrol.enlist(man, name, rank);
		PatrolSquad.with(level, man, name, BlockPos.containing(at), leave, mates);
		return man;
	}

	/** One of the Patrol of {@code rank}, without a gift, to spar with at {@code at} ({@code farwatch.hold.HoldSpar}, which moves him). Null without MCA. */
	public static @Nullable PathfinderMob partner(ServerLevel level, Vec3 at, float yaw, int rank) {
		int name = level.getRandom().nextInt(ZFighterPatrol.NAMES);
		if (!(ZFighterNpcs.villager(level, at, yaw, ZFighterPatrol.TAG, "entity.jaymospowers.patrolman_" + name, name % 4 == 1) instanceof PathfinderMob man)) {
			return null;
		}
		man.setAttached(ZFighterPatrol.VISIT, new ZFighterPatrol.Visit(BlockPos.containing(at), level.getGameTime() + SPARS, ZFighterPatrol.Cause.SPAR, Optional.empty()));
		ZFighterPatrol.enlist(man, name, rank);
		return man;
	}

	/** {@code man}, on guard, stands at {@code to} from now on. */
	public static void moves(PathfinderMob man, BlockPos to) {
		ZFighterPatrol.Visit visit = man.getAttached(ZFighterPatrol.VISIT);
		if (visit != null) {
			man.setAttached(ZFighterPatrol.VISIT, new ZFighterPatrol.Visit(to, visit.leave(), visit.cause(), visit.target()));
		}
	}

	/** {@code man} goes, and whoever came with him. */
	public static void goes(ServerLevel level, PathfinderMob man) {
		PatrolSquad.leaves(level, man);
		man.discard();
	}

	/** {@code man} is on guard: at whoever's an enemy by him, or at his place. */
	static void guards(ServerLevel level, PathfinderMob man, ZFighterPatrol.Visit visit, long now) {
		if (now > visit.leave()) {
			goes(level, man);
			return;
		}
		LivingEntity foe = PatrolDays.after(man);
		if (foe == null) {
			foe = ZFighterPatrol.foe(level, man, GUARDS);
		}
		if (foe instanceof ServerPlayer player) {
			PatrolDays.fights(level, man, player);
		} else if (foe != null) {
			ZFighterPatrol.fight(level, man, foe, ZFighterPatrol.PUNCH);
		} else {
			step(level, man, visit);
		}
	}

	/** Whether {@code man} is the one at the duty desk. */
	static boolean desk(LivingEntity man) {
		return HERE.get("desk") == man;
	}

	/** Whoever has {@code post}, or null. */
	public static @Nullable PathfinderMob at(String post) {
		return HERE.get(post);
	}
}
