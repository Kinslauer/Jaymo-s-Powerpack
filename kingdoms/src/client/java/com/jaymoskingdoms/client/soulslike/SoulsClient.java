package com.jaymoskingdoms.client.soulslike;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.inhabitants.InhabitantRenderer;
import com.jaymoskingdoms.soulslike.DecayingKing;
import com.jaymoskingdoms.soulslike.FrenziedShade;
import com.jaymoskingdoms.soulslike.Moonlight;
import com.jaymoskingdoms.soulslike.OldChampion;
import com.jaymoskingdoms.soulslike.ShadowOrb;
import com.jaymoskingdoms.soulslike.Souls;
import com.jaymoskingdoms.soulslike.WitheredDemon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Soulslike Weaponry's bosses, monsters and what they throw, drawn from their own GeckoLib models: the Decaying King, the
 * Withered Demon, the Old Champion's Remains, the see-through Frenzied Shade, the shadow orb and the moonlight blades, the last
 * laid along their flight.
 */
public final class SoulsClient {
	private SoulsClient() {
	}

	public static void register() {
		// (the king's head moves only with his moves: his animations hold it)
		EntityRenderers.register(Souls.DECAYING_KING, ctx -> new InhabitantRenderer<DecayingKing>(ctx, "decaying_king", 1.0F, 1.5F, null));
		EntityRenderers.register(Souls.WITHERED_DEMON, ctx -> new InhabitantRenderer<WitheredDemon>(ctx, "withered_demon", 1.0F, 0.6F, "head"));
		EntityRenderers.register(Souls.SHADOW_ORB, OrbRenderer::new);
		EntityRenderers.register(Souls.OLD_CHAMPION, ctx -> new InhabitantRenderer<OldChampion>(ctx, "old_champion", 1.0F, 0.9F, null));
		EntityRenderers.register(Souls.FRENZIED_SHADE, ShadeRenderer::new);
		EntityRenderers.register(Souls.MOONLIGHT, ctx -> new MoonlightRenderer(ctx, "moonlight"));
		EntityRenderers.register(Souls.MOONLIGHT_WAVE, ctx -> new MoonlightRenderer(ctx, "moonlight_wave"));
	}

	static final class OrbRenderer extends GeoEntityRenderer<ShadowOrb, EntityRenderState> {
		OrbRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<ShadowOrb>(JaymosKingdoms.id("shadow_orb")));
		}
	}

	/** The Shade, whose whole skin is half see-through. */
	static final class ShadeRenderer extends InhabitantRenderer<FrenziedShade> {
		ShadeRenderer(EntityRendererProvider.Context context) {
			super(context, "frenzied_shade", 1.0F, 0.0F, null);
		}

		@Override
		public RenderType getRenderType(LivingEntityRenderState state, Identifier texture) {
			return RenderTypes.entityTranslucent(texture);
		}
	}

	/** A blade of moonlight, laid along its flight. */
	static final class MoonlightRenderer extends GeoEntityRenderer<Moonlight, EntityRenderState> {
		static final DataTicket<Float> YAW = DataTicket.create("jaymoskingdoms_moonlight_yaw", Float.class);
		static final DataTicket<Float> PITCH = DataTicket.create("jaymoskingdoms_moonlight_pitch", Float.class);

		MoonlightRenderer(EntityRendererProvider.Context context, String name) {
			super(context, new DefaultedEntityGeoModel<Moonlight>(JaymosKingdoms.id(name)));
		}

		@Override
		public void addRenderData(Moonlight blade, Void related, EntityRenderState state, float partialTick) {
			super.addRenderData(blade, related, state, partialTick);
			state.addGeckolibData(YAW, Mth.lerp(partialTick, blade.yRotO, blade.getYRot()));
			state.addGeckolibData(PITCH, Mth.lerp(partialTick, blade.xRotO, blade.getXRot()));
		}

		@Override
		public void adjustRenderPose(RenderPassInfo<EntityRenderState> info) {
			super.adjustRenderPose(info);
			PoseStack poseStack = info.poseStack();
			poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.YP.rotationDegrees(info.getOrDefaultGeckolibData(YAW, 0.0F) + 90.0F)));
			poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.ZP.rotationDegrees(info.getOrDefaultGeckolibData(PITCH, 0.0F))));
		}
	}
}
