package com.jaymoskingdoms.client;

import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemUseAnimation;

/**
 * How far someone who drinks or eats has the thing at their mouth ({@code DrinkArmMixin} lifts the arm by it). One who is hit in the middle
 * of it has nothing in the hand from that tick on: the arm still takes its time to come down.
 */
public final class DrinkPose {
	/** This frame's {how far up (0 to 1), when that was (age in ticks), 1 for the right arm, 1 for a drink, ticks it has been at it} on its render state. */
	public static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:drink");
	/** The ticks the arm takes up and down, and how long before all of it would be gone a mob has done (a sip of its own is a little shorter). */
	private static final float RISE = 6.0F, LOWER = 6.0F, SOONER = 4.0F;
	private static final Map<LivingEntity, float[]> EASED = new WeakHashMap<>();

	private DrinkPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		ItemUseAnimation use = entity.isUsingItem() && !(state instanceof AvatarRenderState) ? entity.getUseItem().getUseAnimation() : ItemUseAnimation.NONE;
		boolean at = use == ItemUseAnimation.DRINK || use == ItemUseAnimation.EAT;
		float[] eased = EASED.get(entity);
		if (eased == null && !at) {
			if (state.getData(KEY) != null) {
				state.setData(KEY, null);
			}
			return;
		}
		if (eased == null) {
			EASED.put(entity, eased = new float[5]);
		}
		float age = entity.tickCount + partialTicks;
		if (at) {
			float ticks = entity.getTicksUsingItem(partialTicks);
			var food = entity.getUseItem().get(DataComponents.CONSUMABLE);
			eased[0] = Mth.clamp(ticks / RISE, 0.0F, 1.0F)
				* (food == null ? 1.0F : Mth.clamp((food.consumeTicks() - SOONER - ticks) / LOWER, 0.0F, 1.0F));
			eased[2] = (entity.getMainArm() == HumanoidArm.RIGHT) == (entity.getUsedItemHand() == InteractionHand.MAIN_HAND) ? 1.0F : 0.0F;
			eased[3] = use == ItemUseAnimation.DRINK ? 1.0F : 0.0F;
			eased[4] = ticks;
		} else {
			eased[0] -= Mth.clamp((age - eased[1]) / LOWER, 0.0F, 1.0F);
			if (eased[0] <= 0.0F || state.deathTime > 0.0F) {
				EASED.remove(entity);
				eased = null;
			}
		}
		if (eased != null) {
			eased[1] = age;
		}
		state.setData(KEY, eased);
	}
}
