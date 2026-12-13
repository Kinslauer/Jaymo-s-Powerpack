package com.jaymoskingdoms.client.soulslike;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.inhabitants.InhabitantRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.jaymoskingdoms.soulslike.DarkSorcerer;
import com.jaymoskingdoms.soulslike.DayStalker;
import com.jaymoskingdoms.soulslike.DecayingKing;
import com.jaymoskingdoms.soulslike.FlamePillar;
import com.jaymoskingdoms.soulslike.MoltenMetal;
import com.jaymoskingdoms.soulslike.FrenziedShade;
import com.jaymoskingdoms.soulslike.Moonlight;
import com.jaymoskingdoms.soulslike.OldChampion;
import com.jaymoskingdoms.soulslike.Remnant;
import com.jaymoskingdoms.soulslike.ReturningKnight;
import com.jaymoskingdoms.soulslike.ShadowOrb;
import com.jaymoskingdoms.soulslike.Souls;
import com.jaymoskingdoms.soulslike.SunFireball;
import com.jaymoskingdoms.soulslike.Warmth;
import com.jaymoskingdoms.soulslike.WitheredDemon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;

/**
 * Soulslike Weaponry's bosses, monsters and what they throw, drawn from their own GeckoLib models: the Decaying King, the
 * Withered Demon, the Old Champion's Remains, the see-through Frenzied Shade, the shadow orb and the moonlight blades (the last
 * laid along their flight), and the Returning Knight; his Remnants (see-through) and Dark Sorcerers are men's bodies in their
 * old skins. The Day Stalker and his Warmths are see-through; his flame pillars, molten metal and swelling sun glow and
 * grow with their size, and his sunlight blades are moonlight's, turned about their flight as he threw them.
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
		EntityRenderers.register(Souls.DAY_STALKER, StalkerRenderer::new);
		EntityRenderers.register(Souls.WARMTH, WarmthRenderer::new);
		EntityRenderers.register(Souls.FLAME_PILLAR, PillarRenderer::new);
		EntityRenderers.register(Souls.MOLTEN_METAL, MetalRenderer::new);
		EntityRenderers.register(Souls.SUN_FIREBALL, SunRenderer::new);
		EntityRenderers.register(Souls.AIR_COMBUSTION, NoopRenderer::new);
		EntityRenderers.register(Souls.SUNLIGHT, ctx -> new MoonlightRenderer(ctx, "sunlight"));
		EntityRenderers.register(Souls.SUNLIGHT_BIG, ctx -> new MoonlightRenderer(ctx, "sunlight_big"));
		EntityRenderers.register(Souls.SUNLIGHT_WAVE, ctx -> new MoonlightRenderer(ctx, "sunlight_wave"));
	}

	/** The Day Stalker: see-through, falling by his own death animation. */
	static final class StalkerRenderer extends InhabitantRenderer<DayStalker> {
		StalkerRenderer(EntityRendererProvider.Context context) {
			super(context, "day_stalker", 1.0F, 1.0F, null);
		}

		@Override
		public RenderType getRenderType(LivingEntityRenderState state, Identifier texture) {
			return RenderTypes.entityTranslucent(texture);
		}

		@Override
		protected float getDeathMaxRotation(GeoRenderState state) {
			return 0.0F;
		}
	}

	static final class WarmthRenderer extends InhabitantRenderer<Warmth> {
		WarmthRenderer(EntityRendererProvider.Context context) {
			super(context, "warmth", 1.0F, 0.0F, null);
		}

		@Override
		public RenderType getRenderType(LivingEntityRenderState state, Identifier texture) {
			return RenderTypes.entityTranslucent(texture);
		}

		@Override
		protected int getBlockLightLevel(Warmth warmth, BlockPos pos) {
			return 15;
		}
	}

	static final DataTicket<Float> SIZE = DataTicket.create("jaymoskingdoms_souls_size", Float.class);
	static final DataTicket<Float> HEIGHT = DataTicket.create("jaymoskingdoms_souls_height", Float.class);

	/** A flame pillar: glowing, see-through, as wide as it burns (its model is made for a radius of 1.85). */
	static final class PillarRenderer extends GeoEntityRenderer<FlamePillar, EntityRenderState> {
		static final float MODEL_RADIUS = 1.85F;

		PillarRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<FlamePillar>(JaymosKingdoms.id("flame_pillar")));
		}

		@Override
		public void addRenderData(FlamePillar pillar, Void related, EntityRenderState state, float partialTick) {
			super.addRenderData(pillar, related, state, partialTick);
			state.addGeckolibData(SIZE, pillar.radius() / MODEL_RADIUS);
		}

		@Override
		public void adjustRenderPose(RenderPassInfo<EntityRenderState> info) {
			super.adjustRenderPose(info);
			float s = info.getOrDefaultGeckolibData(SIZE, 1.0F);
			info.poseStack().scale(s, s, s);
		}

		@Override
		public RenderType getRenderType(EntityRenderState state, Identifier texture) {
			return RenderTypes.entityTranslucent(texture);
		}

		@Override
		protected int getBlockLightLevel(FlamePillar pillar, BlockPos pos) {
			return 15;
		}
	}

	/** A pool of molten metal, glowing, as wide and deep as it lies. */
	static final class MetalRenderer extends GeoEntityRenderer<MoltenMetal, EntityRenderState> {
		MetalRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<MoltenMetal>(JaymosKingdoms.id("molten_metal")));
		}

		@Override
		public void addRenderData(MoltenMetal metal, Void related, EntityRenderState state, float partialTick) {
			super.addRenderData(metal, related, state, partialTick);
			state.addGeckolibData(SIZE, metal.width());
			state.addGeckolibData(HEIGHT, metal.height() + 0.8F);
		}

		@Override
		public void adjustRenderPose(RenderPassInfo<EntityRenderState> info) {
			super.adjustRenderPose(info);
			float w = info.getOrDefaultGeckolibData(SIZE, 1.0F);
			info.poseStack().scale(w, info.getOrDefaultGeckolibData(HEIGHT, 1.0F), w);
		}

		@Override
		public RenderType getRenderType(EntityRenderState state, Identifier texture) {
			return RenderTypes.entityTranslucent(texture);
		}

		@Override
		protected int getBlockLightLevel(MoltenMetal metal, BlockPos pos) {
			return 15;
		}
	}

	/** The Day Stalker's fireballs and swelling sun, as big as they've grown. */
	static final class SunRenderer extends GeoEntityRenderer<SunFireball, EntityRenderState> {
		SunRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<SunFireball>(JaymosKingdoms.id("sun_fireball")));
		}

		@Override
		public void addRenderData(SunFireball ball, Void related, EntityRenderState state, float partialTick) {
			super.addRenderData(ball, related, state, partialTick);
			state.addGeckolibData(SIZE, ball.radius());
		}

		@Override
		public void adjustRenderPose(RenderPassInfo<EntityRenderState> info) {
			super.adjustRenderPose(info);
			float s = info.getOrDefaultGeckolibData(SIZE, 1.0F);
			info.poseStack().scale(s, s, s);
		}

		@Override
		public RenderType getRenderType(EntityRenderState state, Identifier texture) {
			return RenderTypes.entityTranslucent(texture);
		}

		@Override
		protected int getBlockLightLevel(SunFireball ball, BlockPos pos) {
			return 15;
		}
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
		static final DataTicket<Float> ROLL = DataTicket.create("jaymoskingdoms_moonlight_roll", Float.class);

		MoonlightRenderer(EntityRendererProvider.Context context, String name) {
			super(context, new DefaultedEntityGeoModel<Moonlight>(JaymosKingdoms.id(name)));
		}

		@Override
		public void addRenderData(Moonlight blade, Void related, EntityRenderState state, float partialTick) {
			super.addRenderData(blade, related, state, partialTick);
			state.addGeckolibData(YAW, Mth.lerp(partialTick, blade.yRotO, blade.getYRot()));
			state.addGeckolibData(PITCH, Mth.lerp(partialTick, blade.xRotO, blade.getXRot()));
			state.addGeckolibData(ROLL, blade.roll());
		}

		@Override
		public void adjustRenderPose(RenderPassInfo<EntityRenderState> info) {
			super.adjustRenderPose(info);
			PoseStack poseStack = info.poseStack();
			poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.YP.rotationDegrees(info.getOrDefaultGeckolibData(YAW, 0.0F) + 90.0F)));
			poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.ZP.rotationDegrees(info.getOrDefaultGeckolibData(PITCH, 0.0F))));
			poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.XP.rotationDegrees(info.getOrDefaultGeckolibData(ROLL, 0.0F))));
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
