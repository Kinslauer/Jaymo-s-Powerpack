package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.PoseTakeover;
import com.jaymoskitchen.pw.client.power.wind.CombatAnimCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The very last of a fighter's poses: a leg of a wide stance that would stand in a stair, a block or a wall is drawn in under its
 * hip ({@link StepClear}). Worked out as the model is posed for its layers, where the body is known to stand, and laid on the same
 * way each time it's drawn.
 */
public final class StepStance {
	/** What was done to the right leg and the left: moved, and turned; null for a leg left alone. */
	private record Laid(@Nullable Vector3f[] moved, @Nullable Quaternionf[] turned) {
	}

	private static final RenderStateDataKey<Laid> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:step_stance");
	private static final int MOST = 1024, LEGS = 4;
	private static final Map<Integer, StepClear.Track> TRACKS = new HashMap<>();

	private StepStance() {
	}

	public static void layers(Model<?> model, LivingEntityRenderState state, PoseStack poseStack, CameraRenderState camera) {
		state.setData(KEY, null);
		Integer id = state instanceof AvatarRenderState avatar ? Integer.valueOf(avatar.id) : state.getData(PoseTakeover.MOB_ID);
		ModelPart[] parts = id == null || state.deathTime > 0.0F || state.isBaby || state instanceof HumanoidRenderState person && person.isPassenger
			|| CombatAnimCompat.firstPersonPass(state) ? null : PoseEase.parts(model);
		if (parts == null) {
			return;
		}
		if (TRACKS.size() > MOST) {
			TRACKS.clear();
		}
		StepClear.Track track = TRACKS.computeIfAbsent(id, i -> new StepClear.Track());
		StepClear.Near near = StepClear.near(track, state, poseStack, camera);
		float passed = state.ageInTicks - track.seen;
		track.seen = state.ageInTicks;
		Laid laid = null;
		for (int i = 0; i < 2; i++) {
			ModelPart leg = parts[LEGS + i];
			Vector3f at = new Vector3f(leg.x, leg.y, leg.z);
			Quaternionf was = TrunkLean.turn(leg), turn = new Quaternionf(was);
			if (StepClear.leg(track, i, near, at, turn, BashPose.knee(state, i == 0), passed)) {
				if (laid == null) {
					laid = new Laid(new Vector3f[2], new Quaternionf[2]);
				}
				laid.moved[i] = at.sub(leg.x, leg.y, leg.z);
				laid.turned[i] = turn.mul(was.conjugate());
			}
		}
		if (laid != null) {
			state.setData(KEY, laid);
			lay(laid, parts);
		}
	}

	public static void draw(Model<?> model, Object renderState) {
		Laid laid = renderState instanceof LivingEntityRenderState state ? state.getData(KEY) : null;
		ModelPart[] parts = laid == null ? null : PoseEase.parts(model);
		if (parts != null) {
			lay(laid, parts);
		}
	}

	private static void lay(Laid laid, ModelPart[] parts) {
		for (int i = 0; i < 2; i++) {
			Vector3f moved = laid.moved[i];
			if (moved == null) {
				continue;
			}
			ModelPart leg = parts[LEGS + i];
			leg.x += moved.x;
			leg.y += moved.y;
			leg.z += moved.z;
			TrunkLean.turn(leg, new Quaternionf(laid.turned[i]).mul(TrunkLean.turn(leg)));
		}
	}
}
