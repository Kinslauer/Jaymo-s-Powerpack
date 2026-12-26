package com.jaymoskitchen.pw.fishing.life;

import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A fish leaps: it rushes up and breaks out of the water in a short arc, a ring and spray where it leaves and where it falls back.
 * Rare, more often a hunter. The whole arc is flown in advance, block by block, so a fish never leaps onto a bank or into a wall.
 * Adapted from Hands On Fishing by Pocky (MIT, licenses/hands-on-fishing).
 */
final class LeapGoal extends Goal {
	/** On average a fish leaps once in this many ticks at a liveliness of 1, a hunter in this many; none again for this long. */
	private static final int EVERY = 14000, HUNTER_EVERY = 4500, REST = 2400;
	/** Only one leap in a level this often (ticks). */
	private static final int LEVEL_EVERY = 40;
	/** How deep it may be (blocks), how fast it rushes up and for how long at most (ticks), and how long it may be in the air. */
	private static final int REACH = 3, RUSH_MOST = 14, AIR_MOST = 40;
	private static final double RUSH = 0.22;
	/** A mob's way out of water: gravity, and what is kept of its speed each tick. */
	private static final double GRAVITY = 0.08, AIR_UP = 0.98, AIR_ON = 0.91, WATER_KEEP = 0.9;
	/** How much water it must have on ahead of where it comes down (blocks). */
	private static final double ROOM = 1.4;
	private static final float[] TURNS = {0.0F, 35.0F, -35.0F, 70.0F, -70.0F, 120.0F, -120.0F, 180.0F};
	/** Fallen back in, it shoots on down along its fall and slows: how long (ticks), and how much speed it keeps each tick. */
	private static final int SINK = 16;
	private static final double SINK_KEEP = 0.86;

	private static long nextInLevel;

	private enum Phase { RUSH, AIR, SINK, DONE }

	private final Mob fish;
	private final int every;
	private Phase phase = Phase.DONE;
	private Vec3 launch = Vec3.ZERO, kick = Vec3.ZERO, sink = Vec3.ZERO;
	private double surface;
	private int ticks;

	LeapGoal(Mob fish, boolean hunter) {
		this.fish = fish;
		this.every = hunter ? HUNTER_EVERY : EVERY;
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
	}

	@Override
	public boolean canUse() {
		if (!(fish.level() instanceof ServerLevel level) || fish.getRandom().nextFloat() >= Liveliness.of(level) / reducedTickDelay(every)) {
			return false;
		}
		FishMind mind = FishMind.of(fish);
		long now = level.getGameTime();
		// (a world's clock can be set back: then the wait means nothing)
		boolean soon = now < nextInLevel && nextInLevel - now <= LEVEL_EVERY;
		if (soon || now < mind.nextLeap || mind.startled(now) || !fish.isInWater() || !FishMind.free(fish)
			|| !FishLife.watched(level, fish.position())) {
			return false;
		}
		surface = Swim.surface(level, fish.position(), REACH);
		return !Double.isNaN(surface) && plan(level);
	}

	/** Finds a way to leap (ahead first) whose whole arc is clear and ends in deep enough water. */
	private boolean plan(ServerLevel level) {
		float size = Math.min(Swim.size(fish), 2.0F);
		double up = 0.38 + 0.04 * size + fish.getRandom().nextDouble() * 0.05;
		double on = 0.2 + 0.03 * size;
		for (float turn : TURNS) {
			Vec3 ahead = Swim.ahead(fish.getYRot() + turn);
			Vec3 start = new Vec3(fish.getX() + ahead.x * 0.3, surface - fish.getBbHeight() - 0.05, fish.getZ() + ahead.z * 0.3);
			Vec3 velocity = ahead.scale(on).add(0.0, up, 0.0);
			if (Swim.water(level, start.add(0.0, fish.getBbHeight() * 0.5, 0.0)) && clear(level, start, velocity)) {
				launch = start;
				kick = velocity;
				return true;
			}
		}
		return false;
	}

