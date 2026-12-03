package com.jaymoskingdoms.client;

import com.jaymoskingdoms.HandInHand;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;

/**
 * Hand in hand ({@link HandInHand}): the arm that holds a hand hangs a little forward and out toward the other, steady
 * rather than swinging. An arm holding an open umbrella up stays as it is (Andy: "they can use umbrellas while you hold
 * hands").
 */
public final class HandHoldPose {
	static final RenderStateDataKey<Integer> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:hand_in_hand");
	/** The held arm: a touch forward, out to the side (radians). */
	static final float FORWARD = -0.2F, OUT = 0.3F;
	private static final TagKey<Item> UMBRELLAS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("jaymospowers", "umbrellas"));

	private HandHoldPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		Integer arms = entity.getAttached(HandInHand.HAND);
		state.setData(KEY, arms == null || arms == 0 ? null : arms);
	}

	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m)) {
			return;
		}
		Integer arms = living.getData(KEY);
		if (arms == null) {
			return;
		}
		HumanoidRenderState h = state instanceof HumanoidRenderState hs ? hs : null;
		if ((arms & HandInHand.RIGHT) != 0 && (h == null || !open(h.rightHandItemStack))) {
			hold(m.rightArm, 1.0F);
		}
		if ((arms & HandInHand.LEFT) != 0 && (h == null || !open(h.leftHandItemStack))) {
			hold(m.leftArm, -1.0F);
		}
	}

	private static void hold(ModelPart arm, float side) {
		arm.xRot = FORWARD;
		arm.yRot = 0.0F;
		arm.zRot = side * OUT;
	}

	private static boolean open(ItemStack stack) {
		CustomModelData data = stack == null || stack.isEmpty() || !stack.is(UMBRELLAS) ? null : stack.get(DataComponents.CUSTOM_MODEL_DATA);
		return data != null && Boolean.TRUE.equals(data.getBoolean(0));
	}
}
