package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;
import com.jaymospowers.client.power.nanite.seed.SeedLook;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * A nanite spider's strand (see mob.NaniteMobTricks): a line of grey cubes shooting out of its mouth to whoever it's
 * after, sagging a little, a few of its cubes lit; once it's caught them it goes taut while it reels them in.
 */
public final class StrandLook {
	private StrandLook() {
	}

	/** A strand out: from whom to whom, since when, how long it takes to reach, and until when. */
	private record Strand(int from, int to, double start, double shoot, double until) {
	}

	/** Cubes along the strand: one this often (blocks). */
	private static final double SPACING = 0.16;
	private static final Map<Integer, Strand> STRANDS = new HashMap<>();

	public static void receive(final NanoPayloads.Strand message) {
		final double t = SeedLook.now();
		synchronized (STRANDS) {
			if (message.total() <= 0) {
				STRANDS.remove(message.from());
			} else {
				STRANDS.put(message.from(), new Strand(message.from(), message.to(), t, message.shoot() / 20.0, t + message.total() / 20.0));
			}
		}
	}

	public static void clear() {
		synchronized (STRANDS) {
			STRANDS.clear();
		}
	}

	private record Bead(float x, float y, float z, float half, int color, boolean lit) {
	}

	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		final double t = SeedLook.now();
		final List<Strand> strands;
		synchronized (STRANDS) {
			if (STRANDS.isEmpty()) {
				return;
			}
			STRANDS.values().removeIf(s -> t > s.until() + 0.2);
			strands = new ArrayList<>(STRANDS.values());
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final List<Bead> beads = new ArrayList<>();
		for (Strand strand : strands) {
			final Entity spider = minecraft.level.getEntity(strand.from());
			final Entity target = minecraft.level.getEntity(strand.to());
			if (spider == null || target == null) {
				continue;
			}
			// out of its mouth (the front of its head)...
			final Vec3 look = Vec3.directionFromRotation(0.0F, spider.getYRot());
			final Vec3 from = spider.getPosition(partial).add(0.0, spider.getBbHeight() * 0.55, 0.0).add(look.scale(spider.getBbWidth() * 0.45));
			// ...to their middle (in first person, to just below your eyes)
			Vec3 to = target.getPosition(partial).add(0.0, target.getBbHeight() * 0.6, 0.0);
			if (target == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
				to = eye.add(0.0, -0.45, 0.0);
			}
			final double reach = Math.min(1.0, (t - strand.start()) / Math.max(0.05, strand.shoot()));
			final Vec3 tip = from.add(to.subtract(from).scale(reach));
			final double length = tip.distanceTo(from);
			final int count = Math.max(2, (int) Math.ceil(length / SPACING));
			// slack while it flies, taut once it's caught them
			final double sag = reach < 1.0 ? 0.25 * length / 6.0 : 0.04;
			for (int i = 0; i <= count; i++) {
				final double f = i / (double) count;
				final double droop = sag * Math.sin(Math.PI * f);
				final double wiggle = 0.02 * Math.sin(t * 25.0 + i * 0.9);
				final Vec3 at = from.add(tip.subtract(from).scale(f)).add(wiggle, -droop + wiggle, -wiggle);
				final boolean lit = i % 7 == 3;
				final int color = SeedLook.GOO[(i * 7 + strand.from()) % SeedLook.GOO.length];
				beads.add(new Bead((float) (at.x - eye.x), (float) (at.y - eye.y), (float) (at.z - eye.z), lit ? 0.022F : 0.03F, color, lit));
			}
		}
		if (beads.isEmpty()) {
			return;
		}
		final PoseStack poseStack = context.poseStack();
		final int light = 15728880;
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(CloudDraw.WHITE), (pose, buffer) -> {
			final CubeBatch batch = CubeBatch.of(pose);
			for (Bead bead : beads) {
				if (!bead.lit()) {
					batch.cube(buffer, bead.x(), bead.y(), bead.z(), bead.half(), bead.color(), light, OverlayTexture.NO_OVERLAY, true);
				}
			}
		});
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
				Glow.box(buffer, p.x, p.y, p.z, axes, Glow.color(0.85F, 0.5F));
			}
		});
	}
}