	/**
	 * Flies the arc from {@code start} as the game will (wet till the whole of it is over the top): clear of every block on the way,
	 * down into water at least a block and a half deep, and with water on ahead for it to run on into, never up on a bank.
	 */
	private boolean clear(ServerLevel level, Vec3 start, Vec3 velocity) {
		Vec3 at = start, speed = velocity, on = velocity.multiply(1.0, 0.0, 1.0).normalize();
		AABB body = fish.getBoundingBox().move(fish.position().reverse());
		boolean out = false;
		for (int tick = 0; tick < AIR_MOST; tick++) {
			boolean wet = at.y < surface;
			at = at.add(speed);
			if (!level.noCollision(fish, body.move(at))) {
				return false;
			}
			if (at.y >= surface) {
				out = true;
			} else if (out) {
				Vec3 under = new Vec3(at.x, surface - 0.5, at.z);
				return Swim.water(level, under) && Swim.water(level, under.subtract(0.0, 1.0, 0.0)) && Swim.water(level, under.add(on.scale(ROOM * 0.5)))
					&& Swim.water(level, under.add(on.scale(ROOM)));
			}
			speed = wet ? speed.scale(WATER_KEEP) : new Vec3(speed.x * AIR_ON, (speed.y - GRAVITY) * AIR_UP, speed.z * AIR_ON);
		}
		return false;
	}

	@Override
	public boolean canContinueToUse() {
		return phase != Phase.DONE && FishMind.free(fish);
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		nextInLevel = fish.level().getGameTime() + LEVEL_EVERY;
		phase = Phase.RUSH;
		ticks = 0;
	}

	@Override
	public void tick() {
		ticks++;
		ServerLevel level = (ServerLevel) fish.level();
		switch (phase) {
			case RUSH -> {
				Vec3 off = launch.subtract(fish.position());
				double distance = off.length();
				if (distance >= 0.25 && ticks <= RUSH_MOST) {
					Swim.glide(fish, off.scale(Math.min(RUSH, distance) / distance), 30.0F);
				} else if (distance > 0.8) {
					// it couldn't get there: no leap from the wrong place
					phase = Phase.DONE;
				} else {
					fish.setPos(launch.x, launch.y, launch.z);
					Swim.glide(fish, kick, 180.0F);
					fish.needsSync = true;
					FishCues.leap(level, launch, surface, Swim.size(fish), true);
					phase = Phase.AIR;
					ticks = 0;
				}
			}
			case AIR -> {
				// sent every tick while it flies, so the arc is drawn whole
				fish.needsSync = true;
				FishMind.tilt(fish, Swim.pitchOf(fish.getDeltaMovement()));
				if (ticks > 3 && fish.isInWater()) {
					double in = Swim.surface(level, fish.position(), 2);
					if (!Double.isNaN(in)) {
						FishCues.leap(level, fish.position(), in, Swim.size(fish), false);
					}
					Vec3 fall = fish.getDeltaMovement();
					sink = Swim.ahead(fish.getYRot()).scale(Math.clamp(fall.horizontalDistance(), 0.06, 0.16))
						.add(0.0, Math.max(fall.y, -0.2), 0.0);
					phase = Phase.SINK;
					ticks = 0;
				} else if (ticks > AIR_MOST) {
					phase = Phase.DONE;
				}
			}
			case SINK -> {
				Vec3 step = sink;
				if (!Swim.water(level, Swim.middle(fish).add(step).subtract(0.0, 0.3, 0.0))) {
					// the bed or a bank: it levels out instead of striking it
					step = new Vec3(step.x * 0.5, 0.0, step.z * 0.5);
				}
				Swim.glide(fish, step, 8.0F);
				sink = sink.scale(SINK_KEEP);
				if (ticks >= SINK || fish.horizontalCollision) {
					phase = Phase.DONE;
				}
			}
			case DONE -> {
			}
		}
	}

	@Override
	public void stop() {
		FishMind.of(fish).nextLeap = fish.level().getGameTime() + REST + fish.getRandom().nextInt(REST);
		phase = Phase.DONE;
		FishMind.tilt(fish, 0.0F);
	}
}
