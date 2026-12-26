package com.jaymospowers.fishing;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * One of the fish of the open sky ({@link Species#cloud}): it swims in the air round the Aether's islands and in the Cloud Sea
 * as other fish swim in water ({@link CloudFishing#sky}), and anywhere else it's a fish out of water. Its weight, its hunger
 * for bait and the fight are {@link WildFish}'s.
 *
 * <p>Air has no water paths, so it swims by hand: a slow glide along a heading, rising and sinking a little, the others of its
 * school keeping to the way of the one in front, turning off before anything solid.
 */
public class CloudFish extends WildFish {
	/** How hard it glides along (blocks a tick, each tick) at its usual weight, and the share of its way it keeps a tick. */
	static final double GLIDE = 0.011, KEPT = 0.92;
	/** How often (ticks) it thinks which way to go, and how far ahead it looks (blocks). */
	private static final int THINK_EVERY = 10;
	private static final double AHEAD = 4.0;
	/** Its school is the fish of its kind this near (blocks); it closes up on one further off than this. */
	private static final double SCHOOL = 9.0, CLOSE = 3.0;

	private float heading;
	private double keeps = Double.NaN;
	/** Whether it's in its sky, as last looked, and when that was (asked many times a tick). */
	private boolean sky;
	private int looked = -100;

	public CloudFish(EntityType<? extends WildFish> type, Level level) {
		super(type, level);
		this.heading = getRandom().nextFloat() * 360.0F;
	}

	/** (None of a water fish's goals: they all find their way through water.) */
	@Override
	protected void registerGoals() {
	}

	/** In the sky it lives in. */
	public boolean inSky() {
		if (Math.abs(tickCount - looked) >= 5) {
			looked = tickCount;
			sky = CloudFishing.sky(level(), blockPosition());
		}
		return sky;
	}

	/** The open sky is its water. */
	@Override
	public boolean isInWater() {
		return super.isInWater() || inSky();
	}

	@Override
	public boolean isNoGravity() {
		return super.isNoGravity() || inSky();
	}

	@Override
	public void travel(Vec3 input) {
		if (!inSky()) {
			super.travel(input);
			return;
		}
		move(MoverType.SELF, getDeltaMovement());
		setDeltaMovement(getDeltaMovement().scale(KEPT));
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(level() instanceof ServerLevel server) || !inSky() || FishingReal.onLine(this) || FishBites.taken(this)) {
			return;
		}
		if (Double.isNaN(keeps)) {
			keeps = getY();
		}
		if ((tickCount + getId()) % THINK_EVERY == 0) {
			think(server);
		}
		double size = Mth.clamp(Math.sqrt(getBbWidth() / 0.4), 0.7, 2.0);
		float yaw = heading * Mth.DEG_TO_RAD;
		double bob = Math.sin((tickCount + getId() * 7) * 0.045) * 0.6;
		addDeltaMovement(new Vec3(-Mth.sin(yaw) * GLIDE * size, Mth.clamp((keeps + bob - getY()) * 0.004, -0.008, 0.008), Mth.cos(yaw) * GLIDE * size));
		float turned = Mth.approachDegrees(getYRot(), heading, 5.0F);
		setYRot(turned);
		setYBodyRot(turned);
		setYHeadRot(turned);
	}

	/** Which way next: off from what's ahead, else after its school, else on with a little wander. */
	private void think(ServerLevel level) {
		heading += (getRandom().nextFloat() - 0.5F) * 14.0F;
		List<CloudFish> school = level.getEntitiesOfClass(CloudFish.class, getBoundingBox().inflate(SCHOOL),
			f -> f != this && f.getType() == getType() && f.isAlive());
		CloudFish lead = null;
		for (CloudFish f : school) {
			if (f.getId() < getId() && (lead == null || f.getId() < lead.getId())) {
				lead = f;
			}
		}
		if (lead != null) {
			Vec3 to = lead.position().subtract(position());
			float want = to.horizontalDistance() > CLOSE ? (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F : lead.heading;
			heading = Mth.approachDegrees(heading, want, 40.0F);
			keeps += Mth.clamp(lead.keeps - keeps, -0.3, 0.3);
		}
		for (int tries = 0; tries < 8 && !clear(level, heading); tries++) {
			heading += tries % 2 == 0 ? 45.0F * (tries + 1) : -45.0F * (tries + 1);
		}
		if (!CloudFishing.open(level, blockPosition().below(2))) {
			keeps = getY() + 1.5;
		} else if (!CloudFishing.open(level, blockPosition().above(2))) {
			keeps = getY() - 1.5;
		}
		heading = Mth.wrapDegrees(heading);
	}

	private boolean clear(ServerLevel level, float yaw) {
		Vec3 way = new Vec3(-Mth.sin(yaw * Mth.DEG_TO_RAD), 0.0, Mth.cos(yaw * Mth.DEG_TO_RAD));
		Vec3 middle = position().add(0.0, getBbHeight() * 0.5, 0.0);
		for (double d = 1.0; d <= AHEAD + getBbWidth(); d += 1.0) {
			BlockPos at = BlockPos.containing(middle.add(way.scale(d)));
			if (!CloudFishing.open(level, at) || !CloudFishing.sky(level, at)) {
				return false;
			}
		}
		return true;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.WOOL_STEP;
	}
}
