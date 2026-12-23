package com.jaymospowers.client.power.nanite.voxel;

import com.jaymospowers.client.power.nanite.NanoLook;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.jaymospowers.client.power.nanite.look.BodyGlow;
import com.jaymospowers.client.power.nanite.look.TileTextures;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.look.ToolLook;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.UvMapping;
import org.jspecify.annotations.Nullable;

/**
 * Stands in for SubmitNodeCollector.submitModel(...): instead of queueing a solid model,
 * it queues our cube geometry. Like vanilla, the model is posed right before it is drawn
 * (drawing happens later in the frame, after every entity has been queued).
 */
public final class VoxelSubmit {
	private VoxelSubmit() {
	}

	private static final int FULL_BRIGHT = 15728880;

	/**
	 * @param tiles the tiled copy of the texture {@code drawType} uses, if it uses one (null: a plain texture)
	 * @param glow the body's light this frame ({@link BodyGlow#NONE} for none)
	 * @param cores whether this layer has the glowing cores (the skin does; armor sits over it)
	 * @param detail how the body is cut into cubes this frame ({@link VoxelLevels#detail})
	 */
	public static void submitModel(
		final OrderedSubmitNodeCollector collector,
		final Model model,
		final Object state,
		final PoseStack poseStack,
		final RenderType vanillaType,
		final RenderType drawType,
		final int light,
		final int overlay,
		final int color,
		final @Nullable UvMapping uvMapping,
		final int outlineColor,
		final float time,
		final float sizeMultiplier,
		final TileTextures.@Nullable Tiles tiles,
		final BodyGlow glow,
		final boolean cores,
		final VoxelLevels.Detail detail
	) {
		submitModel(collector, model, state, poseStack, vanillaType, drawType, light, overlay, color, uvMapping, outlineColor, time, sizeMultiplier, tiles,
			glow, cores, detail, null);
	}

	/** @param sweep a skin change running down the body: this pass draws only its side of the line (null: the whole body) */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void submitModel(
		final OrderedSubmitNodeCollector collector,
		final Model model,
		final Object state,
		final PoseStack poseStack,
		final RenderType vanillaType,
		final RenderType drawType,
		final int light,
		final int overlay,
		final int color,
		final @Nullable UvMapping uvMapping,
		final int outlineColor,
		final float time,
		final float sizeMultiplier,
		final TileTextures.@Nullable Tiles tiles,
		final BodyGlow glow,
		final boolean cores,
		final VoxelLevels.Detail detail,
		final @Nullable MimicSweep sweep
	) {
		submitModel(collector, model, state, poseStack, vanillaType, drawType, light, overlay, color, uvMapping, outlineColor, time, sizeMultiplier, tiles,
			glow, cores, detail, sweep, 1.0F);
	}

