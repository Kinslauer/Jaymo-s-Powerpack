package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.power.zfighter.ZFighterRogue;
import com.jaymospowers.power.zfighter.parthenon.Copies;
import com.jaymospowers.power.zfighter.parthenon.IronCopy;
import com.jaymospowers.power.zfighter.parthenon.Parthenon;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.Vec3;

/**
 * A copy of the Iron-Master ({@link IronCopy}): his shape in ships' plating, drawn as he is. An arm or a leg that's off flies out, lies
 * there and comes back by itself; beaten down, it lies on its back till it's put together. And the row of them along the ridge ({@link
 * Copies.Sync}), which is only this.
 */
public final class IronCopyRenderer extends ZFighterRogueRenderer {
	// ---- tuning ----
	/** How a limb goes: how long it takes flying off, and coming back before it's on again (ticks), how far off it lands and how high it goes (blocks). */
	private static final float FLIES = 12.0F, BACK = 14.0F, LANDS = 1.7F, ARC = 1.1F;
	/** How long it takes to go down and to get up (ticks). */
	private static final float FALLS = 8.0F;
	/** The row on the ridge: seen from this near to this far (blocks), and how much bigger than life, to be made out. */
	private static final double ROW_NEAR = 18.0, ROW_FAR = 260.0;
	private static final float ROW_SIZE = 1.25F;

	private static final Identifier BODY = JaymosPowers.id("textures/entity/rogue_fighter/iron_copy.png"), GLOW = JaymosPowers.id("textures/entity/rogue_fighter/iron_copy_glow.png");
	private static final PlayerSkin SKIN = PlayerSkin.insecure(new ClientAsset.ResourceTexture(BODY, BODY), null, null, PlayerModelType.WIDE);
	private static final int[] LIMBS = {Dismember.RIGHT_ARM, Dismember.LEFT_ARM, Dismember.RIGHT_LEG, Dismember.LEFT_LEG};

	/** How it stands: for each limb the ticks it has been off (under 0 while it's on), and how far down it is (0-1). */
	private record Pieces(float[] off, float down) {
	}

	private static final RenderStateDataKey<Pieces> PIECES = RenderStateDataKey.create(() -> "jaymospowers:iron_copy_pieces");

	/** By entity: when each limb came off (its age then, or under 0), and when it went down or got up last. */
	private static final Map<Integer, float[]> SINCE = new HashMap<>();

	private static PlayerModel row;
	private static final AvatarRenderState STANDING = new AvatarRenderState();

