package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import com.jaymospowers.client.power.nanite.voxel.VoxelLevels;
import com.jaymospowers.client.power.nanite.voxel.VoxelRenderer;
import com.jaymospowers.client.power.nanite.voxel.VoxelStretch;
import com.jaymospowers.client.power.nanite.voxel.VoxelSubmit;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * The grapple arm's light: a faint cyan glow along the stretched arm (so the thin strand reads from far
 * away and at night), and a flash where the hand grabs hold.
 *
 * In first person your arm is out of sight, so the strand is drawn out in the world instead: your arm's own
 * cubes, stretched from the bottom corner of the screen (where your arm would be) to the spot it grabbed.
 */
public final class GrappleStrand extends RenderLayer<AvatarRenderState, PlayerModel> {
	public GrappleStrand(final RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	/** How wide the glow around the strand is (blocks, for a normal-sized player). */
	private static final float GLOW_WIDTH = 0.11F;

	@Override
	public void submit(
		final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state, final float yRot, final float xRot
	) {
		final GrappleLook.Pose grapple = ((FabricRenderState) state).getData(CloudRegistry.GRAPPLE);
		if (grapple == null || !grapple.any() || state.isInvisible || state.isSpectator || !com.jaymospowers.client.power.nanite.NanoSettings.glow) {
			return;
		}
		final PlayerModel model = this.getParentModel();
		final VoxelStretch.Reach reach = GrappleLook.reach(model, state);
		if (reach == null) {
			return;
		}
		final ModelPart arm = GrappleLook.arm(model, grapple);
		final List<ModelPart.Cube> cubes = ((ModelPartAccessor) (Object) arm).nanotech$getCubes();
		if (!arm.visible || cubes.isEmpty()) {
			return;
		}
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
			// the arm's axes are as long as the player is big (1 for a normal player)
			final float scale = m.transformDirection(0.0F, 1.0F, 0.0F, new Vector3f()).length();
			glow(buffer, from, to, scale, grapple.reach(), grapple.time(), grapple.latch(), 1.0F);
		});
	}

	/**
	 * The chain's light: only a faint glint along it (it's the arm's own cubes that show it, not a beam), and a small flash
	 * at the hand as it grabs hold.
	 */
	static void glow(final VertexConsumer buffer, final Vector3f from, final Vector3f to, final float scale, final float reach, final float time,
		final float latch, final float strength) {
		final float shimmer = 0.8F + 0.2F * Mth.sin(time * 23.0F);
		Glow.streak(buffer, to.x, to.y, to.z, from.x, from.y, from.z, GLOW_WIDTH * 0.45F * scale,
			Glow.color(0.1F * reach * shimmer * strength, 0.5F), Glow.color(0.04F * reach * strength, 0.3F));
		if (latch > 0.01F) {
			final float s = 0.05F * latch * scale;
			Glow.box(buffer, to.x, to.y, to.z, new float[] {s, 0.0F, 0.0F, 0.0F, s, 0.0F, 0.0F, 0.0F, s}, Glow.color(0.7F * latch, 1.0F));
		}
	}

	// ------------------------------------------------------------------ first person

	/** Where your arm would be in first person: across from the middle of the screen, down and a little ahead (blocks). */
	private static final float SIDE = 0.38F;
	private static final float DOWN = 0.36F;
	private static final float AHEAD = 0.3F;

	/** In first person: your arm's cubes stretched out from the corner of the screen to the spot it grabbed, and their light. */
	public static void firstPerson(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		final LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null || !minecraft.options.getCameraType().isFirstPerson() || player.isSpectator()) {
			return;
		}
		final float partialTicks = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final GrappleLook.Pose grapple = GrappleLook.update(player, partialTicks);
		if (!grapple.any()) {
			return;
		}
		firstPersonArm(context, player, partialTicks, grapple.left(), grapple.anchor(), grapple.reach(),
			grapple.on() ? 1.0F - grapple.reach() + 0.6F * grapple.latch() : 0.0F, grapple.time(), grapple.latch(), 1.0F, false);
	}

	/**
	 * In first person: one of your arms' cubes stretched out from the bottom corner of the screen (where that arm would be)
	 * toward a spot, {@code reach} of the way there, with a faint light along it ({@code glint}: how bright, 1 the grapple's).
	 * Returns where the end of the hand is (in the world), or null when it isn't out far enough to show.
	 */
	public static @Nullable Vec3 firstPersonArm(final LevelRenderContext context, final LocalPlayer player, final float partialTicks,
		final boolean left, final Vec3 anchor, final float reach, final float wave, final float clock, final float latch, final float glint,
		final boolean thick) {
		final Minecraft minecraft = Minecraft.getInstance();
		final Camera camera = minecraft.gameRenderer.mainCamera();
		final Vec3 eye = camera.position();
		final Vector3fc ahead = camera.forwardVector();
		final Vector3fc up = camera.upVector();
		final Vector3fc leftward = camera.leftVector();
		final float side = left ? SIDE : -SIDE;
		final Vec3 start = eye.add(ahead.x() * AHEAD - up.x() * DOWN + leftward.x() * side, ahead.y() * AHEAD - up.y() * DOWN + leftward.y() * side,
			ahead.z() * AHEAD - up.z() * DOWN + leftward.z() * side);
		final Vec3 toward = anchor.subtract(start);
		final double distance = toward.length();
		final float length = (float) (distance * 16.0 * reach);
		if (length < 4.0F) {
			return null;
		}
		if (!(minecraft.getEntityRenderDispatcher().getRenderer(player) instanceof AvatarRenderer<?> renderer)) {
			return null;
		}
		final PlayerModel model = renderer.getModel();
		final ModelPart arm = model.getArm(left ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
		final Set<ModelPart> parts = new HashSet<>();
		GrappleLook.collect(arm, parts);
		final Vector3f direction = new Vector3f((float) (toward.x / distance), (float) (toward.y / distance), (float) (toward.z / distance));

		final PoseStack poseStack = context.poseStack();
		poseStack.pushPose();
		poseStack.translate((float) (start.x - eye.x), (float) (start.y - eye.y), (float) (start.z - eye.z));
		poseStack.rotate(new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, direction.x, direction.y, direction.z));
		final int light = minecraft.getEntityRenderDispatcher().getRenderer(player).getPackedLightCoords(player, partialTicks);
		final SubmitNodeCollector collector = context.submitNodeCollector();
		if (NanoLook.cubes(player)) {
			final Identifier skin = player.getSkin().body().texturePath();
			final TileTextures.Tiles tiles = TileTextures.of(skin);
			final float halfU = tiles != null ? tiles.halfU() : 0.0F;
			final float halfV = tiles != null ? tiles.halfV() : 0.0F;
			final float time = VoxelSubmit.clockTicks();
			collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(tiles != null ? tiles.id() : skin), (pose, buffer) -> {
				// the arm's own joint at the corner of the screen, pointing at the spot: lay it straight for this draw
				final float x = arm.x;
				final float y = arm.y;
				final float z = arm.z;
				final float xRot = arm.xRot;
				final float yRot = arm.yRot;
				final float zRot = arm.zRot;
				final boolean visible = arm.visible;
				arm.x = 0.0F;
				arm.y = 0.0F;
				arm.z = 0.0F;
				arm.xRot = 0.0F;
				arm.yRot = 0.0F;
				arm.zRot = 0.0F;
				arm.visible = true;
				final PoseStack strand = new PoseStack();
				strand.last().set(pose);
				VoxelStretch.active = new VoxelStretch.Reach(parts, length, wave, clock, true, thick);
				VoxelRenderer.renderPart(arm, strand, buffer, light, OverlayTexture.NO_OVERLAY, -1, time, 1.0F, halfU, halfV,
					new VoxelLevels.Detail(skin, 0, 1.0F), null, 0);
				VoxelStretch.active = null;
				arm.x = x;
				arm.y = y;
				arm.z = z;
				arm.xRot = xRot;
				arm.yRot = yRot;
				arm.zRot = zRot;
				arm.visible = visible;
			});
		}
		if (com.jaymospowers.client.power.nanite.NanoSettings.glow && glint > 0.0F) {
			collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
				final Matrix4f m = pose.pose();
				final Vector3f from = m.transformPosition(0.0F, 0.05F, 0.0F, new Vector3f());
				final Vector3f to = m.transformPosition(0.0F, (length - 1.5F) / 16.0F, 0.0F, new Vector3f());
				glow(buffer, from, to, 0.75F, reach, clock, latch, glint);
			});
		}
		poseStack.popPose();
		return start.add(direction.x * length / 16.0, direction.y * length / 16.0, direction.z * length / 16.0);
	}
}