	/** @param press how much of a puffed-out box's grow its cubes keep (1: all of it; the suit's flat pieces less, see SuitFit.press) */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void submitModel(
		final OrderedSubmitNodeCollector collector,
		final Model model,
		final Object state,
		final PoseStack poseStack,
		final RenderType vanillaType,
		final RenderType drawType,
		final int light,
		final int overlay,
		final int color,
		final @Nullable UvMapping uvMapping,
		final int outlineColor,
		final float time,
		final float sizeMultiplier,
		final TileTextures.@Nullable Tiles tiles,
		final BodyGlow glow,
		final boolean cores,
		final VoxelLevels.Detail detail,
		final @Nullable MimicSweep sweep,
		final float press
	) {
		final float halfU = tiles != null ? tiles.halfU() : 0.0F;
		final float halfV = tiles != null ? tiles.halfV() : 0.0F;
		final VoxelRenderer.Tool tool = tool(model, state);
		final SuitRenderer.Frame suit = vanillaType.isOutline() ? null : SuitRenderer.frame(model, state, detail.texture(), cores);
		final java.util.Set<net.minecraft.client.model.geom.ModelPart> nozzles = nozzles(model, state);
		// the limb thrusters: those limbs stream out as cubes instead of opening into nozzles
		final com.jaymospowers.client.power.nanite.look.ThrustLook.Pose thrust = nozzles != null && state instanceof FabricRenderState thrustData
			? thrustData.getData(CloudRegistry.THRUST) : null;
		final float loose = thrust != null && thrust.limbs() ? thrust.lit() : 0.0F;
		final float loosePower = thrust != null ? thrust.power() : 0.0F;
		if (!vanillaType.isOutline()) {
			collector.submitCustomGeometry(poseStack, drawType, (pose, buffer) -> {
				NanoLook.pose(model, state);
				VoxelStretch.begin(model, state);
				SuitRenderer.begin(suit, pose);
				VoxelRenderer.nozzles = nozzles;
				VoxelRenderer.loose = loose;
				VoxelRenderer.loosePower = loosePower;
				if (sweep != null) {
					sweep.place(pose);
				}
				MimicSweep.active = sweep;
				SlipView.active = SlipView.of(state, pose);
				VoxelRenderer.press = press;
				VoxelRenderer.renderModel(model.root(), pose, wrap(buffer, uvMapping), light, overlay, color, time, sizeMultiplier, halfU, halfV, detail, tool);
				VoxelRenderer.press = 1.0F;
				SlipView.active = null;
				MimicSweep.active = null;
				VoxelRenderer.nozzles = null;
				VoxelRenderer.loose = 0.0F;
				SuitRenderer.end();
				VoxelStretch.end();
			});
			if (sweep != null && sweep.newSide) {
				// the band of light along the line the change has reached
				collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
					NanoLook.pose(model, state);
					VoxelStretch.begin(model, state);
					MimicSweep.renderBand(model.root(), pose, buffer, sweep, detail);
					VoxelStretch.end();
				});
			}
			if (suit != null && suit.armor) {
				// a nanite armor piece: its lines of light
				if (com.jaymospowers.client.power.nanite.NanoSettings.glow) {
					collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
						NanoLook.pose(model, state);
						VoxelStretch.begin(model, state);
						VoxelRenderer.press = press;
						SuitRenderer.renderGlow(model.root(), pose, buffer, suit, detail, time);
						VoxelRenderer.press = 1.0F;
						VoxelStretch.end();
					});
				}
			} else if (suit != null) {
				// suited up: the mask and gauntlets (plain tiles, given their colors), then their light
				final TileTextures.Tiles plain = TileTextures.white(suit.style());
				collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(plain != null ? plain.id() : com.jaymospowers.client.power.nanite.cloud.CloudDraw.WHITE),
					(pose, buffer) -> {
						NanoLook.pose(model, state);
						VoxelStretch.begin(model, state);
						SuitRenderer.renderPlates(model.root(), pose, buffer, light, overlay, suit, detail, plain != null);
						VoxelStretch.end();
					});
				if (com.jaymospowers.client.power.nanite.NanoSettings.glow) {
					collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
						NanoLook.pose(model, state);
						VoxelStretch.begin(model, state);
						SuitRenderer.renderGlow(model.root(), pose, buffer, suit, detail, time);
						VoxelStretch.end();
					});
				}
			}
			if (glow.any()) {
				collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
					NanoLook.pose(model, state);
					VoxelStretch.begin(model, state);
					VoxelRenderer.renderGlow(model.root(), pose, buffer, glow, time, sizeMultiplier, cores, detail, tool);
					VoxelStretch.end();
				});
			}
		}

		if (outlineColor != 0) {
			final RenderType outlineType = vanillaType.isOutline() ? vanillaType : drawType.outline().orElse(null);
			if (outlineType != null) {
				collector.submitCustomGeometry(poseStack, outlineType, (pose, buffer) -> {
					NanoLook.pose(model, state);
					VoxelStretch.begin(model, state);
					VoxelRenderer.renderModel(
						model.root(), pose, wrap(buffer, uvMapping), FULL_BRIGHT, OverlayTexture.NO_OVERLAY, outlineColor, time, sizeMultiplier,
						halfU, halfV, detail, tool
					);
					VoxelStretch.end();
				});
			}
		}
	}

	/** On thrusters: the limbs (and anything worn over them) whose palms and soles open up into nozzles; null when not flying. */
	private static java.util.@Nullable Set<net.minecraft.client.model.geom.ModelPart> nozzles(final Model model, final Object state) {
		if (!(state instanceof FabricRenderState data) || !(model instanceof HumanoidModel<?> humanoid)) {
			return null;
		}
		final com.jaymospowers.client.power.nanite.look.ThrustLook.Pose thrust = data.getData(CloudRegistry.THRUST);
		if (thrust == null || thrust.lit() < 0.3F) {
			return null;
		}
		final java.util.Set<net.minecraft.client.model.geom.ModelPart> parts = new java.util.HashSet<>(java.util.List.of(
			humanoid.rightArm, humanoid.leftArm, humanoid.rightLeg, humanoid.leftLeg));
		if (model instanceof PlayerModel player) {
			parts.addAll(java.util.List.of(player.rightSleeve, player.leftSleeve, player.rightPants, player.leftPants));
		}
		return parts;
	}

	/** The nano-tool hand to draw for this model, if the player has one out (the skin builds it; armor tucks its forearm away). */
	private static VoxelRenderer.@Nullable Tool tool(final Model model, final Object state) {
		if (!(state instanceof FabricRenderState data) || !(model instanceof HumanoidModel<?> humanoid)) {
			return null;
		}
		final ToolLook.Pose pose = data.getData(CloudRegistry.TOOL);
		if (pose == null || !pose.any()) {
			return null;
		}
		return new VoxelRenderer.Tool(humanoid.getArm(pose.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT), pose, model instanceof PlayerModel, false);
	}

	private static VertexConsumer wrap(final VertexConsumer buffer, final @Nullable UvMapping uvMapping) {
		return uvMapping != null ? uvMapping.wrap(buffer) : buffer;
	}

	/** A steady clock in ticks (20 per second) for things that have no entity age, like the first-person arm. */
	public static float clockTicks() {
		return (float) ((System.nanoTime() % 3_600_000_000_000L) / 50_000_000.0);
	}
}
