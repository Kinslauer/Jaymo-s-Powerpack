package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The jets: while a player flies on thrusters, light pours out of their palms and the soles of their feet.
 * Each jet comes out of the end of its arm or leg and points the way the limb points, so hovering (arms
 * down) they fire at the ground, and in a flight (arms drawn back along the body) they stream out behind.
 *
 * A jet is a glowing disc in the palm or sole (where the cubes open up into a nozzle), a white-hot core and a
 * cyan plume that flickers, and through it a spray of the nanites' own tiny lit cubes, spat out of the nozzle and
 * gone in a blink. On the boosters the plume stretches out and shows two bright knots, like the shock diamonds in
 * a real rocket's exhaust, and the spray thickens.
 */
public final class ThrustJets extends RenderLayer<AvatarRenderState, PlayerModel> {
	public ThrustJets(final RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	/** Per player: when its jets last sprayed (seconds), and how much spray each jet has built up toward its next cube. */
	private static final java.util.Map<Integer, float[]> SPRAY = new java.util.HashMap<>();
	private static final int[] SPRAY_COLORS = {0xFFF6E9FF, 0xFFD8A9FA, 0xFFA856F0, 0xFF8E2CE1};

	/** Jet length (blocks) at a hover, for an arm and for a leg. */
	private static final float ARM_JET = 0.5F;
	private static final float LEG_JET = 0.62F;

	@Override
	public void submit(
		final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state, final float yRot, final float xRot
	) {
		final ThrustLook.Pose thrust = ((FabricRenderState) state).getData(CloudRegistry.THRUST);
		if (thrust == null || !thrust.any() || state.isInvisible || state.isSpectator) {
			return;
		}
		final PlayerModel model = this.getParentModel();
		final ModelPart[] limbs = {model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
		final PoseStack.Pose[] poses = new PoseStack.Pose[limbs.length];
		final float[][] ends = new float[limbs.length][];
		for (int i = 0; i < limbs.length; i++) {
			final List<ModelPart.Cube> cubes = ((ModelPartAccessor) (Object) limbs[i]).nanotech$getCubes();
			if (!limbs[i].visible || cubes.isEmpty()) {
				continue;
			}
			final ModelPart.Cube box = cubes.get(0);
			ends[i] = new float[] {(box.minX + box.maxX) * 0.5F / 16.0F, box.maxY / 16.0F, (box.minZ + box.maxZ) * 0.5F / 16.0F};
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			limbs[i].translateAndRotate(poseStack);
			poses[i] = poseStack.last().copy();
			poseStack.popPose();
		}
		spray(state.id, poses, ends, thrust);
		if (thrust.limbs()) {
			return; // the limb thrusters: no light, the limbs themselves stream out as cubes (VoxelRenderer), shedding a few lit ones
		}
		collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			for (int i = 0; i < limbs.length; i++) {
				if (poses[i] != null) {
					jet(buffer, poses[i].pose(), ends[i], i >= 2 ? LEG_JET : ARM_JET, thrust, i);
				}
			}
		});
	}

	/** Each jet spits out tiny lit nanite cubes, faster the harder it's firing; they fly out with the plume and are gone. */
	private static void spray(final int id, final PoseStack.Pose[] poses, final float[][] ends, final ThrustLook.Pose thrust) {
		final float[] last = SPRAY.computeIfAbsent(id, k -> new float[] {thrust.time(), 0.0F, 0.0F, 0.0F, 0.0F});
		final float dt = Mth.clamp(thrust.time() - last[0], 0.0F, 0.1F);
		last[0] = thrust.time();
		if (SPRAY.size() > 64) {
			SPRAY.clear();
		}
		if (dt <= 0.0F || thrust.lit() < 0.05F) {
			return;
		}
		final net.minecraft.world.phys.Vec3 camera = net.minecraft.client.Minecraft.getInstance().gameRenderer.mainCamera().position();
		final float power = thrust.power();
		final float rate = (35.0F + 70.0F * Math.min(power, 1.0F) + 140.0F * Math.max(power - 1.0F, 0.0F)) * thrust.lit() * (thrust.limbs() ? 0.4F : 1.0F);
		final Vector3f nozzle = new Vector3f();
		final Vector3f out = new Vector3f();
		for (int i = 0; i < poses.length; i++) {
			if (poses[i] == null) {
				continue;
			}
			last[1 + i] += rate * dt;
			if (last[1 + i] < 1.0F) {
				continue;
			}
			final Matrix4f limb = poses[i].pose();
			limb.transformPosition(ends[i][0], ends[i][1], ends[i][2], nozzle);
			limb.transformDirection(0.0F, 1.0F, 0.0F, out);
			final float scale = out.length();
			if (scale < 1.0E-5F) {
				continue;
			}
			out.div(scale);
			while (last[1 + i] >= 1.0F) {
				last[1 + i] -= 1.0F;
				final float speed = (4.5F + 4.0F * (float) Math.random()) * (0.8F + 0.35F * Math.min(power, 1.6F)) * scale;
				final float spread = 0.7F * scale;
				Dust.nanite(camera.x + nozzle.x, camera.y + nozzle.y, camera.z + nozzle.z,
					out.x * speed + ((float) Math.random() - 0.5F) * spread, out.y * speed + ((float) Math.random() - 0.5F) * spread,
					out.z * speed + ((float) Math.random() - 0.5F) * spread, 0.07F + 0.09F * (float) Math.random(),
					SPRAY_COLORS[(int) (Math.random() * SPRAY_COLORS.length)], 0.5F / 16.0F * (0.3F + 0.3F * (float) Math.random()) * scale,
					0.0F, 5.0F, Dust.NO_FLOOR, -1, 0.0F, true);
			}
		}
	}

