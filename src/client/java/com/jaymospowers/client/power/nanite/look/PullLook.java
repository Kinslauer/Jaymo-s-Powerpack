package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jaymospowers.client.power.nanite.NanoSettings;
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
 * Drops coming to you: a thin thread of cubes flicks out from the player to the drop,
 * catches it, and stays on it, taut, while it's drawn in; it's gone the moment the drop is picked up. In first person it
 * comes from just below your view, so you see it too.
 */
public final class PullLook {
	private PullLook() {
	}

	/** A thread: from which player to which drop, since when (SeedLook.now). */
	private record Thread(int player, int item, double start) {
	}

	/** How long the thread takes to reach the drop (seconds), and the longest it stays (it lets go of a stuck drop). */
	private static final double SHOOT = 0.12;
	private static final double LONGEST = 3.0;
	/** Cubes along the thread: one this often (blocks). */
	private static final double SPACING = 0.14;
	private static final Map<Integer, Thread> THREADS = new HashMap<>();

	public static void receive(final NanoPayloads.Pull message) {
		synchronized (THREADS) {
			THREADS.put(message.item(), new Thread(message.player(), message.item(), SeedLook.now()));
		}
	}

	public static void clear() {
		synchronized (THREADS) {
			THREADS.clear();
		}
	}

	/** How many threads are out (for tests). */
	public static int count() {
		synchronized (THREADS) {
			return THREADS.size();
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
		final List<Thread> threads;
		synchronized (THREADS) {
			if (THREADS.isEmpty()) {
				return;
			}
			THREADS.values().removeIf(thread -> t > thread.start() + LONGEST || minecraft.level.getEntity(thread.item()) == null);
			threads = new ArrayList<>(THREADS.values());
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final List<Bead> beads = new ArrayList<>();
		for (Thread thread : threads) {
			final Entity player = minecraft.level.getEntity(thread.player());
			final Entity item = minecraft.level.getEntity(thread.item());
			if (player == null || item == null || player.isInvisible()) {
				continue;
			}
			// from the waist (in first person, from just below your view, a little out in front)...
			Vec3 from = player.getPosition(partial).add(0.0, player.getBbHeight() * 0.5, 0.0);
			if (player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
				from = eye.add(minecraft.player.getViewVector(partial).scale(0.35)).add(0.0, -0.5, 0.0);
			}
			// ...to the drop's middle
			final Vec3 to = item.getPosition(partial).add(0.0, 0.25, 0.0);
			final double reach = Math.min(1.0, (t - thread.start()) / SHOOT);
			final Vec3 tip = from.add(to.subtract(from).scale(reach));
			final double length = tip.distanceTo(from);
			if (length < 0.05) {
				continue;
			}
			final int count = Math.max(2, (int) Math.ceil(length / SPACING));
			for (int i = 0; i <= count; i++) {
				final double f = i / (double) count;
				// (a slight wave running along it while it reels in)
				final double wave = 0.025 * Math.sin(t * 22.0 - i * 0.8) * Math.sin(Math.PI * f);
				final Vec3 at = from.add(tip.subtract(from).scale(f)).add(wave, wave * 0.6, -wave);
				final boolean lit = NanoSettings.glow && (i + thread.item()) % 6 == 2;
				final int color = SeedLook.GOO[(i * 5 + thread.item()) % SeedLook.GOO.length];
				beads.add(new Bead((float) (at.x - eye.x), (float) (at.y - eye.y), (float) (at.z - eye.z), lit ? 0.018F : 0.024F, color, lit));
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
