package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;
import com.jaymospowers.client.power.nanite.seed.SeedLook;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Long reach: past your usual reach (4.5 blocks), the block you're looking at is outlined
 * in amethyst light, and as you dig it or use it a thin strand of cubes flicks out from your hand to it (staying out while
 * you keep digging), then back.
 */
public final class ReachLook {
	private ReachLook() {
	}

	/** The usual reach (blocks). */
	private static final double USUAL = 4.5;
	/** A flick: how long it takes to go out, stays out, and comes back (seconds). */
	private static final double OUT = 0.11;
	private static final double STAY = 0.12;
	private static final double BACK = 0.14;
	private static final double SPACING = 0.13;

	private static double flickAt = -10.0;
	private static Vec3 flickTo = Vec3.ZERO;
	/** While digging something far off: the strand stays out to it, and how far out it is (0 to 1). */
	private static double tether;

	public static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() && far(player, hit.getLocation())) {
				flick(hit.getLocation());
			}
			return InteractionResult.PASS;
		});
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
			if (level.isClientSide() && Minecraft.getInstance().hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
				&& far(player, hit.getLocation())) {
				flick(hit.getLocation());
			}
			return InteractionResult.PASS;
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(ReachLook::draw);
	}

	private static void flick(final Vec3 to) {
		flickAt = SeedLook.now();
		flickTo = to;
	}

	/** Is this you, reaching farther, and is that past your usual reach? */
	private static boolean far(final Player player, final Vec3 at) {
		return player == Minecraft.getInstance().player && reaching(player) && player.getEyePosition().distanceTo(at) > USUAL;
	}

	private static boolean reaching(final Player player) {
		return NanoAttachments.get(player).feature(NanoFeatures.REACH) && player.blockInteractionRange() > USUAL + 0.5;
	}

	/** Where your hand is, about (first person: low and to the side of the view). */
	private static Vec3 hand(final Minecraft minecraft, final LocalPlayer player, final float partial) {
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final Vec3 look = player.getViewVector(partial);
		final float yaw = Mth.lerp(partial, player.yRotO, player.getYRot()) * Mth.DEG_TO_RAD;
		final double side = player.getMainArm() == HumanoidArm.RIGHT ? 1.0 : -1.0;
		final Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw)).scale(side);
		if (minecraft.options.getCameraType().isFirstPerson()) {
			return eye.add(look.scale(0.55)).add(right.scale(0.32)).add(0.0, -0.3, 0.0);
		}
		return player.getPosition(partial).add(0.0, player.getBbHeight() * 0.62, 0.0).add(right.scale(0.36)).add(look.scale(0.3));
	}

	private record Bead(float x, float y, float z, float half, int color, boolean lit) {
	}

	private static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		final LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null || !reaching(player)) {
			tether = 0.0;
			return;
		}
		final double t = SeedLook.now();
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		// the block past your usual reach
		BlockPos far = null;
		Vec3 farAt = null;
		if (minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
			&& player.getEyePosition(partial).distanceTo(hit.getLocation()) > USUAL) {
			far = hit.getBlockPos();
			farAt = hit.getLocation();
		}
		// the strand: a flick, or held out while digging something far off
		final boolean digging = far != null && minecraft.gameMode != null && minecraft.gameMode.isDestroying() && minecraft.options.keyAttack.isDown();
		tether = Math.clamp(tether + (digging ? 0.2 : -0.25), 0.0, 1.0);
		double out = 0.0;
		Vec3 to = null;
		final double since = t - flickAt;
		if (since >= 0.0 && since < OUT + STAY + BACK) {
			out = since < OUT ? since / OUT : since < OUT + STAY ? 1.0 : 1.0 - (since - OUT - STAY) / BACK;
			to = flickTo;
		}
		if (tether > 0.0 && farAt != null && tether >= out) {
			out = tether;
			to = farAt;
		}
		final List<Bead> beads = new ArrayList<>();
		if (to != null && out > 0.0) {
			final Vec3 from = hand(minecraft, player, partial);
			final Vec3 tip = from.add(to.subtract(from).scale(Math.sqrt(out)));
			final double length = tip.distanceTo(from);
			final int count = Math.max(2, (int) Math.ceil(length / SPACING));
			for (int i = 0; i <= count; i++) {
				final double f = i / (double) count;
				final double wiggle = 0.015 * Math.sin(t * 30.0 + i * 1.1) * (1.0 - f * 0.5);
				final Vec3 at = from.add(tip.subtract(from).scale(f)).add(wiggle, wiggle - 0.06 * Math.sin(Math.PI * f) * (1.0 - out * 0.6), -wiggle);
				// (light running out along it)
				final boolean lit = (i + (int) (t * 24.0)) % 6 == 0 || i == count;
				final float half = (float) ((lit ? 0.02 : 0.026) * (0.55 + 0.45 * Math.min(1.0, f * 4.0)));
				beads.add(new Bead((float) (at.x - eye.x), (float) (at.y - eye.y), (float) (at.z - eye.z), half,
					SeedLook.GOO[(i * 7) % SeedLook.GOO.length], lit));
			}
		}
		final BlockPos outlined = far;
		if (beads.isEmpty() && outlined == null) {
			return;
		}
		final PoseStack poseStack = context.poseStack();
		final int light = 15728880;
		if (!beads.isEmpty()) {
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(CloudDraw.WHITE), (pose, buffer) -> {
				final CubeBatch batch = CubeBatch.of(pose);
				for (Bead bead : beads) {
					if (!bead.lit()) {
						batch.cube(buffer, bead.x(), bead.y(), bead.z(), bead.half(), bead.color(), light, OverlayTexture.NO_OVERLAY, true);
					}
				}
			});
		}
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final Matrix4f m = pose.pose();
			final Vector3f p = new Vector3f();
			final Vector3f axis = new Vector3f();
			final float[] axes = new float[9];
			for (Bead bead : beads) {
				if (!bead.lit()) {
					continue;
				}
				for (int j = 0; j < 3; j++) {
					m.transformDirection(j == 0 ? bead.half() : 0.0F, j == 1 ? bead.half() : 0.0F, j == 2 ? bead.half() : 0.0F, axis);
					axes[j * 3] = axis.x;
					axes[j * 3 + 1] = axis.y;
					axes[j * 3 + 2] = axis.z;
				}
				m.transformPosition(bead.x(), bead.y(), bead.z(), p);
				Glow.box(buffer, p.x, p.y, p.z, axes, Glow.color(0.9F, 0.55F));
			}
			if (outlined != null) {
				// its outline: the block's twelve edges as thin lines of amethyst light, breathing
				final float pulse = (float) (0.55 + 0.25 * Math.sin(t * 5.0));
				final int color = Glow.color(pulse, 0.35F);
				final double ox = outlined.getX() - eye.x;
				final double oy = outlined.getY() - eye.y;
				final double oz = outlined.getZ() - eye.z;
				final float thin = 0.012F;
				final float grow = 0.004F;
				for (int k = 0; k < 12; k++) {
					// edges along x (4), along y (4), along z (4)
					final int along = k / 4;
					final int a = k % 2;
					final int b = k / 2 % 2;
					final double cx = ox + (along == 0 ? 0.5 : a == 0 ? -grow : 1.0 + grow);
					final double cy = oy + (along == 1 ? 0.5 : (along == 0 ? a : b) == 0 ? -grow : 1.0 + grow);
					final double cz = oz + (along == 2 ? 0.5 : b == 0 ? -grow : 1.0 + grow);
					for (int j = 0; j < 3; j++) {
						final float h = j == along ? 0.5F + grow : thin;
						m.transformDirection(j == 0 ? h : 0.0F, j == 1 ? h : 0.0F, j == 2 ? h : 0.0F, axis);
						axes[j * 3] = axis.x;
						axes[j * 3 + 1] = axis.y;
						axes[j * 3 + 2] = axis.z;
					}
					m.transformPosition((float) cx, (float) cy, (float) cz, p);
					Glow.box(buffer, p.x, p.y, p.z, axes, color);
				}
			}
		});
	}
}
