package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;

/**
 * Your own two legs in the legs form and up on the six legs: not drawn (and no leggings or boots on them, Andy's pick l3),
 * on every model posed for you (your skin, clothes, MCA's look), while the nanites' tail ({@link NaniteTail}), the six legs
 * or a change between them stands in for them.
 */
public final class NaniteLegs {
	private NaniteLegs() {
	}

	/** On the render state: 0 your own legs, {@link #LEGS} the tail (or a change to or from it), {@link #RISEN} up on the six legs. */
	public static final int LEGS = 1, RISEN = 2;

	/** Leg parts hidden for a player in the legs form, to show again on the next model posed for someone else. */
	private static final Set<ModelPart> HIDDEN = Collections.newSetFromMap(new WeakHashMap<>());

	/** What this player's legs are right now, for the render state (0 when their own). */
	public static int of(final net.minecraft.world.entity.player.Player player) {
		if (!NaniteTail.hidesLegs(player)) {
			return 0;
		}
		return NaniteTail.risen(player) ? RISEN : LEGS;
	}

	/**
	 * After any humanoid model is posed: for a player in the legs form, its two legs aren't drawn (the tail or the six legs stand in);
	 * for anyone else, legs this hid before are shown again.
	 */
	public static void hideLegs(final HumanoidModel<?> model, final HumanoidRenderState state) {
		final Integer legs = state instanceof FabricRenderState data ? data.getData(CloudRegistry.LEGS) : null;
		if (legs != null && legs != 0) {
			model.leftLeg.visible = false;
			model.rightLeg.visible = false;
			HIDDEN.add(model.leftLeg);
			HIDDEN.add(model.rightLeg);
		} else {
			if (HIDDEN.remove(model.leftLeg)) {
				model.leftLeg.visible = true;
			}
			if (HIDDEN.remove(model.rightLeg)) {
				model.rightLeg.visible = true;
			}
		}
	}
}
