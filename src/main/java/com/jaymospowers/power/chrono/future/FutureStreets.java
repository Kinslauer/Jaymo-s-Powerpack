package com.jaymospowers.power.chrono.future;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The streets belong to the dead (Andy, 2026-12-18: "everyone should avoid the streets as they easily get overrun"; his
 * picks: always deadly, packs on every street day and night, more at night; the dead rarely reach the roofs, only by the
 * stairs when they hear you, and on a blood moon by piling up the walls).
 * <ul>
 * <li><b>Packs</b> ({@link #check}, with the hordes' check, every 2 s per player): while fewer than the street's share of
 * the dead are about a player ({@link #DAY_CAP} by day, {@link #NIGHT_CAP} at night, {@link #BLOOD_CAP} under a blood
 * moon), now and then a pack of {@link #PACK_MIN}-{@link #PACK_MAX} comes up a street {@link #SPAWN_MIN}-{@link #SPAWN_MAX}
 * blocks off, at street level and out of the player's sight. A pack's dead wander off when nobody is near
 * ({@link #GONE_FAR}): they're the street's, not kept.</li>
 * <li><b>The pile</b> ({@link #pile}, every {@link #PILE_EVERY} ticks): under a blood moon, the dead pressed against a wall
 * with someone they want above them climb, when enough of them are packed there ({@link #PILE}): they go up one on
 * another's back.</li>
 * </ul>
 * Night here is the clock's (the future's sky is dark either way): {@link #night}.
 */
public final class FutureStreets {
	/** On a pack's dead. */
	static final String TAG = "jaymospowers_street_pack";
	/** How many of the dead a player's streets hold, by day, by night, under a blood moon (counted within {@link #COUNT}). */
	static final int DAY_CAP = 16, NIGHT_CAP = 26, BLOOD_CAP = 40;
	static final double COUNT = 64.0;
	/** One check in this many brings a pack (by day; at night, half as many checks). */
	static final int PACK_CHANCE = 4;
	static final int PACK_MIN = 3, PACK_MAX = 6;
	static final int SPAWN_MIN = 28, SPAWN_MAX = 48;
	/** A pack's dead with no player this near go (blocks); looked over this often (ticks). */
	static final double GONE_FAR = 112.0;
	static final int SWEEP_EVERY = 200;
	/** The pile: how many of the dead must be packed within {@link #PILE_RANGE} of a climber, how fast it climbs, how often. */
	static final int PILE = 5, PILE_EVERY = 4;
	static final double PILE_RANGE = 3.0, CLIMB = 0.24, WANTS_ABOVE = 3.0;

	/** The street's height round each 64-block square, as worked out (dropped with the server). */
	private static final Map<Long, Integer> STREET = new HashMap<>();

	private FutureStreets() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(FutureStreets::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STREET.clear());
	}

	/** Night by the clock (the future's sky is always dark; the clock still turns). */
	public static boolean night(ServerLevel level) {
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return t >= 12500L && t <= 23500L;
	}

	/** A blood moon is up over the future. */
	static boolean blood(ServerLevel level) {
		return ZFighterKingdoms.bloodMoon(level.getServer()) && night(level);
	}

	/** The street's height round ({@code x}, {@code z}), worked out once per 64-block square. */
	static int street(ServerLevel level, int x, int z) {
		long key = ((long)Math.floorDiv(x, 64) << 32) ^ (Math.floorDiv(z, 64) & 0xFFFFFFFFL);
		Integer known = STREET.get(key);
		if (known != null) {
			return known;
		}
		int street = FutureHoldouts.street(level, new BlockPos(Math.floorDiv(x, 64) * 64 + 32, 0, Math.floorDiv(z, 64) * 64 + 32));
		if (STREET.size() > 4096) {
			STREET.clear();
		}
		STREET.put(key, street);
		return street;
	}

	/** With the hordes' check: a pack up a street near {@code player} if the streets round them are thin. */
	static void check(ServerLevel level, ServerPlayer player) {
		if (player.isCreative() || MawHoldouts.in(level)) {
			return;
		}
		RandomSource random = level.getRandom();
		boolean night = night(level);
		int cap = blood(level) ? BLOOD_CAP : night ? NIGHT_CAP : DAY_CAP;
		if (random.nextInt(night ? Math.max(1, PACK_CHANCE / 2) : PACK_CHANCE) != 0) {
			return;
		}
		int about = level.getEntitiesOfClass(Zombie.class, player.getBoundingBox().inflate(COUNT, 48.0, COUNT), Zombie::isAlive).size();
		if (about >= cap) {
			return;
		}
		for (int tries = 0; tries < 6; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int dist = SPAWN_MIN + random.nextInt(SPAWN_MAX - SPAWN_MIN + 1);
			int x = Mth.floor(player.getX() + Math.cos(angle) * dist), z = Mth.floor(player.getZ() + Math.sin(angle) * dist);
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			int street = street(level, x, z);
			if (FutureRoofs.top(level, x, z) != street || !FutureHoldouts.openAt(level, x, z, street)) {
				continue;
			}
			// out of sight: never comes up in front of anyone
			Vec3 at = new Vec3(x + 0.5, street + 1.6, z + 0.5);
			if (seen(level, at)) {
				continue;
			}
			int count = Math.min(cap - about, PACK_MIN + random.nextInt(PACK_MAX - PACK_MIN + 1));
			for (int i = 0; i < count; i++) {
				int px = x + random.nextInt(5) - 2, pz = z + random.nextInt(5) - 2;
				if (FutureRoofs.top(level, px, pz) == street && FutureHoldouts.openAt(level, px, pz, street)) {
					Zombie feral = FutureFerals.spawn(level, px, street, pz, random);
					if (feral != null) {
						feral.addTag(TAG);
					}
				}
			}
			return;
		}
	}

	/** Whether any player could see {@code at}. */
	private static boolean seen(ServerLevel level, Vec3 at) {
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(at) < 96.0 * 96.0) {
				net.minecraft.world.phys.HitResult hit = level.clip(new net.minecraft.world.level.ClipContext(p.getEyePosition(), at,
					net.minecraft.world.level.ClipContext.Block.VISUAL, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
				if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
					return true;
				}
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.getLevel(Future.FUTURE);
		if (level == null || level.players().isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		if (now % SWEEP_EVERY == 0) {
			sweep(level);
		}
		if (now % PILE_EVERY == 0 && blood(level)) {
			pile(level);
		}
	}

	/** A pack's dead with nobody near go back into the dark. */
	private static void sweep(ServerLevel level) {
		java.util.Set<Zombie> seen = new java.util.HashSet<>();
		for (ServerPlayer p : level.players()) {
			seen.addAll(level.getEntitiesOfClass(Zombie.class, p.getBoundingBox().inflate(GONE_FAR + 32.0, 64.0, GONE_FAR + 32.0),
				z -> z.entityTags().contains(TAG)));
		}
		for (Zombie z : seen) {
			if (level.getNearestPlayer(z, GONE_FAR) == null) {
				z.discard();
			}
		}
	}

	/** Under a blood moon: the dead pressed at a wall under someone they want, packed thick enough, climb it. */
	private static void pile(ServerLevel level) {
		java.util.Set<Zombie> seen = new java.util.HashSet<>();
		for (ServerPlayer p : level.players()) {
			for (Zombie z : level.getEntitiesOfClass(Zombie.class, p.getBoundingBox().inflate(COUNT, 48.0, COUNT),
				z -> z.isAlive() && z.horizontalCollision && z.entityTags().contains(FutureFerals.TAG))) {
				if (!seen.add(z)) {
					continue;
				}
				LivingEntity want = z.getTarget();
				if (want == null || want.getY() - z.getY() < WANTS_ABOVE) {
					continue;
				}
				List<Zombie> packed = level.getEntitiesOfClass(Zombie.class, new AABB(z.blockPosition()).inflate(PILE_RANGE, 2.0, PILE_RANGE), Zombie::isAlive);
				if (packed.size() >= PILE) {
					Vec3 m = z.getDeltaMovement();
					z.setDeltaMovement(m.x, Math.max(m.y, CLIMB), m.z);
					z.resetFallDistance();
				}
			}
		}
	}
}
