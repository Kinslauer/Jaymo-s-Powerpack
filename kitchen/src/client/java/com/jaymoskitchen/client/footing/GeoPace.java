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
 * is blocks a tick before the renderer's scale, {@code half} the ticks each foot is on its way forward and {@code back} those on its way back; all at the
 * animation's own speed.
 */
record GeoPace(float pace, float half, float back) {
	private static final Pattern GAIT = Pattern.compile("walk|run|sprint|flee|shamble|crawl|moving|charge$|trot|gallop", Pattern.CASE_INSENSITIVE);
	private static final int LOOKS = 32;
	/** A foot that goes less than this (blocks) isn't walking. */
	private static final float LEAST = 0.08F;

	/** A walk is played no slower or faster than this; its steps are made shorter or longer for the rest. */
	private static final float SLOWEST = 0.5F, FASTEST = 2.2F;

	/** How much faster or slower than it was made it's played for a body drawn at {@code scale} going at {@code speed}. */
	float rate(float speed, float scale) {
		return Math.clamp((float) Math.pow(speed / (this.pace * scale), 0.85), SLOWEST, FASTEST);
	}

	/** Its pace, or null when it isn't a walk. */
	static @Nullable GeoPace of(GeoLegs body, BakedGeoModel model, Animation animation, GeoRenderState state) {
		double length = animation.length();
		if (!GAIT.matcher(animation.name()).find() || !(length > 0.1 && length < 20.0)) {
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
		float gone = 0.0F;
		int back = 0;
		for (int i = 0; i < n; i++) {
			for (int k = 0; k < LOOKS; k++) {
				// (a model faces along -z: a foot goes back toward +z)
				float step = z[i][(k + 1) % LOOKS] - z[i][k];
				if (step > 0.0F) {
					gone += step;
					back++;
				}
			}
		}
		if (back == 0 || gone / n < LEAST) {
			return null;
		}
		float tick = (float) (length * 20.0 / LOOKS);
		return new GeoPace(gone / (back * tick), (LOOKS - (float) back / n) * tick, (float) back / n * tick);
	}
}
