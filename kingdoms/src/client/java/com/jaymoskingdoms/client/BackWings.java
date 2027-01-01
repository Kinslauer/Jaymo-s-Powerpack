package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.wings.HeldWings;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.jspecify.annotations.Nullable;

/**
 * Grown wings on a person's back ({@link HeldWings}): a {@link WornModel} with nothing on its body but them, so they ride it
 * through every pose laid over it. Which pair to draw is put on the render state under the key it's made with.
 */
final class BackWings extends WornModel {
	/** How much further out they stand over a chestplate, over a cape and over the cape of a chestplate (model pixels). */
	private static final float ARMOUR = 0.9F, CAPE = 1.3F, ARMOUR_CAPE = 1.9F;

	private final RenderStateDataKey<HeldWings.Pair> key;
	private final Worn worn;

	/** {@code glowing}: drawn in what glows on them (from both sides). */
	BackWings(Supplier<HumanoidModel<?>> wearer, RenderStateDataKey<HeldWings.Pair> key, boolean glowing) {
		this(wearer, key, new Worn(glowing));
	}

	private BackWings(Supplier<HumanoidModel<?>> wearer, RenderStateDataKey<HeldWings.Pair> key, Worn worn) {
		super(root(worn), wearer);
		this.key = key;
		this.worn = worn;
	}

	/** How much further out {@code state}'s wings stand for what's on its back (model pixels). */
	static float out(HumanoidRenderState state) {
		if (state.getData(CapeLayer.CAPE) != null) {
			return ARMOUR_CAPE;
		}
		float cape = state instanceof AvatarRenderState avatar && avatar.showCape && avatar.skin.cape() != null ? CAPE : 0.0F;
		return state.chestEquipment.isEmpty() ? cape : Math.max(cape, ARMOUR);
	}

	private static ModelPart root(Worn worn) {
		Map<String, ModelPart> parts = new HashMap<>();
		parts.put("head", new ModelPart(List.of(), new HashMap<>(Map.of("hat", empty()))));
		parts.put("body", new ModelPart(List.of(worn), new HashMap<>()));
		for (String limb : new String[] {"right_arm", "left_arm", "right_leg", "left_leg"}) {
			parts.put(limb, empty());
		}
		return new ModelPart(List.of(), parts);
	}

	private static ModelPart empty() {
		return new ModelPart(List.of(), new HashMap<>());
	}

	@Override
	public void setupAnim(HumanoidRenderState state) {
		super.setupAnim(state);
		this.worn.pair = state.getData(this.key);
		this.worn.out = out(state) / 16.0F;
	}

	/** A "cube" that draws the pair of wings in the body's space (see {@code BbModel.Baked} for why it's one of these). */
	private static final class Worn extends ModelPart.Cube {
		private HeldWings.@Nullable Pair pair;
		private final boolean glowing;
		private float out;

		Worn(boolean glowing) {
			super(0, 0, -4.0F, 0.0F, -2.0F, 8.0F, 12.0F, 4.0F, 0.0F, 0.0F, 0.0F, false, 16.0F, 16.0F, EnumSet.noneOf(net.minecraft.core.Direction.class));
			this.glowing = glowing;
		}

		@Override
		public void compile(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
			if (this.pair == null) {
				return;
			}
			PoseStack.Pose at = pose;
			if (this.out != 0.0F) {
				at = pose.copy();
				at.translate(0.0F, 0.0F, this.out);
			}
			if (this.glowing) {
				this.pair.glow(at, buffer, light, color);
			} else {
				this.pair.draw(at, buffer, light, overlay, color);
			}
		}
	}
}
