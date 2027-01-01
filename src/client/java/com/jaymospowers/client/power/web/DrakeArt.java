package com.jaymospowers.client.power.web;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.geckolib.renderer.layer.builtin.TextureLayerGeoLayer;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.DrakeBody;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/**
 * Draws a drake of the Black Reef in the body it wears ({@link DrakeBody}). With Kingdoms loaded that's Raevyx, by Leon Saint (used with his
 * permission and credit): his model, animations, skin and glow as Kingdoms ships them, unedited, with our white eyes laid over
 * ({@code textures/entity/reef_drake_eyes.png}; the pale one's are amber). Without it, the Black Panther Mod's symbiote dragon (CC0 1.0,
 * {@code licenses/black-panther-mod/}) with its own glow.
 */
abstract class DrakeArt<T extends LivingEntity & GeoEntity> extends GeoEntityRenderer<T, LivingEntityRenderState> {
	/** How far past its box its wings, head and tail go at Raevyx's own size (blocks). */
	private static final double REACH = 20.0, REACH_UP = 9.0;
	private final float scale;

	DrakeArt(EntityRendererProvider.Context context, float scale, float shadow) {
		this(context, scale, shadow, false);
	}

	/** {@code pale}: the one with the black gone out of it, whose skin is paled ({@link PaleHide}) and glows nowhere but its eyes. */
	DrakeArt(EntityRendererProvider.Context context, float scale, float shadow, boolean pale) {
		super(context, DrakeBody.RAEVYX ? new Raevyx<>(pale ? PaleHide.get() : Raevyx.SKIN) : pale
			? new DefaultedEntityGeoModel<T>(JaymosPowers.id("reef_drake")).withAltTexture(JaymosPowers.id("pale_drake")) : new DefaultedEntityGeoModel<>(JaymosPowers.id("reef_drake")));
		if (DrakeBody.RAEVYX) {
			if (!pale) {
				this.withRenderLayer(new TextureLayerGeoLayer<>(this, skin("raevyx_emissive"), RenderTypes::eyes));
			}
			this.withRenderLayer(new TextureLayerGeoLayer<>(this, JaymosPowers.id("textures/entity/" + (pale ? "pale" : "reef") + "_drake_eyes.png"), RenderTypes::eyes));
		} else {
			this.withRenderLayer(AutoGlowingGeoLayer::new);
		}
		this.withScale(scale);
		this.scale = scale;
		this.shadowRadius = shadow;
	}

	static Identifier skin(String name) {
		return Identifier.fromNamespaceAndPath("jaymoskingdoms", "textures/entity/saints/raevyx/" + name + ".png");
	}

	/** It falls as it flies, not tipped over (its own movements lay it down). */
	@Override
	protected float getDeathMaxRotation(GeoRenderState state) {
		return 0.0F;
	}

	@Override
	protected AABB getBoundingBoxForCulling(T drake, float partialTicks) {
		return DrakeBody.RAEVYX ? drake.getBoundingBox().inflate(REACH * this.scale, REACH_UP * this.scale, REACH * this.scale) : super.getBoundingBoxForCulling(drake, partialTicks);
	}

	private static final class Raevyx<T extends LivingEntity & GeoEntity> extends DefaultedEntityGeoModel<T> {
		private static final Identifier SKIN = skin("raevyx");
		private final Identifier wears;

		Raevyx(Identifier wears) {
			super(Identifier.fromNamespaceAndPath("jaymoskingdoms", "saints/raevyx"));
			this.wears = wears;
		}

		@Override
		public Identifier getTextureResource(GeoRenderState state) {
			return this.wears;
		}
	}
}
