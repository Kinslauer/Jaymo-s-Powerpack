package com.jaymoskingdoms.primal;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * An eagle's day when it's after nothing ({@link EagleMind}): it flies about its nest a while on long glides, comes back and
 * rests, folded up or on its feet, preening and looking out, and goes up again. With eggs or chicks it keeps close and rests
 * more; by night and in the rain it stays down. A bird without a nest does the same over the treetops wherever it is.
 */
final class EagleDay extends Goal implements EagleMind.Ours {
	/** How long it flies and rests (ticks, and so many more). */
	static final int FLY = 500, FLY_MORE = 700, REST = 500, REST_MORE = 900;
	/** How high over the treetops it goes (blocks), and round what it's watching: how far out, how high. */
	static final double LOW = 6.0, HIGH = 16.0, WHEEL_OUT = 5.0, WHEEL_HIGH = 7.0;
	/** The longest it tries for one spot, or to come down (ticks). */
	static final int ONE_WAY = 200, COMING_DOWN = 400;
	/** It comes in this far over where it means to land (blocks). */
	static final double OVER_IT = 9.0;
	/** It does something small at rest every so many ticks (and so many more). */
	static final int FIDGET = 100, FIDGET_MORE = 240;

	private final EagleMind mind;
	private final Mob mob;
	private int left = REST, toFidget = FIDGET, going;
	private boolean comingDown;
	private @Nullable Vec3 aim;

	EagleDay(EagleMind mind) {
		this.mind = mind;
		this.mob = mind.mob;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
	}

	@Override
	public boolean canUse() {
		return !this.mob.isBaby() && !this.mob.isVehicle() && !this.mob.isPassenger();
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		this.aim = null;
		this.comingDown = false;
		this.left = Math.max(this.left, 60);
	}

	@Override
	public void stop() {
		this.mob.getNavigation().stop();
	}

