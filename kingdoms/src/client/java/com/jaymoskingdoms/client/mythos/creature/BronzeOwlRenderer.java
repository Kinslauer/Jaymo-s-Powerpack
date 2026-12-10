package com.jaymoskingdoms.client.mythos.creature;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.glowwood.CreatureRenderer;
import com.jaymoskingdoms.client.glowwood.GlowLayer;
import com.jaymoskingdoms.creatures.BronzeOwl;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;

/**
 * The bronze owl in Mythos &amp; Mortals' skin. Its eyes light when it wakes (flickering as it comes to) and stay lit while it is
 * awake; asleep they are dark. (Mythos drew a halo sprite at each eye; ours lights the eyes' own pixels, cut from its skin.)
 */
public class BronzeOwlRenderer extends CreatureRenderer<BronzeOwl, BronzeOwlModel> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(JaymosKingdoms.id("bronze_owl"), "main");
	private static final Identifier SKIN = JaymosKingdoms.id("textures/entity/mythos/bronze_owl.png");
	private static final Identifier EYES = JaymosKingdoms.id("textures/entity/mythos/bronze_owl_eyes.png");

	public BronzeOwlRenderer(EntityRendererProvider.Context context) {
		super(context, new BronzeOwlModel(context.bakeLayer(LAYER)), 0.35F);
		this.addLayer(new GlowLayer<>(this, e -> EYES, e -> e.dormant() ? 0.0 : e.waking() ? ((e.tickCount / 3) % 2 == 0 ? 0.9 : 0.25) : 1.0));
	}

	@Override
	protected Identifier texture(BronzeOwl entity) {
		return SKIN;
	}

	/** Its own tumble plays instead of the vanilla topple. */
	public float getFlipDegrees() {
		return 0.0F;
	}
}
