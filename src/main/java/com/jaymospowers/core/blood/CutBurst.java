package com.jaymospowers.core.blood;

import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.wounds.SwingCuts;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01, with a Dying Light clip): "the slashes that penetrate armor or have an effect on target such as bleed
 * should show like pictured". A blade blow that bites through the armour over where it lands ({@code Blows.meetArmour})
 * or opens a bleeding cut ({@code Bleeding.open}) bursts: blood thrown off all along the line the blade cut (its angle
 * from the swing, {@link SwingCuts}), sweeping on the way the blade went, and a jet of it in long arcs from the end of the
 * cut, as a vein opened. Bigger for a harder blow. Once a tick per body, on top of the blow's ordinary spray.
 */
public final class CutBurst {
	/** Drops along the cut: this many points along it, this many drops from each, flung on with the blade this fast. */
	static final int LINE_POINTS = 8, LINE_DROPS = 2;
	static final double LINE_SPEED = 0.22, LINE_OUT = 0.08;
	/** The cut runs this many times the body's width across it. */
	static final double CUT_LENGTH = 1.1;
	/** The jet: this many drops, plus this many per point of damage, at most this many; this fast, rising this much, spread this far. */
	static final int JET_DROPS = 8, JET_MAX = 22;
	static final float JET_PER_DAMAGE = 0.8F;
	static final double JET_SPEED = 0.42, JET_RISE = 0.16, JET_SPREAD = 0.06;
	/** A thrust has no line: its jet comes back out of the hole toward the striker, this fast. */
	static final double THRUST_BACK = 0.3;

	private static final Map<LivingEntity, Long> BURST = new WeakHashMap<>();

	private CutBurst() {
	}

	/** {@code by}'s blade cut {@code target} open for {@code damage}: the burst, unless it already burst this tick. */
	public static void burst(LivingEntity target, @Nullable LivingEntity by, float damage) {
		if (!(target.level() instanceof ServerLevel level) || by == null || damage <= 0.0F || !BladeBlood.bleeds(target) || BleedOut.dry(target)
			|| BloodBurn.burning(target)) {
			return;
		}
		long now = level.getGameTime();
		synchronized (BURST) {
			Long last = BURST.put(target, now);
			if (last != null && last == now) {
				return;
			}
		}
		RandomSource random = level.getRandom();
		int color = BladeBlood.color(target);
		float scale = Mth.clamp(target.getBbWidth() / 0.6F, 0.6F, 2.0F);
		BloodParticles.Spray spray = BloodParticles.Spray.jet(color, scale * 0.9F, true);
		// the striker's frame: right and up as he sees it, toward him
		Vec3 eye = by.getEyePosition();
		Vec3 centre = target.getBoundingBox().getCenter().add(0.0, target.getBbHeight() * 0.1, 0.0);
		Vec3 toward = eye.subtract(centre);
		toward = toward.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : toward.normalize();
		Vec3 right = toward.cross(new Vec3(0.0, 1.0, 0.0));
		right = right.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
		Vec3 up = right.cross(toward).normalize();
		// the near face of the body, where the blade went in
		Vec3 face = centre.add(toward.scale(target.getBbWidth() * 0.5));
		int jet = Math.min(JET_MAX, JET_DROPS + Mth.floor(damage * JET_PER_DAMAGE));
		int angle = SwingCuts.angle(by, now);
		if (angle < 0) {
			// a thrust: the blood comes back out of the hole at him, and out the far side when it went deep
			for (int i = 0; i < jet; i++) {
				Vec3 v = toward.scale(THRUST_BACK * (0.6 + random.nextDouble() * 0.6)).add(0.0, JET_RISE * random.nextDouble(), 0.0)
					.add(jitter(random, JET_SPREAD * 2.0));
				level.sendParticles(spray, true, true, face.x, face.y, face.z, 0, v.x, v.y, v.z, 1.0);
			}
			return;
		}
		// the cut's line across the body as he sees it (0 level, a half turn at 255), and the way the blade went along it
		double a = angle / 255.0 * Math.PI;
		Vec3 line = right.scale(Math.cos(a)).add(up.scale(Math.sin(a))).normalize();
		Vec3 sweep = random.nextBoolean() ? line : line.scale(-1.0);
		double half = target.getBbWidth() * CUT_LENGTH * 0.5;
		for (int i = 0; i < LINE_POINTS; i++) {
			double t = -1.0 + 2.0 * i / (LINE_POINTS - 1);
			Vec3 at = face.add(line.scale(t * half));
			for (int k = 0; k < LINE_DROPS; k++) {
				Vec3 v = sweep.scale(LINE_SPEED * (0.5 + random.nextDouble())).add(toward.scale(LINE_OUT)).add(jitter(random, JET_SPREAD));
				level.sendParticles(spray, true, true, at.x, at.y, at.z, 0, v.x, v.y, v.z, 1.0);
			}
		}
		// the jet: long arcs thrown on from where the blade came out of the cut
		Vec3 end = face.add(sweep.scale(half));
		for (int i = 0; i < jet; i++) {
			double s = JET_SPEED * (0.55 + random.nextDouble() * 0.7);
			Vec3 v = sweep.scale(s).add(toward.scale(s * 0.35)).add(0.0, JET_RISE * (0.5 + random.nextDouble()), 0.0).add(jitter(random, JET_SPREAD));
			level.sendParticles(spray, true, true, end.x, end.y, end.z, 0, v.x, v.y, v.z, 1.0);
		}
	}

	private static Vec3 jitter(RandomSource random, double spread) {
		return new Vec3((random.nextDouble() - 0.5) * 2.0 * spread, (random.nextDouble() - 0.5) * 2.0 * spread, (random.nextDouble() - 0.5) * 2.0 * spread);
	}
}