	@Override
	public void tick() {
		if (!(this.mob.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.mind.dazed()) {
			this.mind.drop();
			return;
		}
		if (this.mind.aloft()) {
			this.aloft(level);
		} else {
			this.rest(level);
		}
	}

	private boolean brooding(ServerLevel level) {
		BlockPos nest = this.mind.nest();
		return nest != null && EagleNests.brood(level, nest);
	}

	private void aloft(ServerLevel level) {
		Entity over = this.mind.wheeling();
		if (over != null) {
			this.mind.steer(this.mind.round(over.position(), WHEEL_OUT, WHEEL_HIGH), EagleMind.PACE, 0.15);
			return;
		}
		Vec3 errand = this.mind.errand();
		if (errand != null) {
			this.mind.fly(errand, EagleMind.ATTACK_PACE);
			return;
		}
		if (!this.comingDown && (--this.left <= 0 || this.mind.roosting() || this.mind.grounded())) {
			this.comingDown = true;
			this.aim = null;
			this.going = 0;
		}
		this.going++;
		if (this.comingDown) {
			this.comeDown(level);
			return;
		}
		if (this.aim == null || this.going > ONE_WAY || this.mob.position().distanceToSqr(this.aim) < 6.0) {
			double range = EagleBond.tame(this.mob) ? EagleMind.RANGE_OWNED : this.brooding(level) ? EagleMind.RANGE_BROODING : EagleMind.RANGE;
			this.aim = this.mind.somewhere(this.mind.centre(), range, LOW, HIGH);
			this.going = 0;
		}
		this.mind.fly(this.aim, EagleMind.PACE);
	}

	/** Back to the nest, or a treetop; over it first, then down onto it. */
	private void comeDown(ServerLevel level) {
		if (this.aim == null || this.going > COMING_DOWN) {
			this.aim = this.perch(level);
			this.going = 0;
		}
		double flat = this.aim.subtract(this.mob.position()).horizontalDistance();
		// (high enough to clear what stands round it: a cliff, a wall, the next tree)
		double over = level.canSeeSky(BlockPos.containing(this.aim).above()) ? OVER_IT : 1.0;
		if (flat <= 1.0 && Math.abs(this.mob.getY() - this.aim.y) < 0.5) {
			// (just over it: it lets go of the air, and settles)
			this.mind.drop();
		} else {
			this.mind.fly(flat > 1.0 ? this.aim.add(0.0, over, 0.0) : this.aim, flat > 4.0 ? EagleMind.PACE : EagleMind.PACE * 0.6);
		}
		if (this.mob.isInWater()) {
			this.aim = null;
		} else if (this.mob.onGround()) {
			this.mind.land();
			this.comingDown = false;
			this.left = REST + this.mob.getRandom().nextInt(REST_MORE);
			this.toFidget = FIDGET;
			if (this.mob.getRandom().nextInt(3) != 0) {
				this.mind.body.way(EagleBody.Way.FOLDED);
			}
		}
	}

	private Vec3 perch(ServerLevel level) {
		RandomSource random = this.mob.getRandom();
		boolean raised = EagleBond.tame(this.mob);
		BlockPos nest = raised ? null : this.mind.nest();
		if (nest != null) {
			BlockPos seat = EagleNests.seat(level, nest, this.mob);
			if (seat != null) {
				return new Vec3(seat.getX() + 0.5, seat.getY() + EagleNest.DEEP, seat.getZ() + 0.5);
			}
		}
		Vec3 centre = this.mind.centre();
		if (raised && !level.canSeeSky(BlockPos.containing(centre).above())) {
			// (indoors with its owner: down by them, not on the roof)
			return centre.add(random.nextDouble() * 3.0 - 1.5, 0.0, random.nextDouble() * 3.0 - 1.5);
		}
		Vec3 best = null;
		int out = raised ? 4 : 8;
		for (int i = 0; i < 6; i++) {
			int x = (int) Math.floor(centre.x) + random.nextInt(2 * out + 1) - out, z = (int) Math.floor(centre.z) + random.nextInt(2 * out + 1) - out;
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			if (level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty() && (best == null || y > best.y)) {
				best = new Vec3(x + 0.5, y, z + 0.5);
			}
		}
		return best != null ? best : this.mind.somewhere(centre, EagleMind.RANGE, 0.0, 1.0);
	}

	private void rest(ServerLevel level) {
		boolean roosting = this.mind.roosting() || this.mind.grounded();
		if (this.mob.isInWater() || this.mind.errand() != null || this.mind.wheeling() != null || !this.mob.onGround() && this.mob.getDeltaMovement().y < -0.3) {
			this.up();
			return;
		}
		if (!roosting && --this.left <= 0) {
			if (this.brooding(level) && this.mob.getRandom().nextInt(2) == 0) {
				this.left = REST;
			} else {
				this.up();
			}
			return;
		}
		if (roosting && this.mind.body.way() != EagleBody.Way.FOLDED) {
			this.mind.body.way(EagleBody.Way.FOLDED);
		}
		if (this.mob.tickCount % 20 == 0) {
			Player near = level.getNearestPlayer(this.mob, 12.0);
			if (near != null) {
				this.mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
			}
		}
		if (!roosting && --this.toFidget <= 0) {
			this.toFidget = FIDGET + this.mob.getRandom().nextInt(FIDGET_MORE);
			switch (this.mob.getRandom().nextInt(4)) {
				case 0 -> this.mind.body.way(this.mind.body.way() == EagleBody.Way.FOLDED ? EagleBody.Way.STANDING : EagleBody.Way.FOLDED);
				case 1 -> {
					this.mind.body.way(EagleBody.Way.STANDING);
					this.mind.body.fidget(EagleBody.Fidget.PREEN);
				}
				default -> {
					this.mind.body.way(EagleBody.Way.STANDING);
					this.mind.body.fidget(EagleBody.Fidget.LOOK_OUT);
				}
			}
		}
	}

	private void up() {
		this.mind.takeOff();
		this.left = FLY + this.mob.getRandom().nextInt(FLY_MORE);
		this.comingDown = false;
		this.aim = null;
	}
}
