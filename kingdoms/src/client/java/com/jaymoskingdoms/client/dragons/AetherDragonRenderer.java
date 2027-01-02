package com.jaymoskingdoms.client.dragons;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.dragons.AetherDragon;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/**
 * The Aether Dragon drawn by GeckoLib with the Aether Dragon mod's own model, skin and animations
 * ({@code kingdoms/art/aether_dragon.bbmodel}; one skin, so no rolled hides or markings). The animations carry the body,
 * wings and tail; this adds where it looks, its pitch with a climb or dive, its jaw while it breathes its gale, the
 * saddle only when saddled, and the neck and wings lowered for a rider climbing on.
 */
final class AetherDragonRenderer extends GeoEntityRenderer<AetherDragon, LivingEntityRenderState> {
	/** Its neck bones, root to head. */
	static final String[] NECK = {"neck", "neck2", "neck3"};
	/** Its look is shared over the three neck joints and the head; the head takes half its pitch. */
	static final float NECK_TURN = 0.25F, HEAD_TURN = 0.25F, HEAD_TIP = 0.5F;
	static final float LOOK_YAW = 50.0F, LOOK_PITCH = 35.0F;
	/** The jaw's extra opening while the gale is breathed (radians). */
	static final float BREATH_JAW = 0.6F;

	static final DataTicket<Float> FLY = DataTicket.create("jaymoskingdoms_aether_dragon_fly", Float.class);
	static final DataTicket<Float> BREATH = DataTicket.create("jaymoskingdoms_aether_dragon_breath", Float.class);
	static final DataTicket<Float> PITCH = DataTicket.create("jaymoskingdoms_aether_dragon_pitch", Float.class);
	static final DataTicket<Boolean> SADDLED = DataTicket.create("jaymoskingdoms_aether_dragon_saddled", Boolean.class);

	static final DataTicket<WingBoards.Stance> WINGS = DataTicket.create("jaymoskingdoms_aether_dragon_wings", WingBoards.Stance.class);

	private static final WingBoards BOARDS = WingBoards.aetherDragon();
	/** Ticks its own move (the feather volley, the thunder) takes its wings over in, and gives them back in. */
	static final float MOVE_IN = 5.0F, MOVE_OUT = 8.0F;

	private final DragonFeet<AetherDragon> feet = new DragonFeet<>(this);
	private final float scale, reach;

	AetherDragonRenderer(EntityRendererProvider.Context context, float shadow, float scale, float reach) {
		super(context, new DefaultedEntityGeoModel<>(JaymosKingdoms.id("aether_dragon")));
		this.scale = scale;
		this.reach = reach;
		this.shadowRadius = shadow;
	}

	@Override
	public void extractRenderState(AetherDragon dragon, LivingEntityRenderState state, float partialTick) {
		super.extractRenderState(dragon, state, partialTick);
		PoseCarry.settle(state);
	}

	@Override
	public void addRenderData(AetherDragon dragon, Void related, LivingEntityRenderState state, float partialTick) {
		super.addRenderData(dragon, related, state, partialTick);
		TurnEase.extract(dragon, state, partialTick);
		PoseCarry.extract(dragon, state);
		DragonBoarding.extract(dragon, state, partialTick);
		state.addGeckolibData(FLY, Mth.lerp(partialTick, dragon.flyAnimO, dragon.flyAnim));
		state.addGeckolibData(BREATH, Mth.lerp(partialTick, dragon.breathAnimO, dragon.breathAnim));
		state.addGeckolibData(PITCH, Mth.lerp(partialTick, dragon.pitchAnimO, dragon.pitchAnim));
		state.addGeckolibData(SADDLED, dragon.saddled());
		float age = dragon.actionAge + partialTick, move = 0.0F;
		if (dragon.actionSeen != AetherDragon.NONE) {
			move = Mth.clamp(Math.min(age / MOVE_IN, (dragon.actionTicks(dragon.actionSeen) - age) / MOVE_OUT), 0.0F, 1.0F);
		}
		state.addGeckolibData(WINGS, DragonBoarding.stance(dragon, state, partialTick, 1.0F - move));
		this.feet.extract(dragon, state, partialTick, "aether_dragon", "idle", this.scale * (state.isBaby ? WindDragonRenderer.HATCHLING_SCALE : 1.0F), false);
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
		WingBoards.Stance wings = info.getGeckolibData(WINGS);
		if (wings != null) {
			BOARDS.pose(info.model(), snapshots, wings);
			DragonBoarding.youngHead(snapshots, "head", wings);
		}
		DragonBoarding.apply(info, snapshots, NECK, "head");
		LivingEntityRenderState state = info.renderState();
		float fly = info.getOrDefaultGeckolibData(FLY, 0.0F);
		float pitch = info.getOrDefaultGeckolibData(PITCH, 0.0F);
		float yaw = Mth.clamp(state.yRot, -LOOK_YAW, LOOK_YAW) * Mth.DEG_TO_RAD;
		float tip = Mth.clamp(state.xRot, -LOOK_PITCH, LOOK_PITCH) * Mth.DEG_TO_RAD;
		// GeckoLib turns x and y the other way round from a ModelPart, so these are negated as in Aetherion's renderer
		for (String bone : NECK) {
			snapshots.ifPresent(bone, b -> b.setRotY(b.getRotY() - yaw * NECK_TURN).setRotX(b.getRotX() + pitch * fly * 0.25F));
		}
		snapshots.ifPresent("head", b -> b.setRotY(b.getRotY() - yaw * HEAD_TURN).setRotX(b.getRotX() - tip * HEAD_TIP));
		snapshots.ifPresent("dragon", b -> b.setRotX(b.getRotX() - pitch * fly));
		float breath = info.getOrDefaultGeckolibData(BREATH, 0.0F);
		if (breath > 0.0F) {
			snapshots.ifPresent("jaw", b -> b.setRotX(b.getRotX() - breath * BREATH_JAW));
		}
		boolean saddled = info.getOrDefaultGeckolibData(SADDLED, false);
		snapshots.ifPresent("saddle", b -> b.skipRender(!saddled));
		DragonFeet.apply(info, snapshots);
	}

	@Override
	protected AABB getBoundingBoxForCulling(AetherDragon dragon, float partialTicks) {
		double up = Math.max(WindDragonRenderer.REACH_UP, this.reach * 0.5);
		return dragon.getBoundingBox().inflate(this.reach * this.scale, up * this.scale, this.reach * this.scale);
	}
}
