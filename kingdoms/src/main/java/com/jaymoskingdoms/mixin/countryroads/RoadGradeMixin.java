package com.jaymoskingdoms.mixin.countryroads;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.profetgit.countryroads.plan.EdgePlan;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Arrays;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Grade a shallow crossing along the whole route before Country Roads splits it into chunk masks. */
@Mixin(targets = "io.github.profetgit.countryroads.plan.Planner", remap = false)
abstract class RoadGradeMixin {
	@WrapOperation(method = "plan(Lio/github/profetgit/countryroads/plan/Edge;Ljava/util/List;Z[Z)Lio/github/profetgit/countryroads/plan/EdgePlan;",
		at = @At(value = "INVOKE", target = "Lio/github/profetgit/countryroads/plan/Planner;foldBends([D[D[F[B[FIIZ)V"), require = 1)
	private void jaymoskingdoms$gradeCrossings(double[] x, double[] z, float[] y, byte[] kind, float[] pin,
			int start, int end, boolean bridgeEnds, Operation<Void> original,
			@Local(name = "ground") float[] ground, @Local(name = "water") float[] water, @Local(name = "shared") boolean[] shared) {
		original.call(x, z, y, kind, pin, start, end, bridgeEnds);
		jaymoskingdoms$grade(x, z, y, kind, pin, start, end, ground, water, shared);
	}

	@Unique
	private static void jaymoskingdoms$grade(double[] x, double[] z, float[] y, byte[] kind, float[] pin,
			int start, int end, float[] ground, float[] water, boolean[] shared) {
		float[] floor = new float[y.length];
		Arrays.fill(floor, Float.NEGATIVE_INFINITY);
		float[] ceiling = new float[y.length];
		Arrays.fill(ceiling, Float.POSITIVE_INFINITY);
		boolean crossing = false;
		for (int i = 0; i < y.length; i++) {
			if (i <= start || i >= y.length - 1 - end || shared[i] || !Float.isNaN(pin[i])
					|| (kind[i] != EdgePlan.GROUND && kind[i] != EdgePlan.CAUSEWAY)) {
				ceiling[i] = y[i];
				continue;
			}
			if (water[i] > ground[i] && water[i] - ground[i] <= 4 && y[i] < water[i] + 1) {
				floor[i] = water[i] + 1;
				crossing = true;
			}
		}
		if (!crossing) return;
		// Approach the waterline over three horizontal blocks per block of rise. Tie back into fixed decks and doors.
		for (int pass = 0; pass < 2; pass++) {
			int step = pass == 0 ? 1 : -1;
			for (int i = pass == 0 ? 1 : y.length - 2; i >= 0 && i < y.length; i += step) {
				int previous = i - step;
				float rise = (float) (Math.hypot(x[i] - x[previous], z[i] - z[previous]) / 3);
				floor[i] = Math.max(floor[i], floor[previous] - rise);
				ceiling[i] = Math.min(ceiling[i], ceiling[previous] + rise);
			}
		}
		for (int i = 0; i < y.length; i++) {
			y[i] = Math.max(y[i], Math.min(floor[i], ceiling[i]));
		}
	}
}
