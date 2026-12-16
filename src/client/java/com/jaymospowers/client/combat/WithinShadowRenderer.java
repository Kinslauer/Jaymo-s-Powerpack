package com.jaymospowers.client.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.within.WithinShadow;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

/**
 * The Within's grey figure ({@link WithinShadow}): a faceless grey person on the player's shape, wearing and holding what
 * it's given (a calling's clothes and arms, the weapon of your string). The skin is our own (tools/gen_within_shadow_skin.py).
 * It is drawn grey all over like every Within opponent ({@link WithinFoeLook}).
 */
public class WithinShadowRenderer extends HumanoidMobRenderer<WithinShadow, HumanoidRenderState, HumanoidModel<HumanoidRenderState>> {
	static final Identifier SKIN = JaymosPowers.id("textures/entity/within_shadow.png");

	public WithinShadowRenderer(EntityRendererProvider.Context context) {
		super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
		this.addLayer(new HumanoidArmorLayer<>(this, ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), HumanoidModel::new),
			context.getEquipmentRenderer()));
	}

	@Override
	public HumanoidRenderState createRenderState() {
		return new HumanoidRenderState();
	}

	@Override
	public Identifier getTextureLocation(HumanoidRenderState state) {
		return SKIN;
	}
}
