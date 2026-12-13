package com.jaymoskingdoms.client.soulslike;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.inhabitants.InhabitantRenderer;
import com.jaymoskingdoms.soulslike.DarkSorcerer;
import com.jaymoskingdoms.soulslike.DecayingKing;
import com.jaymoskingdoms.soulslike.FrenziedShade;
import com.jaymoskingdoms.soulslike.Moonlight;
import com.jaymoskingdoms.soulslike.OldChampion;
import com.jaymoskingdoms.soulslike.Remnant;
import com.jaymoskingdoms.soulslike.ReturningKnight;
import com.jaymoskingdoms.soulslike.ShadowOrb;
import com.jaymoskingdoms.soulslike.Souls;
import com.jaymoskingdoms.soulslike.WitheredDemon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;

/**
 * Soulslike Weaponry's bosses, monsters and what they throw, drawn from their own GeckoLib models: the Decaying King, the
 * Withered Demon, the Old Champion's Remains, the see-through Frenzied Shade, the shadow orb and the moonlight blades (the last
 * laid along their flight), and the Returning Knight; his Remnants (see-through) and Dark Sorcerers are men's bodies in their
 * old skins.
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
		EntityRenderers.register(Souls.RETURNING_KNIGHT, ctx -> new InhabitantRenderer<ReturningKnight>(ctx, "returning_knight", 1.0F, 1.5F, null));
		EntityRenderers.register(Souls.REMNANT, ctx -> new BodyRenderer<Remnant>(ctx, "remnant", true));
		EntityRenderers.register(Souls.DARK_SORCERER, ctx -> new BodyRenderer<DarkSorcerer>(ctx, "dark_sorcerer", false));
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

	/** A man's body in one of the old mod's 64 by 64 skins (armour drawn in), what it holds in its hands, maybe see-through. */
	static final class BodyRenderer<T extends Mob> extends HumanoidMobRenderer<T, HumanoidRenderState, HumanoidModel<HumanoidRenderState>> {
		private final Identifier texture;
		private final boolean seeThrough;

		BodyRenderer(EntityRendererProvider.Context context, String name, boolean seeThrough) {
			super(context, new HumanoidModel<>(LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 64).bakeRoot()), 0.5F);
			this.texture = JaymosKingdoms.id("textures/entity/" + name + ".png");
			this.seeThrough = seeThrough;
			this.addLayer(new ItemInHandLayer<>(this));
		}

		@Override
		public HumanoidRenderState createRenderState() {
			return new HumanoidRenderState();
		}

		@Override
		public Identifier getTextureLocation(HumanoidRenderState state) {
			return this.texture;
		}

		@Override
		protected @Nullable RenderType getRenderType(HumanoidRenderState state, boolean bodyVisible, boolean forceTransparent, boolean glowing) {
			if (this.seeThrough && bodyVisible && !forceTransparent) {
				return RenderTypes.entityTranslucent(this.texture);
			}
			return super.getRenderType(state, bodyVisible, forceTransparent, glowing);
		}
	}
}
