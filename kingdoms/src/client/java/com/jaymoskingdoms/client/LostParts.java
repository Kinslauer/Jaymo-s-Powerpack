package com.jaymoskingdoms.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-11, a clip): "the raised facial features dont stay connected to the head when detached".
 * <p>
 * Jaymo's Powers draws a severed head or limb as the whole body with only that part showing, put back at rest
 * ({@code Dismembered.ONLY}), and a body that lost a part without it ({@code Dismembered.MISSING}, a half split off:
 * {@code Dismembered.SPLIT}); Jaymo's Kitchen draws a corpse without the parts it lost ({@link KitchenParts}). Both do it as
 * the model is drawn, long after the layers were handed out. A layer that lays its own boxes on the head or an arm (the
 * raised faces, the Stoneborn's stones, the beast ears) saw the head still on the body in its live pose: on a headless
 * body the features stayed where the head had been, and on the severed head they sat where the head would have been
 * turned and moved, not on it.
 * <p>
 * {@link #settle} puts the layer's model the way it will be drawn for the layer's turn: a lost part hidden, a severed part
 * at rest. {@link Held#close} puts it back. Without Powers or Kitchen nothing changes.
 */
final class LostParts {
	/** Jaymo's Powers' {@code Dismember} bits (Kitchen's lost parts use the same five low ones). */
	static final int HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 4, RIGHT_SIDE = 64, LEFT_SIDE = 128, SIDES = RIGHT_SIDE | LEFT_SIDE,
		RIGHT_DIAGONAL = 256, LEFT_DIAGONAL = 512, DIAGONALS = RIGHT_DIAGONAL | LEFT_DIAGONAL;
	private static final @Nullable RenderStateDataKey<Integer> ONLY = powersKey("ONLY"), MISSING = powersKey("MISSING"),
		SPLIT = powersKey("SPLIT");
	/** Jaymo's Powers' {@code BloodSettings.streamerSafe()}: living bodies are drawn whole. */
	private static final @Nullable MethodHandle STREAMER_SAFE = streamerSafeHandle();
	private static final Held NONE = new Held();

	private LostParts() {
	}

	/** What {@link #settle} changed on a model, put back by {@link #close}. */
	static final class Held implements AutoCloseable {
		private final List<ModelPart> parts = new ArrayList<>(4);
		private final List<PartPose> poses = new ArrayList<>(4);
		private final List<Boolean> shown = new ArrayList<>(4);

		private void keep(ModelPart part) {
			this.parts.add(part);
			this.poses.add(part.storePose());
			this.shown.add(part.visible);
		}

		@Override
		public void close() {
			for (int i = 0; i < this.parts.size(); i++) {
				ModelPart part = this.parts.get(i);
				part.loadPose(this.poses.get(i));
				part.visible = this.shown.get(i);
			}
		}
	}

	/**
	 * {@code model}'s head, arms and trunk set for {@code state} as they will be drawn: a part the body lost hidden; on a
	 * severed piece only what came off with it shown, at rest (its trunk hidden, so nothing on the body comes along).
	 */
	static Held settle(HumanoidModel<?> model, EntityRenderState state) {
		Integer only = get(ONLY, state);
		if (only != null) {
			int whole;
			if ((only & SIDES) != 0) {
				// a half split head to toe: its arm comes whole, its half of the head is cut down the middle (nothing raised on it)
				whole = (only & RIGHT_SIDE) != 0 ? RIGHT_ARM : LEFT_ARM;
			} else if ((only & DIAGONALS) != 0) {
				// a piece cut off from shoulder to hip: the head and that arm
				whole = HEAD | ((only & RIGHT_DIAGONAL) != 0 ? RIGHT_ARM : 0) | ((only & LEFT_DIAGONAL) != 0 ? LEFT_ARM : 0);
			} else {
				whole = only & (HEAD | RIGHT_ARM | LEFT_ARM);
			}
			// a lone part is drawn straightened out; a cut piece just at rest (Dismembered#hide)
			boolean straight = (only & (SIDES | DIAGONALS)) == 0;
			Held held = new Held();
			place(held, model.head, (whole & HEAD) != 0, straight);
			place(held, model.rightArm, (whole & RIGHT_ARM) != 0, straight);
			place(held, model.leftArm, (whole & LEFT_ARM) != 0, straight);
			hide(held, model.body);
			return held;
		}
		int lost = KitchenParts.missing(state) & (HEAD | RIGHT_ARM | LEFT_ARM);
		if (!streamerSafe()) {
			Integer missing = get(MISSING, state);
			if (missing != null) {
				lost |= missing & (HEAD | RIGHT_ARM | LEFT_ARM);
			}
			Integer split = get(SPLIT, state);
			if (split != null) {
				int side = split & SIDES;
				if (side != 0 && side != SIDES) {
					// the half that's left: its head is cut down the middle, the other side's arm went with the half
					lost |= HEAD | (side == RIGHT_SIDE ? RIGHT_ARM : LEFT_ARM);
				}
				if ((split & DIAGONALS) != 0) {
					lost |= HEAD | ((split & RIGHT_DIAGONAL) != 0 ? RIGHT_ARM : 0) | ((split & LEFT_DIAGONAL) != 0 ? LEFT_ARM : 0);
				}
			}
		}
		if (lost == 0) {
			return NONE;
		}
		Held held = new Held();
		if ((lost & HEAD) != 0) {
			hide(held, model.head);
		}
		if ((lost & RIGHT_ARM) != 0) {
			hide(held, model.rightArm);
		}
		if ((lost & LEFT_ARM) != 0) {
			hide(held, model.leftArm);
		}
		return held;
	}

	private static void place(Held held, ModelPart part, boolean shown, boolean straight) {
		held.keep(part);
		if (!shown) {
			part.visible = false;
			return;
		}
		part.resetPose();
		if (straight) {
			part.xRot = 0.0F;
			part.yRot = 0.0F;
			part.zRot = 0.0F;
		}
	}

	private static void hide(Held held, ModelPart part) {
		held.keep(part);
		part.visible = false;
	}

	private static @Nullable Integer get(@Nullable RenderStateDataKey<Integer> key, EntityRenderState state) {
		return key == null ? null : state.getData(key);
	}

	private static boolean streamerSafe() {
		if (STREAMER_SAFE == null) {
			return false;
		}
		try {
			return (boolean) STREAMER_SAFE.invokeExact();
		} catch (Throwable e) {
			return false;
		}
	}

	@SuppressWarnings("unchecked")
	private static @Nullable RenderStateDataKey<Integer> powersKey(String field) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return null;
		}
		try {
			return (RenderStateDataKey<Integer>) Class.forName("com.jaymospowers.client.Dismembered").getField(field).get(null);
		} catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
			return null;
		}
	}

	private static @Nullable MethodHandle streamerSafeHandle() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return null;
		}
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.blood.BloodSettings"), "streamerSafe",
				MethodType.methodType(boolean.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}
}
