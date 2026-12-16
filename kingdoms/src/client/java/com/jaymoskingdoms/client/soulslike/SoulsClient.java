package com.jaymoskingdoms.client.soulslike;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.inhabitants.InhabitantRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.animatable.GeoEntity;
import com.jaymoskingdoms.soulslike.DarkSorcerer;
import com.jaymoskingdoms.soulslike.BlackflameExplosion;
import com.jaymoskingdoms.soulslike.ChaosMonarch;
import com.jaymoskingdoms.soulslike.ChaosOrb;
import com.jaymoskingdoms.soulslike.DayStalker;
import com.jaymoskingdoms.soulslike.Eruption;
import com.jaymoskingdoms.soulslike.FallenIcon;
import com.jaymoskingdoms.soulslike.MoonlightPillar;
import com.jaymoskingdoms.soulslike.Moonveil;
import com.jaymoskingdoms.soulslike.DecayingKing;
import com.jaymoskingdoms.soulslike.EvilForlorn;
import com.jaymoskingdoms.soulslike.FlamePillar;
import com.jaymoskingdoms.soulslike.Forlorn;
import com.jaymoskingdoms.soulslike.MoltenMetal;
import com.jaymoskingdoms.soulslike.FrenziedShade;
import com.jaymoskingdoms.soulslike.Moonlight;
import com.jaymoskingdoms.soulslike.NightProwler;
import com.jaymoskingdoms.soulslike.NightSkull;
import com.jaymoskingdoms.soulslike.NightsEdge;
import com.jaymoskingdoms.soulslike.OldChampion;
import com.jaymoskingdoms.soulslike.Remnant;
import com.jaymoskingdoms.soulslike.RimeGiant;
import com.jaymoskingdoms.soulslike.RimeSpectre;
import com.jaymoskingdoms.soulslike.Soulmass;
import com.jaymoskingdoms.soulslike.ReturningKnight;
import com.jaymoskingdoms.soulslike.ShadowOrb;
import com.jaymoskingdoms.soulslike.SoulReaperGhost;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;

