package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.core.PackWeight;
import com.jaymospowers.core.ThrowWeight;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.zfighter.incursion.Upfall.Pull;
import com.jaymospowers.power.zfighter.incursion.Upfall.Stage;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Things and small animals adrift under a falling world ({@link Upfall}). What's lying near a player comes off the ground by
 * its weight, the lightest first ({@link #carries}): dropped things, then small animals (Andy's pick: "only small animals",
 * never more than {@link #MOST_ALIVE}), dead bodies and pieces of them. It hovers higher the nearer the other world is, and
 * from the third day drifts together with whatever else is up. Under a roof it goes to the ceiling and stays there.
 * <ul>
 * <li>It's moved here, on the server: its own gravity is off ({@link #TAG}, so one saved in the air is found again) and its
 * speed is eased toward where it should hang, every few ticks.</li>
 * <li>Raiders and monsters keep their feet; what's leashed stays on its lead; what a Gravity user holds is theirs.</li>
 * <li>Dropped things never rise out of reach ({@link #REACH}), or what you drop as you die would be lost.</li>
 * </ul>
 */
final class Adrift {
	/** On whatever is up, saved with it. */
	static final String TAG = "jaymospowers_adrift";
	// ---- tuning ----
	/** How often things near players are looked over, and what's up is steered (ticks). */
	private static final int LOOK_EVERY = 10, STEER_EVERY = 5;
	/** How near a player, across and up or down (blocks), and how many can be up for each player here. */
	private static final double ACROSS = 40.0, UPRIGHT = 24.0;
	private static final int MOST = 64;
	/** No more than this many come up around a player at one look, so they lift off one after another. */
	private static final int AT_ONCE = 5;
	/** What it can carry (kilograms) as each stage begins; the last is as the worlds touch. */
	private static final double[] CARRIES = {0.0, 0.05, 1.0, 10.0, 80.0, 160.0};
	/** The heaviest animal it ever takes (kilograms): a cat or a fox, never a sheep. */
	static final double MOST_ALIVE = 10.0;
	/** How high things hang over the ground as each stage begins, and as the worlds touch (blocks). */
	private static final double[] HANGS = {0.0, 0.7, 2.5, 5.0, 9.0, 14.0};
	/** The highest a dropped thing hangs, and one on a lead. */
	static final double REACH = 2.4;
	private static final double LEASHED = 3.0;
	/** Each hangs at its own share of that, from this much up. */
	private static final double LEAST_SHARE = 0.45;
	/** This far below the open ground it's a deep cave, and nothing stirs (blocks). */
	private static final double DEEP = 24.0;
	/** How fast it rises and comes down at most (blocks a tick), and how quickly it takes that up (a share each steering). */
	private static final double RISE = 0.07, SINK = 0.1, TAKES = 0.35;
	/** How far off things draw each other, how hard, and how near is near enough (blocks; blocks a tick). */
	private static final double DRAWS = 9.0, DRAW = 0.035, CLOSE = 0.7;

	/** What's up now, on every level. */
	private static final List<Entity> UP = new ArrayList<>();

	private Adrift() {
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && !UP.contains(entity)) {
				// saved in the air: still up if the pull is, else it comes down
				if (Upfall.on(level) == null) {
					drop(entity);
				} else {
					UP.add(entity);
				}
			}
		});
	}

	static void forget() {
		UP.clear();
	}

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % STEER_EVERY == 0 && !UP.isEmpty()) {
			UP.removeIf(up -> up.isRemoved() || !(up.level() instanceof ServerLevel level) || !keeps(level, up));
			for (Entity up : List.copyOf(UP)) {
				Pull pull = Upfall.on(up.level());
				if (pull != null && !GravityPower.lifted(up)) {
					steer((ServerLevel) up.level(), up, pull, UP);
				}
			}
		}
		if (now % LOOK_EVERY != 0) {
			return;
		}
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		for (ServerPlayer player : players) {
			ServerLevel level = player.level();
			Pull pull = Upfall.on(level);
			if (pull == null || pull.left() < 1.0F || !pull.has(Stage.LEAVES) || player.isSpectator() || UP.size() >= MOST * players.size()) {
				continue;
			}
			int room = Math.min(AT_ONCE, MOST * players.size() - UP.size());
			AABB round = player.getBoundingBox().inflate(ACROSS, UPRIGHT, ACROSS);
			for (Entity entity : level.getEntities(player, round, e -> carries(e, pull) && open(level, e))) {
				if (room-- <= 0) {
					break;
				}
				lift(entity);
				UP.add(entity);
			}
		}
	}

	/** Whether {@code up} stays up; one that doesn't is let go of here. */
	private static boolean keeps(ServerLevel level, Entity up) {
		if (GravityPower.lifted(up)) {
			// a Gravity user has it; it's left to them, and gone on with once they let go
			return true;
		}
		if (!up.isNoGravity() || up.noPhysics) {
			// somebody carries it, or gave it its weight back: theirs now
			up.removeTag(TAG);
			return false;
		}
		if (up.isPassenger()) {
			drop(up);
			return false;
		}
		Pull pull = Upfall.on(level);
		if (pull != null && pull.has(Stage.LEAVES)) {
			return true;
		}
		drop(up);
		return false;
	}

	/** Its own weight is off it, and it's marked. */
	static void lift(Entity entity) {
		entity.addTag(TAG);
		entity.setNoGravity(true);
		entity.setOnGround(false);
		entity.setDeltaMovement(entity.getDeltaMovement().add(0.0, RISE * 0.5, 0.0));
		entity.needsSync = true;
	}

	/** Its weight comes back. */
	static void drop(Entity entity) {
		entity.removeTag(TAG);
		entity.setNoGravity(false);
		entity.needsSync = true;
	}

	// ---------------------------------------------------------------- what goes up

	/** The most it can carry now (kilograms). */
	static double most(Pull pull) {
		return along(CARRIES, pull);
	}

	/** One of {@code steps} (as each stage begins, and at the end), as far along as the pull is. */
	private static double along(double[] steps, Pull pull) {
		Stage stage = pull.stage();
		return Mth.lerp((double) pull.into(stage), steps[stage.ordinal()], steps[stage.ordinal() + 1]);
	}

	/** Whether {@code entity} is a thing it takes, lying or standing free, and light enough by now. */
	static boolean carries(Entity entity, Pull pull) {
		if (!pull.has(Stage.LEAVES) || !entity.isAlive() || !entity.onGround() || entity.isNoGravity() || entity.noPhysics || entity.isPassenger() || entity.isVehicle()
			|| entity.isInWater() || GravityPower.lifted(entity)) {
			return false;
		}
		if (entity instanceof ItemEntity item) {
			return !item.hasPickUpDelay() && PackWeight.stackKilograms(item.getItem()) <= most(pull);
		}
		if (entity instanceof Mob mob) {
			return pull.has(Stage.GATHERING) && !(mob instanceof Enemy) && !mob.entityTags().contains(Raids.TAG)
				&& !(mob.getNavigation() instanceof FlyingPathNavigation) && ThrowWeight.kilograms(mob) <= Math.min(MOST_ALIVE, most(pull));
		}
		return body(entity) && ThrowWeight.kilograms(entity) <= most(pull);
	}

	/** Jaymo's Kitchen's dead bodies and what comes off them. */
	private static boolean body(Entity entity) {
		Identifier id = EntityType.getKey(entity.getType());
		return id.getNamespace().equals("jaymoskitchen") && switch (id.getPath()) {
			case "corpse", "gib", "spider_leg" -> true;
			default -> false;
		};
	}

	/** Whether the pull gets to it: its own band of the world, not deep underground, and nothing holding the ground's pull there. */
	private static boolean open(ServerLevel level, Entity entity) {
		return Upfall.reaches(level, entity.getY()) && entity.getY() > ground(level, entity) - DEEP && !Upfall.held(level, entity.position());
	}

	private static double ground(ServerLevel level, Entity entity) {
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, entity.getBlockX(), entity.getBlockZ());
	}

	// ---------------------------------------------------------------- how it hangs

	/** How high {@code entity} hangs over the ground (blocks), at its own share of it. */
	static double hangs(Entity entity, Pull pull) {
		double share = LEAST_SHARE + (1.0 - LEAST_SHARE) * (Math.floorMod(entity.getId() * 37, 100) / 100.0);
		double high = along(HANGS, pull) * share * pull.left();
		if (entity instanceof ItemEntity) {
			return Math.min(high, REACH * share);
		}
		return entity instanceof Mob mob && mob.isLeashed() ? Math.min(high, LEASHED * share) : high;
	}

	/** On its way to where it hangs, and toward the others that are up near it. */
	static void steer(ServerLevel level, Entity entity, Pull pull, List<Entity> others) {
		Vec3 v = entity.getDeltaMovement(), at = entity.position();
		double to = Upfall.held(level, at) ? -1.0E3 : ground(level, entity) + hangs(entity, pull)
			// (never quite still)
			+ 0.25 * Math.sin((level.getGameTime() + entity.getId() * 13) * 0.05) * pull.left();
		double up = Mth.clamp((to - at.y) * 0.08, -SINK, RISE);
		double x = v.x * 0.9, z = v.z * 0.9;
		if (pull.has(Stage.GATHERING) && pull.left() >= 1.0F) {
			Vec3 draw = draw(entity, others);
			x += draw.x;
			z += draw.z;
		}
		entity.setDeltaMovement(x, Mth.lerp(TAKES, v.y, up), z);
		entity.resetFallDistance();
		entity.needsSync = true;
	}

	/** The way the others that are up draw it (blocks a tick). */
	private static Vec3 draw(Entity entity, List<Entity> others) {
		double x = 0.0, z = 0.0;
		int near = 0;
		for (Entity other : others) {
			if (other != entity && other.level() == entity.level() && other.distanceToSqr(entity) < DRAWS * DRAWS) {
				x += other.getX() - entity.getX();
				z += other.getZ() - entity.getZ();
				near++;
			}
		}
		if (near == 0) {
			return Vec3.ZERO;
		}
		Vec3 way = new Vec3(x / near, 0.0, z / near);
		double far = way.length();
		// (round and round each other once they're close)
		return far < CLOSE ? new Vec3(-way.z, 0.0, way.x).scale(DRAW / CLOSE) : way.scale(DRAW * Math.min(1.0, far / DRAWS + 0.3) / far);
	}
}
