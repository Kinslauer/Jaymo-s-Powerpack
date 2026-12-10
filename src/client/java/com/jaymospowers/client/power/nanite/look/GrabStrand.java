package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import com.jaymospowers.client.power.nanite.voxel.VoxelStretch;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Drawing the nano tool's other hand (see GrabLook): the drop popping up out of the broken block, the faint light along
 * the arm as it shoots out, the drop in the hand on the way back, and in first person the whole arm, out from the other
 * bottom corner of the screen.
 */
public final class GrabStrand extends RenderLayer<AvatarRenderState, PlayerModel> {
	public GrabStrand(final RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	/** How bright the arm's light is next to the grapple's (it's only out for a moment). */
	private static final float GLINT = 0.7F;

	@Override
	public void submit(
		final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state, final float yRot, final float xRot
	) {
		final GrabLook.Pose grab = ((FabricRenderState) state).getData(CloudRegistry.GRAB);
		if (grab == null || !grab.on() || state.isInvisible || state.isSpectator) {
			return;
		}
		final PlayerModel model = this.getParentModel();
		final HumanoidArm side = grab.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
		final ModelPart arm = model.getArm(side);
		// the light along the chain
		final VoxelStretch.Reach reach = GrabLook.reach(model, state);
		final List<ModelPart.Cube> cubes = ((ModelPartAccessor) (Object) arm).nanotech$getCubes();
		if (reach != null && arm.visible && !cubes.isEmpty() && com.jaymospowers.client.power.nanite.NanoSettings.glow) {
			final ModelPart.Cube box = cubes.get(0);
			final float x = (box.minX + box.maxX) * 0.5F / 16.0F;
			final float z = (box.minZ + box.maxZ) * 0.5F / 16.0F;
			final float top = box.minY / 16.0F;
			final float end = reach.length() / 16.0F;
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			arm.translateAndRotate(poseStack);
			final PoseStack.Pose limb = poseStack.last().copy();
			poseStack.popPose();
			collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
				final Matrix4f m = limb.pose();
				final Vector3f from = m.transformPosition(x, top + 0.1F, z, new Vector3f());
				final Vector3f to = m.transformPosition(x, end - 1.5F / 16.0F, z, new Vector3f());
				final float scale = m.transformDirection(0.0F, 1.0F, 0.0F, new Vector3f()).length();
				GrappleStrand.glow(buffer, from, to, scale, grab.reach(), grab.time(), 0.0F, GLINT);
			});
		}
		// the drop in the hand on the way back, held the way the game holds an item (out at the end of the arm)
		final List<ItemStackRenderState> hand = grab.hand();
		if (grab.held() && hand != null && grab.size() > 0.02F) {
			poseStack.pushPose();
			model.translateToHand(state, side, poseStack);
			poseStack.rotate(Axis.XP.rotationDegrees(-90.0F));
			poseStack.rotate(Axis.YP.rotationDegrees(180.0F));
			poseStack.translate((grab.left() ? -1.0F : 1.0F) / 16.0F, 0.125F, -0.625F);
			poseStack.scale(grab.size(), grab.size(), grab.size());
			for (int i = 0; i < hand.size(); i++) {
				poseStack.pushPose();
				poseStack.translate(0.04F * i, 0.05F * i, -0.03F * i);
				hand.get(i).submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, 0);
				poseStack.popPose();
			}
			poseStack.popPose();
		}
	}

	// ------------------------------------------------------------------ out in the world

	/**
	 * Out in the world, for everyone with a grab on: the drop popping up out of the block until the hand catches it,
	 * drops left behind shrinking away, and (in first person) your own grabbing arm with the drop at the end of it.
	 */
	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		final ClientLevel level = minecraft.level;
		if (level == null || GrabLook.players().isEmpty()) {
			return;
		}
		final float partialTicks = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final double clock = level.getGameTime() + (double) partialTicks;
		final LocalPlayer self = minecraft.player;
		final boolean firstPerson = minecraft.options.getCameraType().isFirstPerson();
		for (int id : GrabLook.players()) {
			final Entity entity = level.getEntity(id);
			if (!(entity instanceof Player player) || player.isSpectator()) {
				continue;
			}
			for (GrabLook.Fade fade : GrabLook.fades(id)) {
				final float size = 1.0F - (float) ((clock - fade.start()) / GrabLook.CUT);
				if (size > 0.02F) {
					drawDrops(context, level, eye, fade.at().subtract(0.0, GrabLook.MIDDLE, 0.0), fade.items(), fade.seed(), (float) (clock - fade.start()),
						size);
				}
			}
			final GrabLook.Pose grab = GrabLook.update(player, partialTicks);
			if (!grab.on()) {
				continue;
			}
			final boolean mine = player == self && firstPerson;
			if (!grab.held()) {
				// popping up out of the broken block, spinning like any drop, until the hand catches it
				drawDrops(context, level, eye, grab.spot().add(0.0, GrabLook.hop(grab.age()), 0.0), grab.items(), grab.seed(), grab.age(), 1.0F);
			}
			// (a body with arms to reach with: not as a mob copy, a block, a ball and so on)
			final boolean arm = NanoLook.drawsCubes(player) && !player.isInvisible()
				&& com.jaymospowers.power.nanite.form.NanoAttachments.get(player).form().bodyShaped();
			if (mine && arm) {
				// your own arm, out from the other bottom corner of the screen (your tool hand keeps digging)
				final Vec3 end = GrappleStrand.firstPersonArm(context, self, partialTicks, grab.left(), grab.target(), grab.reach(), grab.wave(),
					grab.time(), 0.0F, GLINT, true);
				if (grab.held() && end != null) {
					// (smaller as it comes back to the corner of the screen, the way the arm's cubes do)
					final double out = end.distanceTo(eye);
					final float near = (float) Math.min(1.0, Math.max(0.0, (out - 0.85) / 0.9));
					drawDrops(context, level, eye, end.subtract(0.0, GrabLook.MIDDLE * 0.75 * near, 0.0), grab.items(), grab.seed(), grab.age(),
						0.75F * grab.size() * near);
				}
			} else if (grab.held() && !arm) {
				// no nanite arm to carry it (the cube look is off for them): it flies to them by itself
				final float k = (grab.age() - GrabLook.OUT) / (GrabLook.TOTAL - GrabLook.OUT);
				final Vec3 body = player.getPosition(partialTicks).add(0.0, player.getBbHeight() * 0.55, 0.0);
				final Vec3 at = grab.target().add(body.subtract(grab.target()).scale(k * k));
				drawDrops(context, level, eye, at.subtract(0.0, GrabLook.MIDDLE, 0.0), grab.items(), grab.seed(), grab.age(), grab.size());
			}
		}
	}

	/** Drops drawn the way the game draws an item lying in the world, from {@code at} (where its bottom is), spinning. */
	private static void drawDrops(final LevelRenderContext context, final ClientLevel level, final Vec3 eye, final Vec3 at, final List<ItemStack> items,
		final int seed, final float age, final float size) {
		final Minecraft minecraft = Minecraft.getInstance();
		final PoseStack poseStack = context.poseStack();
		final SubmitNodeCollector collector = context.submitNodeCollector();
		final int light = LightCoordsUtil.getLightCoords(level, BlockPos.containing(at.x, at.y + 0.25, at.z));
		final float bobOffset = (seed & 1023) / 1023.0F * (float) Math.PI * 2.0F;
		for (int i = 0; i < items.size(); i++) {
			final ItemStackRenderState drawn = new ItemStackRenderState();
			minecraft.getItemModelResolver().updateForTopItem(drawn, items.get(i), ItemDisplayContext.GROUND, level, null, seed + i);
			if (drawn.isEmpty()) {
				continue;
			}
			final AABB box = drawn.getModelBoundingBox();
			poseStack.pushPose();
			poseStack.translate((float) (at.x - eye.x) + 0.07F * i, (float) (at.y - eye.y), (float) (at.z - eye.z) - 0.05F * i);
			poseStack.translate(0.0F, (float) (GrabLook.MIDDLE - 0.125) * (1.0F - size), 0.0F);
			poseStack.scale(size, size, size);
			poseStack.translate(0.0F, 0.1F + (float) -box.minY + 0.0625F, 0.0F);
			poseStack.rotate(Axis.YP, ItemEntity.getSpin(age, bobOffset + i));
			drawn.submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, 0);
			poseStack.popPose();
		}
	}
}