/**
 * Soulslike Weaponry's bosses, monsters and what they throw, drawn from their own GeckoLib models: the Decaying King, the
 * Withered Demon, the Old Champion's Remains, the see-through Frenzied Shade, the shadow orb and the moonlight blades (the last
 * laid along their flight), and the Returning Knight; his Remnants (see-through) and Dark Sorcerers are men's bodies in their
 * old skins. The Day Stalker and his Warmths are see-through; his flame pillars, molten metal and swelling sun glow and
 * grow with their size, and his sunlight blades are moonlight's, turned about their flight as he threw them. The Night Prowler is
 * see-through too; her Familiar Ghosts are see-through bodies and her Forlorn plain ones; her blackflame bursts glow as wide as
 * they burn, her edges stand three times their model's size, and her skulls and the Chaos Orb are their own small models. Her
 * waves, fog, snakes and spirals are only particles, so nothing draws them. The Monarch of Chaos is his own model; his skulls are the Wither's.
 * The Fallen Icon wears his first skin until he rises again as the Harbinger of Moonlight; his moonlight waves are great
 * moonlight blades stretched as wide as they fly, his holy pillars glow, and his Core Beam is drawn apart ({@link FallenIconBeam}).
 * The orb of shots he throws back is only particles. The Rime Giant and the Rime Spectre are see-through ice and stand through
 * their own death animations.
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
		EntityRenderers.register(Souls.MOONLIGHT_SMALL, ctx -> new MoonlightRenderer(ctx, "moonlight_small"));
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
		EntityRenderers.register(Souls.NIGHT_PROWLER, ProwlerRenderer::new);
		EntityRenderers.register(Souls.SOUL_REAPER_GHOST, ctx -> new BodyRenderer<SoulReaperGhost>(ctx, "soul_reaper_ghost", true));
		EntityRenderers.register(Souls.FORLORN, ctx -> new BodyRenderer<Forlorn>(ctx, "forlorn", false));
		EntityRenderers.register(Souls.BLACKFLAME_EXPLOSION, ctx -> new BurstRenderer<BlackflameExplosion>(ctx, "blackflame_explosion"));
		EntityRenderers.register(Souls.NIGHTS_EDGE, EdgeRenderer::new);
		EntityRenderers.register(Souls.NIGHT_SKULL, ctx -> new PlainRenderer<NightSkull>(ctx, "night_skull", false));
		EntityRenderers.register(Souls.CHAOS_ORB, ctx -> new PlainRenderer<ChaosOrb>(ctx, "chaos_orb", true));
		EntityRenderers.register(Souls.NIGHT_WAVE, NoopRenderer::new);
		EntityRenderers.register(Souls.FOG, NoopRenderer::new);
		EntityRenderers.register(Souls.BLACKFLAME_SNAKE, NoopRenderer::new);
		EntityRenderers.register(Souls.DEATH_SPIRAL, NoopRenderer::new);
		EntityRenderers.register(Souls.CHAOS_MONARCH, MonarchRenderer::new);
		EntityRenderers.register(Souls.FALLEN_ICON, IconRenderer::new);
		EntityRenderers.register(Souls.MOONVEIL, MoonveilRenderer::new);
		EntityRenderers.register(Souls.MOONLIGHT_PILLAR, ctx -> new BurstRenderer<MoonlightPillar>(ctx, "moonlight_pillar"));
		EntityRenderers.register(Souls.ABSORBED_SHOTS, NoopRenderer::new);
		EntityRenderers.register(Souls.RIME_GIANT, ctx -> new IceRenderer<RimeGiant>(ctx, "rime_giant"));
		EntityRenderers.register(Souls.RIME_SPECTRE, ctx -> new IceRenderer<RimeSpectre>(ctx, "rime_spectre"));
		EntityRenderers.register(Souls.EVIL_FORLORN, ctx -> new BodyRenderer<EvilForlorn>(ctx, "forlorn", false));
		EntityRenderers.register(Souls.SOULMASS, SoulmassRenderer::new);
		FallenIconBeam.register();
	}

	/** A see-through body of ice, falling by its own death animation. */
	static final class IceRenderer<T extends net.minecraft.world.entity.LivingEntity & GeoEntity> extends InhabitantRenderer<T> {
		IceRenderer(EntityRendererProvider.Context context, String name) {
			super(context, name, 1.0F, 0.7F, null);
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

	static final DataTicket<Boolean> MOONLIT = DataTicket.create("jaymoskingdoms_fallen_icon_moonlit", Boolean.class);

	/** The Fallen Icon: his first skin, then the Harbinger's once he's rising into it; he falls by his own death animation. */
	static final class IconRenderer extends InhabitantRenderer<FallenIcon> {
		IconRenderer(EntityRendererProvider.Context context) {
			super(context, new IconModel(), 1.0F, 2.5F, "head");
		}

		@Override
		public void addRenderData(FallenIcon icon, Void related, LivingEntityRenderState state, float partialTick) {
			super.addRenderData(icon, related, state, partialTick);
			state.addGeckolibData(MOONLIT, icon.moonlit());
		}

		@Override
		protected float getDeathMaxRotation(GeoRenderState state) {
			return 0.0F;
		}
	}

	static final class IconModel extends DefaultedEntityGeoModel<FallenIcon> {
		private final Identifier first, second;

		IconModel() {
			super(JaymosKingdoms.id("fallen_icon"));
			this.first = this.buildFormattedTexturePath(JaymosKingdoms.id("fallen_icon"));
			this.second = this.buildFormattedTexturePath(JaymosKingdoms.id("fallen_icon_phase_2"));
		}

		@Override
		public Identifier getTextureResource(GeoRenderState state) {
			return state.getOrDefaultGeckolibData(MOONLIT, false) ? this.second : this.first;
		}
	}

	/** A wave of moonlight: a great moonlight blade laid along its flight, turned about it, stretched as wide as it flies, glowing. */
	static final class MoonveilRenderer extends GeoEntityRenderer<Moonveil, EntityRenderState> {
		MoonveilRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<Moonveil>(JaymosKingdoms.id("moonlight")));
		}

		@Override
		public void addRenderData(Moonveil wave, Void related, EntityRenderState state, float partialTick) {
			super.addRenderData(wave, related, state, partialTick);
			state.addGeckolibData(MoonlightRenderer.YAW, Mth.lerp(partialTick, wave.yRotO, wave.getYRot()));
			state.addGeckolibData(MoonlightRenderer.PITCH, Mth.lerp(partialTick, wave.xRotO, wave.getXRot()));
			state.addGeckolibData(MoonlightRenderer.ROLL, wave.roll());
			state.addGeckolibData(SIZE, Math.max(wave.width() * 0.65F, 1.0F));
		}

		@Override
		public void adjustRenderPose(RenderPassInfo<EntityRenderState> info) {
			super.adjustRenderPose(info);
			PoseStack poseStack = info.poseStack();
			poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.YP.rotationDegrees(info.getOrDefaultGeckolibData(MoonlightRenderer.YAW, 0.0F) + 90.0F)));
			poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.ZP.rotationDegrees(info.getOrDefaultGeckolibData(MoonlightRenderer.PITCH, 0.0F))));
			poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.XP.rotationDegrees(info.getOrDefaultGeckolibData(MoonlightRenderer.ROLL, 0.0F))));
			float w = info.getOrDefaultGeckolibData(SIZE, 1.0F);
			poseStack.scale(w, 1.5F, w);
		}

		@Override
		public RenderType getRenderType(EntityRenderState state, Identifier texture) {
			return RenderTypes.entityTranslucent(texture);
		}

		@Override
		protected int getBlockLightLevel(Moonveil wave, BlockPos pos) {
			return 15;
		}
	}

	/** The Monarch of Chaos, falling by his own death animation. */
	static final class MonarchRenderer extends InhabitantRenderer<ChaosMonarch> {
		MonarchRenderer(EntityRendererProvider.Context context) {
			super(context, "chaos_monarch", 1.0F, 0.7F, null);
		}

		@Override
		protected float getDeathMaxRotation(GeoRenderState state) {
			return 0.0F;
		}
	}

	/** The Soulmass, giving itself up by its own death animation. */
	static final class SoulmassRenderer extends InhabitantRenderer<Soulmass> {
		SoulmassRenderer(EntityRendererProvider.Context context) {
			super(context, "soulmass", 1.0F, 0.7F, "head");
		}

		@Override
		protected float getDeathMaxRotation(GeoRenderState state) {
			return 0.0F;
		}
	}

	/** The Night Prowler: see-through, falling by her own death animation. */
	static final class ProwlerRenderer extends InhabitantRenderer<NightProwler> {
		ProwlerRenderer(EntityRendererProvider.Context context) {
			super(context, "night_prowler", 1.0F, 1.0F, null);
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

	/** A burst that rises from the ground: glowing, see-through, as wide as it burns (its model made for a radius of 1.85). */
	static final class BurstRenderer<T extends Eruption & GeoEntity> extends GeoEntityRenderer<T, EntityRenderState> {
		BurstRenderer(EntityRendererProvider.Context context, String name) {
			super(context, new DefaultedEntityGeoModel<T>(JaymosKingdoms.id(name)));
		}

		@Override
		public void addRenderData(T burst, Void related, EntityRenderState state, float partialTick) {
			super.addRenderData(burst, related, state, partialTick);
			state.addGeckolibData(SIZE, burst.radius() / PillarRenderer.MODEL_RADIUS);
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
		protected int getBlockLightLevel(T burst, BlockPos pos) {
			return 15;
		}
	}

	/** The Night Prowler's edges, three times their model's size, as the old mod drew them. */
	static final class EdgeRenderer extends GeoEntityRenderer<NightsEdge, EntityRenderState> {
		EdgeRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<NightsEdge>(JaymosKingdoms.id("nights_edge")));
		}

		@Override
		public void adjustRenderPose(RenderPassInfo<EntityRenderState> info) {
			super.adjustRenderPose(info);
			info.poseStack().scale(3.0F, 3.0F, 3.0F);
		}
	}

	/** A small model drawn as it is, maybe see-through and glowing. */
	static final class PlainRenderer<T extends Entity & GeoEntity> extends GeoEntityRenderer<T, EntityRenderState> {
		private final boolean glows;

		PlainRenderer(EntityRendererProvider.Context context, String name, boolean glows) {
			super(context, new DefaultedEntityGeoModel<T>(JaymosKingdoms.id(name)));
			this.glows = glows;
		}

		@Override
		public RenderType getRenderType(EntityRenderState state, Identifier texture) {
			return this.glows ? RenderTypes.entityTranslucent(texture) : super.getRenderType(state, texture);
		}

		@Override
		protected int getBlockLightLevel(T entity, BlockPos pos) {
			return this.glows ? 15 : super.getBlockLightLevel(entity, pos);
		}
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
