package com.jaymoskingdoms.client.dragons;

import com.geckolib.cache.model.GeoBone;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.PerBoneRender;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.GeoRenderLayer;
import com.geckolib.renderer.layer.builtin.TextureLayerGeoLayer;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.dragons.AetherionDragon;
import com.jaymoskingdoms.dragons.DragonLook;
import com.jaymoskingdoms.dragons.WindDragon;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.BiConsumer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/**
 * Aetherion drawn by GeckoLib from our own {@code aetherion.bbmodel}. Its hide and glowing markings still come from
 * {@link DragonLook}; horn, spine and saddle visibility are unchanged. The keyed animations carry the body and limbs;
 * its wings are grown ({@link GrownWings}); this adds where it looks, its pitch with a climb or dive, and its jaw while breathing, as the old model did.
 */
final class AetherionDragonRenderer extends GeoEntityRenderer<AetherionDragon, LivingEntityRenderState> {
	/** Its look is shared over four neck joints and the head; the head takes half its pitch. */
	static final float NECK_TURN = 0.2F, HEAD_TURN = 0.2F, HEAD_TIP = 0.5F;
	static final float LOOK_YAW = 50.0F, LOOK_PITCH = 35.0F;
	/** The old jaw's extra opening while the starlight beam is breathed (radians). */
	static final float BREATH_JAW = 0.65F;
	/** Warning someone off: how far its jaw drops, and each of its neck's joints lifts (radians). */
	static final float WARN_JAW = 0.55F, WARN_NECK = 0.10F;

	static final DataTicket<WingBoards.Stance> WINGS = DataTicket.create("jaymoskingdoms_aetherion_wings", WingBoards.Stance.class);
	static final DataTicket<DragonLook> LOOK = DataTicket.create("jaymoskingdoms_aetherion_look", DragonLook.class);
	static final DataTicket<Float> FLY = DataTicket.create("jaymoskingdoms_aetherion_fly", Float.class);
	static final DataTicket<Float> BREATH = DataTicket.create("jaymoskingdoms_aetherion_breath", Float.class);
	static final DataTicket<Float> PITCH = DataTicket.create("jaymoskingdoms_aetherion_pitch", Float.class);
	static final DataTicket<Boolean> SADDLED = DataTicket.create("jaymoskingdoms_aetherion_saddled", Boolean.class);

	private final DragonFeet<AetherionDragon> feet = new DragonFeet<>(this);
	private final float scale, reach;

	AetherionDragonRenderer(EntityRendererProvider.Context context, float shadow, float scale, float reach) {
		super(context, new Model());
		this.scale = scale;
		this.reach = reach;
		this.shadowRadius = shadow;
		this.withRenderLayer(new Glow(this));
		this.withRenderLayer(new Wings(this));
	}

	@Override
	public void extractRenderState(AetherionDragon dragon, LivingEntityRenderState state, float partialTick) {
		super.extractRenderState(dragon, state, partialTick);
		PoseCarry.settle(state);
	}

	@Override
	public void addRenderData(AetherionDragon dragon, Void related, LivingEntityRenderState state, float partialTick) {
		super.addRenderData(dragon, related, state, partialTick);
		TurnEase.extract(dragon, state, partialTick);
		PoseCarry.extract(dragon, state);
		DragonBoarding.extract(dragon, state, partialTick);
		state.addGeckolibData(WINGS, DragonBoarding.stance(dragon, state, partialTick, 1.0F));
		state.addGeckolibData(LOOK, dragon.look());
		state.addGeckolibData(FLY, Mth.lerp(partialTick, dragon.flyAnimO, dragon.flyAnim));
		state.addGeckolibData(BREATH, Mth.lerp(partialTick, dragon.breathAnimO, dragon.breathAnim));
		state.addGeckolibData(PITCH, Mth.lerp(partialTick, dragon.pitchAnimO, dragon.pitchAnim));
		state.addGeckolibData(SADDLED, dragon.saddled());
		this.feet.extract(dragon, state, partialTick, "aetherion", "idle", this.scale * (state.isBaby ? WindDragonRenderer.HATCHLING_SCALE : 1.0F), false);
	}

	@Override
	public void scaleModelForRender(RenderPassInfo<LivingEntityRenderState> info, float widthScale, float heightScale) {
		float s = this.scale * (info.renderState().isBaby ? WindDragonRenderer.HATCHLING_SCALE : 1.0F);
		super.scaleModelForRender(info, widthScale * s, heightScale * s);
	}