	private IronCopyRenderer(EntityRendererProvider.Context context) {
		super(context);
		PlayerModel limbs = new PlayerModel(context.bakeLayer(ModelLayers.PLAYER), false);
		this.addLayer(new RenderLayer<AvatarRenderState, PlayerModel>(this) {
			@Override
			public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
				if (state.isInvisible) {
					return;
				}
				collector.order(1).submitModel(getParentModel(), state, poseStack, RenderTypes.eyes(GLOW), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, state.outlineColor);
				Pieces pieces = state.getData(PIECES);
				if (pieces == null) {
					return;
				}
				ModelPart[] parts = {limbs.rightArm, limbs.leftArm, limbs.rightLeg, limbs.leftLeg};
				for (int i = 0; i < LIMBS.length; i++) {
					if (pieces.off[i] >= 0.0F) {
						limb(poseStack, collector, lightCoords, parts[i], i, pieces.off[i]);
					}
				}
			}
		});
	}

	public static void init() {
		EntityRendererRegistry.register(Copies.COPY, IronCopyRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(Copies.Sync.TYPE, (payload, ctx) -> Copies.seen(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			Copies.seen(Copies.Sync.NONE);
			SINCE.clear();
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.level != null && !SINCE.isEmpty() && minecraft.level.getGameTime() % 100 == 0) {
				SINCE.keySet().removeIf(id -> minecraft.level.getEntity(id) == null);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(IronCopyRenderer::ridge);
	}

	@Override
	public void extractRenderState(ZFighterRogue entity, AvatarRenderState state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.skin = SKIN;
		state.setData(ZFighterHair.KEY, null);
		int missing = Dismember.missing(entity);
		boolean down = entity instanceof IronCopy copy && copy.down();
		float now = entity.tickCount + partialTicks;
		float[] since = SINCE.computeIfAbsent(entity.getId(), id -> new float[] {-1.0F, -1.0F, -1.0F, -1.0F, down ? 1.0F : 0.0F, now - 100.0F});
		float[] off = new float[LIMBS.length];
		for (int i = 0; i < LIMBS.length; i++) {
			if ((missing & LIMBS[i]) == 0) {
				since[i] = -1.0F;
			} else if (since[i] < 0.0F) {
				since[i] = now;
			}
			off[i] = since[i] < 0.0F ? -1.0F : now - since[i];
		}
		if (since[4] > 0.5F != down) {
			since[4] = down ? 1.0F : 0.0F;
			since[5] = now;
		}
		float t = Mth.clamp((now - since[5]) / FALLS, 0.0F, 1.0F);
		state.setData(PIECES, new Pieces(off, down ? t : 1.0F - t));
	}

	@Override
	public Identifier getTextureLocation(AvatarRenderState state) {
		return BODY;
	}

	@Override
	protected void setupRotations(AvatarRenderState state, PoseStack poseStack, float bodyRot, float scale) {
		super.setupRotations(state, poseStack, bodyRot, scale);
		Pieces pieces = state.getData(PIECES);
		if (pieces != null && pieces.down > 0.0F && state.deathTime <= 0.0F) {
			// on its back
			poseStack.translate(0.0F, 0.15F * pieces.down, 0.0F);
			poseStack.rotateDegrees(Axis.XP, 90.0F * pieces.down);
		}
	}

	/** One limb that's off, {@code since} ticks after: out in an arc, lying where it fell, and back in the last of its time. */
	private static void limb(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart part, int i, float since) {
		float out = Mth.clamp(since / FLIES, 0.0F, 1.0F), back = Mth.clamp((since - (IronCopy.OFF - BACK)) / BACK, 0.0F, 1.0F);
		float far = out * (1.0F - back), side = i % 2 == 0 ? -1.0F : 1.0F, arc = Mth.sin(out * Mth.PI) * (1.0F - back) + Mth.sin(back * Mth.PI) * 0.8F;
		float ax = part.x / 16.0F, ay = part.y / 16.0F, lands = 1.4F - ay;
		poseStack.pushPose();
		// (y is down here, the feet at 1.5)
		poseStack.translate(ax + side * far * LANDS * (i < 2 ? 1.0F : 0.7F), ay + far * lands - arc * ARC, part.z / 16.0F + far * (i < 2 ? -0.4F : 0.8F));
		poseStack.rotateDegrees(Axis.ZP, side * -90.0F * far + (out < 1.0F ? out * 360.0F * side : 0.0F));
		poseStack.rotateDegrees(Axis.YP, 50.0F * far * (i + 1));
		poseStack.translate(-ax, -ay, -part.z / 16.0F);
		collector.submitModelPart(part, poseStack, RenderTypes.entityCutout(BODY), light, OverlayTexture.NO_OVERLAY, null);
		collector.order(1).submitModelPart(part, poseStack, RenderTypes.eyes(GLOW), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, null);
		poseStack.popPose();
	}

	/** The row along the ridge, each turned to look at you. */
	private static void ridge(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		Copies.Sync sync = Copies.seen();
		if (minecraft.level == null || sync.row().isEmpty() || sync.world() == Parthenon.NONE || ZFighterSpace.DESTS[sync.world()].level() != minecraft.level.dimension()) {
			return;
		}
		if (row == null) {
			row = new PlayerModel(minecraft.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
			STANDING.skin = SKIN;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poseStack = context.poseStack();
		for (BlockPos at : sync.row()) {
			Vec3 to = Vec3.atBottomCenterOf(at).subtract(camera);
			double far = to.horizontalDistance();
			if (far < ROW_NEAR || far > ROW_FAR) {
				continue;
			}
			poseStack.pushPose();
			poseStack.translate(to.x, to.y, to.z);
			// (as a living thing's model is drawn: turned about and upside down)
			poseStack.rotateDegrees(Axis.YP, 180.0F - (float) Math.toDegrees(Math.atan2(to.x, -to.z)));
			poseStack.scale(-ROW_SIZE, -ROW_SIZE, ROW_SIZE);
			poseStack.translate(0.0F, -1.501F, 0.0F);
			int light = LightCoordsUtil.getLightCoords(minecraft.level, at);
			context.submitNodeCollector().submitModel(row, STANDING, poseStack, RenderTypes.entityCutout(BODY), light, OverlayTexture.NO_OVERLAY, 0);
			context.submitNodeCollector().order(1).submitModel(row, STANDING, poseStack, RenderTypes.eyes(GLOW), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
			poseStack.popPose();
		}
	}
}
