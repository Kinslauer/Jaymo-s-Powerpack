package com.jaymoskingdoms.client;

import com.jaymoskingdoms.CrabLegion;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;

/** The watch paints a gold chevron across the shell after a second defence. */
public final class ShorePaint extends RenderLayer<LivingEntityRenderState, EntityModel<LivingEntityRenderState>> {
	private static final RenderStateDataKey<Boolean> PAINT = RenderStateDataKey.create(() -> "jaymoskingdoms:shore_paint");
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/shore_paint.png");
	private static final Identifier CRAB = Identifier.fromNamespaceAndPath("naturalist", "crab");

	private ShorePaint(RenderLayerParent<LivingEntityRenderState, EntityModel<LivingEntityRenderState>> parent) {
		super(parent);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (CRAB.equals(BuiltInRegistries.ENTITY_TYPE.getKey(type))) {
				helper.register(new ShorePaint((RenderLayerParent)renderer));
			}
		});
	}

	public static void extract(LivingEntity mob, LivingEntityRenderState state) {
		if (mob instanceof TamableAnimal && CRAB.equals(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()))) {
			state.setData(PAINT, !mob.isBaby() && mob.getAttachedOrElse(CrabLegion.WINS, 0) >= 2);
		}
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector collector, int light, LivingEntityRenderState state, float yaw, float pitch) {
		if (!state.isInvisible && Boolean.TRUE.equals(state.getData(PAINT))) {
			renderColoredCutoutModel(getParentModel(), TEXTURE, pose, collector, light, state, -1, 0);
		}
	}
}