	@Override
	public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
		super.adjustModelBonesForRender(info, snapshots);
		PoseCarry.apply(info, snapshots);
		DragonBoarding.apply(info, snapshots, new String[] {"neck0", "neck1", "neck2", "neck3"}, "head");
		LivingEntityRenderState state = info.renderState();
		float fly = info.getOrDefaultGeckolibData(FLY, 0.0F);
		float pitch = info.getOrDefaultGeckolibData(PITCH, 0.0F);
		float yaw = Mth.clamp(state.yRot, -LOOK_YAW, LOOK_YAW) * Mth.DEG_TO_RAD;
		float tip = Mth.clamp(state.xRot, -LOOK_PITCH, LOOK_PITCH) * Mth.DEG_TO_RAD;
		// GeckoLib turns x and y the other way round from a ModelPart: the old model's angles are negated here.
		for (int i = 0; i < 4; i++) {
			snapshots.ifPresent("neck" + i, b -> b.setRotY(b.getRotY() - yaw * NECK_TURN)
				.setRotX(b.getRotX() + pitch * fly * 0.25F));
		}
		snapshots.ifPresent("head", b -> b.setRotY(b.getRotY() - yaw * HEAD_TURN).setRotX(b.getRotX() - tip * HEAD_TIP));
		snapshots.ifPresent("body", b -> b.setRotX(b.getRotX() - pitch * fly));
		float breath = info.getOrDefaultGeckolibData(BREATH, 0.0F);
		WingBoards.Stance wings = info.getGeckolibData(WINGS);
		// its wings open to warn someone off, it lifts its neck and gapes
		float rear = wings == null ? 0.0F : wings.open() * (1.0F - fly);
		float gape = Math.max(breath * BREATH_JAW, rear * WARN_JAW);
		if (gape > 0.0F) {
			snapshots.ifPresent("jaw", b -> b.setRotX(b.getRotX() - gape));
		}
		if (rear > 0.0F) {
			for (int i = 0; i < 4; i++) {
				snapshots.ifPresent("neck" + i, b -> b.setRotX(b.getRotX() + rear * WARN_NECK));
			}
		}
		if (wings != null) {
			DragonBoarding.youngHead(snapshots, "head", wings);
		}

		DragonLook look = info.getOrDefaultGeckolibData(LOOK, DragonLook.decode(0));
		boolean shortHorns = look.horns() == DragonLook.SHORT_HORNS;
		snapshots.ifPresent("horn_tip_l", b -> b.skipRender(shortHorns));
		snapshots.ifPresent("horn_tip_r", b -> b.skipRender(shortHorns));
		boolean twin = look.horns() == DragonLook.TWIN_HORNS;
		snapshots.ifPresent("low_horn_l", b -> b.skipRender(!twin));
		snapshots.ifPresent("low_horn_r", b -> b.skipRender(!twin));
		boolean saddled = info.getOrDefaultGeckolibData(SADDLED, false);
		for (int i = 0; i < DragonLook.SPIKES; i++) {
			boolean hide = !look.spike(i) || saddled && i >= 1 && i <= 3;
			snapshots.ifPresent("spine" + i, b -> b.skipRender(hide));
		}
		snapshots.ifPresent("saddle", b -> b.skipRender(!saddled));
		snapshots.ifPresent("strap", b -> b.skipRender(!saddled));
		DragonFeet.apply(info, snapshots);
	}

	@Override
	protected AABB getBoundingBoxForCulling(AetherionDragon dragon, float partialTicks) {
		double up = Math.max(WindDragonRenderer.REACH_UP, this.reach * 0.5);
		return dragon.getBoundingBox().inflate(this.reach * this.scale, up * this.scale, this.reach * this.scale);
	}

	/** The editable model and its animations, textured with the rolled hide. */
	private static final class Model extends DefaultedEntityGeoModel<AetherionDragon> {
		Model() {
			super(JaymosKingdoms.id("aetherion"));
		}

		@Override
		public Identifier getTextureResource(GeoRenderState state) {
			return DragonLooks.hide("aetherion", state.getOrDefaultGeckolibData(LOOK, DragonLook.decode(0)));
		}
	}

	/** Its grown wings ({@link GrownWings}, {@code wings/aetherion.json}), hung on its body. */
	private static final class Wings extends GeoRenderLayer<AetherionDragon, Void, LivingEntityRenderState> {
		private final GrownWings wings = GrownWings.load("aetherion");

		Wings(AetherionDragonRenderer renderer) {
			super(renderer);
		}

		@Override
		public void addPerBoneRender(RenderPassInfo<LivingEntityRenderState> info, BiConsumer<GeoBone, PerBoneRender<LivingEntityRenderState>> consumer) {
			WingBoards.Stance stance = info.getGeckolibData(WINGS);
			if (stance == null || !info.willRender()) {
				return;
			}
			info.model().getBone("body").ifPresent(bone -> consumer.accept(bone, (pass, at, collector) -> {
				PoseStack stack = pass.poseStack();
				stack.pushPose();
				at.translateAwayFromPivotPoint(stack);
				// where its body is over its own feet
				Matrix4f own = new Matrix4f(pass.getModelRenderMatrixState()).invert().mul(stack.last().pose());
				LivingEntityRenderState state = pass.renderState();
				GrownWings.Mesh mesh = this.wings.mesh(own, true, new GrownWings.Moment(stance, 0.0F, 0.0F), state.distanceToCameraSq < WingLayer.FAR * WingLayer.FAR);
				DragonLook look = pass.getOrDefaultGeckolibData(LOOK, DragonLook.decode(0));
				WingLayer.draw(mesh, stack, collector, pass.packedLight(), pass.packedOverlay(), DragonLooks.wing("aetherion", look), DragonLooks.wingMarks("aetherion", look));
				stack.popPose();
			}));
		}
	}

	/** Its marking pattern and star-white eyes over the hide, glowing as before. */
	private static final class Glow extends TextureLayerGeoLayer<AetherionDragon, Void, LivingEntityRenderState> {
		Glow(AetherionDragonRenderer renderer) {
			super(renderer, DragonLooks.marks("aetherion", DragonLook.decode(0)), RenderTypes::eyes);
		}

		@Override
		protected Identifier getTextureResource(LivingEntityRenderState state) {
			return DragonLooks.marks("aetherion", state.getOrDefaultGeckolibData(LOOK, DragonLook.decode(0)));
		}
	}
}