	/** One jet, out of the end of a limb ({@code end}: the middle of its palm or sole, in the limb's own space). */
	private static void jet(final VertexConsumer buffer, final Matrix4f limb, final float[] end, final float base, final ThrustLook.Pose thrust, final int seed) {
		final float lit = thrust.lit();
		final float power = thrust.power();
		final float time = thrust.time();
		// lighting up flares the jets for a moment
		final float flare = thrust.on() ? 0.55F * Math.max(0.0F, 1.0F - thrust.seconds() / 0.35F) : 0.0F;
		final float flicker = 0.9F + 0.1F * Mth.sin(time * 31.0F + seed * 1.7F) * Mth.sin(time * 17.3F + seed * 2.9F);
		final float length = base * lit * flicker * (0.75F + 0.3F * Math.min(power, 1.0F) + 0.55F * Math.max(power - 1.0F, 0.0F) + flare);

		final Vector3f nozzle = limb.transformPosition(end[0], end[1] + 0.004F, end[2], new Vector3f());
		final Vector3f out = limb.transformDirection(0.0F, 1.0F, 0.0F, new Vector3f());
		final Vector3f across = limb.transformDirection(1.0F, 0.0F, 0.0F, new Vector3f());
		final Vector3f through = limb.transformDirection(0.0F, 0.0F, 1.0F, new Vector3f());
		// the limb's axes are as long as the player is big (1 for a normal player)
		final float scale = out.length();
		if (scale < 1.0E-5F) {
			return;
		}
		out.div(scale);
		across.normalize();
		through.normalize();
		final int hot = Glow.color(0.95F * lit, 1.0F);
		// the glowing disc in the palm or sole, and the ring around it
		final float disc = 1.15F / 16.0F * scale;
		final float thin = 0.006F * scale;
		Glow.box(buffer, nozzle.x, nozzle.y, nozzle.z, new float[] {
			across.x * disc, across.y * disc, across.z * disc,
			out.x * thin, out.y * thin, out.z * thin,
			through.x * disc, through.y * disc, through.z * disc
		}, hot);
		if (length < 0.01F) {
			return;
		}
		final float jet = length * scale;
		// the white-hot core, the longer cyan plume around it, and a faint glow around all of it
		Glow.streak(buffer, nozzle.x, nozzle.y, nozzle.z, nozzle.x + out.x * jet * 0.5F, nozzle.y + out.y * jet * 0.5F, nozzle.z + out.z * jet * 0.5F,
			0.13F * scale, hot, Glow.color(0.35F * lit, 0.85F));
		Glow.streak(buffer, nozzle.x, nozzle.y, nozzle.z, nozzle.x + out.x * jet, nozzle.y + out.y * jet, nozzle.z + out.z * jet,
			0.19F * scale, Glow.color(0.55F * lit, 0.35F), Glow.clear(Glow.color(0.55F * lit, 0.2F)));
		Glow.streak(buffer, nozzle.x, nozzle.y, nozzle.z, nozzle.x + out.x * jet * 0.75F, nozzle.y + out.y * jet * 0.75F, nozzle.z + out.z * jet * 0.75F,
			0.32F * scale, Glow.color(0.15F * lit, 0.1F), Glow.clear(Glow.color(0.15F * lit, 0.1F)));
		// on the boosters: shock diamonds, two bright knots down the plume
		final float diamonds = Mth.clamp((power - 1.15F) / 0.5F, 0.0F, 1.0F) * lit;
		if (diamonds > 0.01F) {
			for (int k = 1; k <= 2; k++) {
				final float at = jet * (0.22F + 0.25F * k);
				final float size = (0.035F - 0.008F * k) * scale;
				final float x = nozzle.x + out.x * at;
				final float y = nozzle.y + out.y * at;
				final float z = nozzle.z + out.z * at;
				Glow.box(buffer, x, y, z, new float[] {
					across.x * size, across.y * size, across.z * size,
					out.x * size * 1.6F, out.y * size * 1.6F, out.z * size * 1.6F,
					through.x * size, through.y * size, through.z * size
				}, Glow.color(0.75F * diamonds, 1.0F));
			}
		}
	}
}
