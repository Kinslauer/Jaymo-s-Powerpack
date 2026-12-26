package com.jaymoskitchen.pw.fishing.life;

import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A fish comes to food in the water: it swims up under it, hangs there nose up among the others, each in its own place round it,
 * and darts up to nip at it now and then, the piece bobbing at each nip, until the last crumb is gone. Food lying on the bed is
 * nosed at from above. Adapted from Hands On Fishing by Pocky (MIT, licenses/hands-on-fishing).
 */
final class FeedGoal extends Goal {
	/** How far a fish notices food (blocks), how fast it comes (blocks a tick), and how long it tries (ticks). */
	static final double REACH = 12.0, COME = 0.11;
	private static final int COME_MOST = 240;
	/** How long it stays at one piece at most, and how long a fright keeps it off its food after (ticks). */
	private static final int NIBBLE_MOST = 400, WARY = 60;
	/** Ticks between nips (and up to this many more), the length of one nip, and how far up it darts. */
	private static final int NIP_EVERY = 10, NIP_MORE = 14, NIP = 5;
	private static final double NIP_UP = 0.16;
	private static final float TILT = 28.0F;
	/** The sides of a piece of food it may come to it from. */
	private static final int SIDES = 8;

	private enum Phase { COME, NIBBLE, DONE }

	private final Mob fish;
	private @Nullable ItemEntity food;
	private Phase phase = Phase.DONE;
	private float around;
	private int ticks, nextNip;

	FeedGoal(Mob fish) {
		this.fish = fish;
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
	}

	private boolean calm() {
		return fish.level().getGameTime() - FishMind.of(fish).lastStartle > WARY;
	}

	@Override
	public boolean canUse() {
		if (!FishFood.any() || !(fish.level() instanceof ServerLevel level) || fish.getRandom().nextInt(4) != 0 || !fish.isInWater()
			|| !FishMind.free(fish) || !calm()) {
			return false;
		}
		ItemEntity item = FishFood.nearest(fish, REACH);
		if (item == null || !FishLife.watched(level, item.position())) {
			return false;
		}
		// a place round it that's water and in reach: food often drifts in against a bank, with only its open side to come to
		around = fish.getRandom().nextFloat() * 360.0F;
		for (int tries = 0; !reaches(level, spot(item)); tries++) {
			if (tries >= SIDES) {
				return false;
			}
			around += 360.0F / SIDES;
		}
		food = item;
		return true;
	}

	private boolean reaches(ServerLevel level, Vec3 spot) {
		return Swim.water(level, spot) && level.clip(new ClipContext(Swim.middle(fish), spot, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, fish))
			.getType() == HitResult.Type.MISS;
	}

	@Override
	public boolean canContinueToUse() {
		return phase != Phase.DONE && food != null && !food.isRemoved() && food.isInWater() && fish.isInWater() && FishMind.free(fish) && calm();
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		if (food != null) {
			FishFood.join(fish, food);
		}
		phase = Phase.COME;
		ticks = 0;
	}

	@Override
	public void tick() {
		if (food == null) {
			return;
		}
		ticks++;
		if (ticks % 5 == 0 && !Swim.water(fish.level(), spot(food))) {
			// it has drifted in against the bank: round to its other side
			around += 360.0F / SIDES;
		}
		Vec3 spot = spot(food);
		if (phase == Phase.NIBBLE) {
			nibble(spot);
			return;
		}
		Vec3 off = spot.subtract(fish.position());
		double distance = off.length();
		if (distance < 0.3 + fish.getBbWidth() * 0.5) {
			phase = Phase.NIBBLE;
			ticks = 0;
			nextNip = 4 + fish.getRandom().nextInt(NIP_MORE);
		} else if (ticks > COME_MOST) {
			phase = Phase.DONE;
		} else {
			Swim.glide(fish, off.scale(Math.min(COME, distance) / distance), 10.0F);
		}
	}

	private void nibble(Vec3 spot) {
		int nip = ticks - nextNip;
		double lift = 0.0;
		if (nip >= 0 && nip < NIP) {
			lift = NIP_UP * Mth.sin(nip / (float) NIP * Mth.PI);
			if (nip == NIP / 2) {
				bite();
				if (food.isRemoved()) {
					phase = Phase.DONE;
					return;
				}
			}
		} else if (nip >= NIP) {
			nextNip = ticks + NIP_EVERY + fish.getRandom().nextInt(NIP_MORE);
		}
		// held by the piece as it drifts, facing it
		boolean floats = floats(food);
		Vec3 off = spot.add(0.0, floats ? lift : -lift, 0.0).subtract(fish.position());
		double length = off.length();
		Vec3 step = length > 0.12 ? off.scale(0.12 / length) : off;
		Swim.step(fish, step.multiply(0.5, 1.0, 0.5), 0.0F);
		Vec3 to = food.position().subtract(fish.position());
		if (to.horizontalDistanceSqr() > 1.0E-4) {
			Swim.face(fish, Swim.yawOf(to), 8.0F);
		}
		float tilt = TILT + (float) (lift / NIP_UP) * 12.0F;
		FishMind.tilt(fish, floats ? -tilt : tilt);
		if (ticks > NIBBLE_MOST) {
			phase = Phase.DONE;
		}
	}

	private void bite() {
		ServerLevel level = (ServerLevel) fish.level();
		if (floats(food)) {
			FishCues.nip(level, food, Swim.surface(level, food.position().subtract(0.0, 0.15, 0.0), 1), Swim.size(fish));
			food.setDeltaMovement(food.getDeltaMovement().add((fish.getRandom().nextDouble() - 0.5) * 0.04, 0.04,
				(fish.getRandom().nextDouble() - 0.5) * 0.04));
		} else {
			FishCues.crumbs(level, food);
		}
		FishFood.nip(level, fish, food);
	}

	/** Whether {@code item} is up at the top of the water (not sunk to the bed). */
	private static boolean floats(ItemEntity item) {
		return !Double.isNaN(Swim.surface(item.level(), item.position().subtract(0.0, 0.15, 0.0), 1));
	}

	/** Where it hangs to nip at {@code item}: just under the top, a little off to its own side of it; over it, on the bed. */
	private Vec3 spot(ItemEntity item) {
		Vec3 side = Swim.ahead(around).scale(0.25 + fish.getBbWidth() * 0.6);
		double top = Swim.surface(item.level(), item.position().subtract(0.0, 0.15, 0.0), 1);
		double y = Double.isNaN(top) ? item.getY() + 0.25 : top - fish.getBbHeight() - 0.12;
		return new Vec3(item.getX() + side.x, y, item.getZ() + side.z);
	}

	/** What stands between {@code mob} and {@code item}, for a test that failed. */
	static String why(Mob mob, ItemEntity item) {
		FeedGoal goal = new FeedGoal(mob);
		ServerLevel level = (ServerLevel) mob.level();
		StringBuilder sides = new StringBuilder();
		for (int i = 0; i < SIDES; i++) {
			goal.around = i * 360.0F / SIDES;
			Vec3 spot = goal.spot(item);
			sides.append(Swim.water(level, spot) ? goal.reaches(level, spot) ? 'o' : 'x' : '.');
		}
		return "nips " + FishFood.nips(item) + ", free " + FishMind.free(mob) + ", calm " + goal.calm() + ", sees it " + (FishFood.nearest(mob, REACH) == item)
			+ ", watched " + FishLife.watched(level, item.position()) + ", floats " + floats(item) + ", sides " + sides;
	}

	@Override
	public void stop() {
		FishFood.leave(fish);
		food = null;
		phase = Phase.DONE;
		FishMind.tilt(fish, 0.0F);
	}
}
