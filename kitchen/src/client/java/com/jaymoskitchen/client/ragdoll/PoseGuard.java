package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.JaymosKitchen;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.jspecify.annotations.Nullable;

/**
 * What happens when a pose of ours throws on a body it wasn't made for (a mod's model with its parts somewhere else, a resource
 * pack's): that body is drawn as the game has it, in that frame, and the game goes on. Said once in the log for each kind of body.
 * Only our own drawing is called from inside these: an error in anybody else's goes on its way.
 */
public final class PoseGuard {
	private static final Set<String> TOLD = new HashSet<>();
	/** The stack as it was before a turn of ours (only the render thread draws). */
	private static final PoseStack.Pose BEFORE = new PoseStack.Pose();

	private PoseGuard() {
	}

	/** Right before a turn of ours: what {@link #turned} puts back. */
	public static void before(PoseStack stack) {
		BEFORE.set(stack.last());
	}

	/** A turn of the whole body threw: the stack as it was. */
	public static void turned(Throwable e, @Nullable Object state, PoseStack stack) {
		stack.last().set(BEFORE);
		failed(e, state);
	}

	/** Our limbs threw on a model the game has animated: animated again, without us. */
	public static void posed(Throwable e, Model<?> model, @Nullable Object state) {
		failed(e, state);
		LimbSplitter.rest(model.root());
		LimbSplitter.rest(RiseFloor.top(model.root()));
		again(model, state);
	}

	@SuppressWarnings("unchecked")
	private static <S> void again(Model<S> model, @Nullable Object state) {
		model.setupAnim((S) state);
	}

	/** Anything of ours threw: nothing of ours is drawn on that body in this frame any more. */
	public static void failed(Throwable e, @Nullable Object state) {
		RobeHem.back();
		String kind = "the view";
		if (state instanceof EntityRenderState body) {
			body.setData(RagdollPose.KEY, null);
			body.setData(LimpMobs.PLACE, null);
			body.setData(RisePose.KEY, null);
			BalanceDraw.leave(body);
			kind = String.valueOf(body.entityType);
		}
		if (TOLD.add(kind)) {
			JaymosKitchen.LOGGER.error("Our pose of {} failed: it's drawn as the game has it", kind, e);
		}
	}
}
