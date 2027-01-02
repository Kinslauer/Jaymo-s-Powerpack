package com.jaymoskitchen.client.footing;

import com.geckolib.animation.AnimationProcessor;
import com.geckolib.animation.object.LoopType;
import com.geckolib.animation.state.AnimationPoint;
import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.animation.state.ControllerState;
import com.geckolib.cache.animation.Animation;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import it.unimi.dsi.fastutil.objects.Reference2DoubleOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * How fast a walking animation walks: how far it takes a foot back along the body, over how long it takes to. {@code pace}
 * is blocks a tick before the renderer's scale, while the foot isn't waiting, {@code half} the ticks each foot is on its way forward and {@code back} those on its way back; all at the
 * animation's own speed.
 */
record GeoPace(float pace, float half, float back) {
	private static final Pattern GAIT = Pattern.compile("walk|run|sprint|flee|shamble|crawl|moving|trot|gallop", Pattern.CASE_INSENSITIVE);
	/** A run if it goes round and round; played once it's a blow being made ready, which keeps its own time. */
	private static final Pattern CHARGE = Pattern.compile("charge$", Pattern.CASE_INSENSITIVE);
	private static final int LOOKS = 32;
	/** A foot that goes less than this (blocks) isn't walking. */
	private static final float LEAST = 0.08F;
	/** A foot slower than this part of the fastest for this many looks running stands and waits, which isn't how fast it walks. */
	private static final float STILL = 0.15F;
	private static final int WAITS = 5;

	/** A walk is played no slower or faster than this; its steps are made shorter or longer for the rest. */
	private static final float SLOWEST = 0.5F, FASTEST = 2.2F;

	/** How much faster or slower than it was made it's played for a body drawn at {@code scale} going at {@code speed}. */
	float rate(float speed, float scale) {
		return Math.clamp((float) Math.pow(speed / (this.pace * scale), 0.85), SLOWEST, FASTEST);
	}

	/** Its pace, or null when it isn't a walk. */
	static @Nullable GeoPace of(GeoLegs body, BakedGeoModel model, Animation animation, GeoRenderState state) {
		double length = animation.length();
		boolean gait = GAIT.matcher(animation.name()).find() || animation.loopType() == LoopType.LOOP && CHARGE.matcher(animation.name()).find();
		if (!gait || !(length > 0.1 && length < 20.0)) {
			return null;
		}
		int n = body.legs.length;
		float[][] z = new float[n][LOOKS];
		for (int k = 0; k < LOOKS; k++) {
			List<BoneSnapshot> made = new ArrayList<>();
			BoneSnapshots bones = BoneSnapshots.createForModel(model, made);
			try {
				AnimationPoint point = AnimationPoint.createFor(animation, null, LoopType.LOOP, length * k / LOOKS);
				AnimationProcessor.createBoneSnapshots(new ControllerState(point, null, -1.0, 0, false, null, state, new Reference2DoubleOpenHashMap<>()), bones);
				for (int i = 0; i < n; i++) {
					z[i][k] = GeoLegs.sole(body.legs[i], new Vector3f()).z;
				}
			} finally {
				made.forEach(BoneSnapshot::cleanup);
			}
		}
		float gone = 0.0F, fastest = 0.0F;
		for (float[] leg : z) {
			for (int k = 0; k < LOOKS; k++) {
				fastest = Math.max(fastest, step(leg, k));
			}
		}
		int back = 0, waits = 0;
		for (float[] leg : z) {
			// (from a look where it isn't waiting: a wait may run over the animation's end)
			int from = 0;
			while (from < LOOKS && Math.abs(step(leg, from)) < fastest * STILL) {
				from++;
			}
			for (int i = 1, still = 0, slow = 0; i <= LOOKS; i++) {
				float step = step(leg, from + i);
				if (step > 0.0F) {
					gone += step;
					back++;
				}
				if (Math.abs(step) < fastest * STILL) {
					still++;
					slow += step > 0.0F ? 1 : 0;
				} else {
					waits += still >= WAITS ? slow : 0;
					still = slow = 0;
				}
			}
		}
		if (back == 0 || gone / n < LEAST) {
			return null;
		}
		float tick = (float) (length * 20.0 / LOOKS);
		return new GeoPace(gone / ((back - waits) * tick), (LOOKS - (float) back / n) * tick, (float) back / n * tick);
	}

	/** How far a foot goes back along the body (blocks) from this look at it to the next: a model faces along -z, so toward +z. */
	private static float step(float[] z, int look) {
		return z[(look + 1) % LOOKS] - z[look % LOOKS];
	}
}
