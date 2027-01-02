package com.jaymospowers.client.armory;

import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.armory.BodyWeapons.Home;
import com.jaymospowers.armory.NpcHolster;
import com.jaymospowers.client.fight.HeldKinds;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * An NPC's weapon holstered while it's calm and drawn when it's roused ({@link NpcHolster}, which the server decides). Holstered,
 * the hand is drawn empty and the weapon hangs at its home on the body ({@link BodyWeaponsLayer}, after whatever else it
 * carries there). Drawing, the weapon arm reaches for it (across to the far hip, down to the near one, to the chest for a
 * pistol, up over the shoulder for anything on the back), takes it and sweeps it out ({@link #DRAW_TICKS}); holstering, the
 * arm takes it back to its home and lets it go ({@link #HOLSTER_TICKS}). A swing cuts a draw short. Only on bodies drawn as
 * humanoids; illagers keep theirs in hand.
 */
public final class NpcHolsterClient {
	// ===== the knobs ================================================================================================
	/** How long a draw and a holstering take (ticks); the share of a draw spent reaching before it's in hand, and of a holstering before it's let go. */
	static final int DRAW_TICKS = 10, HOLSTER_TICKS = 12;
	static final float DRAW_REACH = 0.3F, HOLSTER_LET_GO = 0.55F, DRAW_SWEEP_END = 0.65F;
	/** The weapon arm's reach (x raised ahead when negative, y turned in toward the chest, z lifted out), as a right-hander's. */
	static final float[] REACH_FAR_HIP = {-0.5F, 1.1F, 0.0F}, REACH_NEAR_HIP = {0.35F, -0.1F, 0.15F}, REACH_CHEST = {-1.0F, 0.9F, 0.0F},
		REACH_BACK = {-2.9F, 0.0F, -0.2F};
	/** The top of the sweep out: from a hip or the chest, and from the back. */
	static final float[] SWEEP_LOW = {-1.6F, -0.2F, 0.4F}, SWEEP_BACK = {-1.9F, 0.1F, 0.0F};
	// ================================================================================================================

	/** On a state mid-draw or mid-holstering: the weapon arm's side, where it reaches, and how far it has gone over (0-1). */
	public record Reach(boolean right, float[] angles, float weight) {
	}

	public static final RenderStateDataKey<Reach> KEY = RenderStateDataKey.create(() -> "jaymospowers:npc_holster");

	/** Each NPC drawn, by id: holstered or not when last seen, and when that last changed (game time; MIN_VALUE: never seen change). */
	private record Seen(boolean sheathed, long changed) {
	}

	private static final Int2ObjectOpenHashMap<Seen> SEEN = new Int2ObjectOpenHashMap<>();

	private NpcHolsterClient() {
	}

	/** From the humanoid mob renderer's extractRenderState, once its hands' items and arm poses are on the state. */
	public static void extract(Mob entity, HumanoidRenderState state, float partialTicks) {
		state.setData(KEY, null);
		if (state instanceof AvatarRenderState) {
			return;
		}
		boolean sheathed = NpcHolster.sheathed(entity);
		long now = entity.level().getGameTime();
		Seen seen = SEEN.get(entity.getId());
		if (seen == null || seen.sheathed() != sheathed) {
			if (SEEN.size() > 1024) {
				SEEN.clear();
			}
			// (first seen: no draw for one met already armed, or already holstered)
			seen = new Seen(sheathed, seen == null ? Long.MIN_VALUE : now);
			SEEN.put(entity.getId(), seen);
		}
		ItemStack main = entity.getMainHandItem(), off = entity.getOffhandItem();
		boolean mainHolsters = HeldKinds.holsters(entity, main), offHolsters = HeldKinds.holsters(entity, off);
		if (!mainHolsters && !offHolsters) {
			return;
		}
		float t = seen.changed() == Long.MIN_VALUE || !entity.isAlive() ? 1.0F
			: (now - seen.changed() + partialTicks) / (sheathed ? HOLSTER_TICKS : DRAW_TICKS);
		boolean swinging = state.currentSwing != null && state.swingAnimation > 0.0F;
		if (!sheathed && swinging) {
			// a blow cuts the draw short: it never costs one
			t = 1.0F;
			SEEN.put(entity.getId(), new Seen(false, Long.MIN_VALUE));
		}
		boolean moving = t >= 0.0F && t < 1.0F;
		boolean onBody = sheathed ? !moving || t >= HOLSTER_LET_GO : moving && t < DRAW_REACH;
		boolean right = entity.getMainArm() == HumanoidArm.RIGHT;
		List<ItemStack> homes = null;
		Home mainHome = null;
		if (onBody || moving) {
			List<ItemStack> shown = BodyWeapons.shown(entity);
			homes = new ArrayList<>(shown.isEmpty() ? Collections.nCopies(Home.values().length, ItemStack.EMPTY) : shown);
			mainHome = mainHolsters ? BodyWeapons.place(homes, main, entity) : null;
			Home offHome = offHolsters ? BodyWeapons.place(homes, off, entity) : null;
			if (onBody) {
				if (mainHome != null) {
					empty(state, right);
				}
				if (offHome != null) {
					empty(state, !right);
				}
				if (mainHome != null || offHome != null) {
					BodyWeaponsLayer.show(entity, state, homes);
				}
			}
		}
		if (moving && mainHome != null && !swinging && !entity.isSleeping() && !state.isPassenger) {
			state.setData(KEY, reach(sheathed, t, mainHome, right));
		}
	}

	/** The weapon arm's reach {@code t} of the way through a draw or a holstering to or from {@code home}. */
	private static Reach reach(boolean holstering, float t, Home home, boolean right) {
		float[] reach, sweep;
		switch (home) {
			case HIP_LEFT, HIP_RIGHT -> {
				// (the far hip for a right-hander is the left)
				boolean far = right == (home == Home.HIP_LEFT);
				reach = far ? REACH_FAR_HIP : REACH_NEAR_HIP;
				sweep = SWEEP_LOW;
			}
			case CHEST_LEFT, CHEST_RIGHT, SASH_LEFT, SASH_RIGHT -> {
				reach = REACH_CHEST;
				sweep = SWEEP_LOW;
			}
			default -> {
				reach = REACH_BACK;
				sweep = SWEEP_BACK;
			}
		}
		if (holstering) {
			// to the home, let go, and the arm back to its own
			float w = t < HOLSTER_LET_GO ? smooth(t / HOLSTER_LET_GO) : 1.0F - smooth((t - HOLSTER_LET_GO) / (1.0F - HOLSTER_LET_GO));
			return new Reach(right, reach, w);
		}
		if (t < DRAW_REACH) {
			return new Reach(right, reach, smooth(t / DRAW_REACH));
		}
		if (t < DRAW_SWEEP_END) {
			float k = smooth((t - DRAW_REACH) / (DRAW_SWEEP_END - DRAW_REACH));
			float[] angles = new float[3];
			for (int i = 0; i < 3; i++) {
				angles[i] = Mth.lerp(k, reach[i], sweep[i]);
			}
			return new Reach(right, angles, 1.0F);
		}
		return new Reach(right, sweep, 1.0F - smooth((t - DRAW_SWEEP_END) / (1.0F - DRAW_SWEEP_END)));
	}

	/** The {@code right} (else left) hand drawn empty, its arm hanging as an empty one. */
	private static void empty(HumanoidRenderState state, boolean right) {
		if (right) {
			state.rightHandItemState.clear();
			state.rightHandItemStack = ItemStack.EMPTY;
			state.rightArmPose = HumanoidModel.ArmPose.EMPTY;
		} else {
			state.leftHandItemState.clear();
			state.leftHandItemStack = ItemStack.EMPTY;
			state.leftArmPose = HumanoidModel.ArmPose.EMPTY;
		}
	}

	/** Right after a model is animated (for the layers, and as each model is drawn): the weapon arm's reach over its own pose. */
	public static void applyModel(Model<?> m, @Nullable Object s) {
		if (!(m instanceof HumanoidModel<?> h) || !(s instanceof LivingEntityRenderState state) || s instanceof AvatarRenderState) {
			return;
		}
		Reach reach = state.getData(KEY);
		if (reach == null || reach.weight() <= 0.0F) {
			return;
		}
		float side = reach.right() ? 1.0F : -1.0F, w = reach.weight();
		float[] a = reach.angles();
		ModelPart arm = reach.right() ? h.rightArm : h.leftArm;
		arm.xRot = Mth.lerp(w, arm.xRot, a[0]);
		arm.yRot = Mth.lerp(w, arm.yRot, -side * a[1]);
		arm.zRot = Mth.lerp(w, arm.zRot, side * a[2]);
	}

	private static float smooth(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}
}
