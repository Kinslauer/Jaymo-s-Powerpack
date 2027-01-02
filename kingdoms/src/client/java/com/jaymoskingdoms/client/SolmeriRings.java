package com.jaymoskingdoms.client;

import com.jaymoskingdoms.GravitasPlayers;
import com.jaymoskingdoms.SolmeriFlight;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The sonic boom's rings: ported from baranhan's Viltrumite Flight (its MachDiskManager; All Rights Reserved, ported with the
 * author's written leave, see licenses/viltrumite/PERMISSION.md). When a Solmeri ({@code SolmeriFlight}) passes
 * {@link SolmeriFlight#BOOM_AT}, three rings of pale light are left behind them, a few blocks apart and facing the way they
 * fly, and each swells out from a body's width to {@link #REACH} blocks and fades in {@link #LIFE} milliseconds. Drawn as its
 * blocky pixel ring, as the original is.
 */
final class SolmeriRings {
	/** How long a ring lasts (ms), its first and last radius (blocks), how far apart the three are, and the delay between them. */
	static final long LIFE = 1200L, DELAY = 100L;
	static final float START = 1.5F, REACH = 25.0F, SPACING = 4.0F;
	/** Its colour, and how many pixels across its radius is at first and at the last (the ring is drawn in a pixel grid). */
	static final float RED = 220 / 255.0F, GREEN = 240 / 255.0F, BLUE = 1.0F, PIXELS_FROM = 12.0F, PIXELS_TO = 64.0F, BAND = 1.5F;

	private record Ring(Vec3 pos, float yaw, float pitch, long start) {
	}

	private static final List<Ring> RINGS = new ArrayList<>();
	private static final Map<UUID, Boolean> WAS = new HashMap<>();

	private SolmeriRings() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(SolmeriRings::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(SolmeriRings::render);
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null) {
			RINGS.clear();
			WAS.clear();
			return;
		}
		for (Player player : minecraft.level.players()) {
			float throttle = player == minecraft.player ? SolmeriFlight.localThrottle : SolmeriFlight.throttle(player);
			boolean fast = GravitasPlayers.flying(player) && throttle >= SolmeriFlight.BOOM_AT;
			boolean was = WAS.getOrDefault(player.getUUID(), false);
			if (fast && !was) {
				Vec3 look = player.getLookAngle();
				Vec3 centre = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
				long now = System.currentTimeMillis();
				for (int i = 0; i < 3; i++) {
					RINGS.add(new Ring(centre.subtract(look.scale(i * SPACING)), player.getYRot(), player.getXRot(), now + i * DELAY));
				}
			}
			WAS.put(player.getUUID(), fast);
		}
		WAS.keySet().removeIf(id -> minecraft.level.getPlayerByUUID(id) == null);
	}

	private static void render(LevelRenderContext context) {
		if (RINGS.isEmpty()) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poseStack = context.poseStack();
		long now = System.currentTimeMillis();
		for (Iterator<Ring> it = RINGS.iterator(); it.hasNext();) {
			Ring ring = it.next();
			long age = now - ring.start();
			if (age < 0L) {
				continue;
			}
			if (age > LIFE) {
				it.remove();
				continue;
			}
			float progress = age / (float)LIFE;
			float radius = Mth.lerp(progress, START, REACH);
			float fade = Math.max(0.0F, 1.0F - progress);
			// (an additive light, added on by its alpha; Complementary takes a dark colour for a lightning bolt and paints it solid)
			int colour = ARGB.colorFromFloat(fade, RED, GREEN, BLUE);
			float outer = Math.max(1.0F, Mth.lerp(progress, PIXELS_FROM, PIXELS_TO));
			float pixel = radius / outer, inner = Math.max(0.0F, outer - BAND);
			poseStack.pushPose();
			poseStack.translate(ring.pos().x - camera.x, ring.pos().y - camera.y, ring.pos().z - camera.z);
			poseStack.rotateDegrees(Axis.YP, -ring.yaw());
			poseStack.rotateDegrees(Axis.XP, ring.pitch());
			int loop = (int)outer + 1;
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
				for (int x = 0; x <= loop; x++) {
					for (int y = 0; y <= loop; y++) {
						float d = Mth.sqrt(x * x + y * y);
						if (d > outer + 0.3F || d < inner - 0.3F) {
							continue;
						}
						pixel(buffer, pose, x, y, pixel, colour);
						if (x != 0) {
							pixel(buffer, pose, -x, y, pixel, colour);
						}
						if (y != 0) {
							pixel(buffer, pose, x, -y, pixel, colour);
						}
						if (x != 0 && y != 0) {
							pixel(buffer, pose, -x, -y, pixel, colour);
						}
					}
				}
			});
			poseStack.popPose();
		}
	}

	/** One square of the ring, both faces. */
	private static void pixel(VertexConsumer buffer, PoseStack.Pose pose, int gx, int gy, float size, int colour) {
		float cx = gx * size, cy = gy * size, half = size * 0.5F;
		buffer.addVertex(pose, cx - half, cy - half, 0.0F).setColor(colour);
		buffer.addVertex(pose, cx + half, cy - half, 0.0F).setColor(colour);
		buffer.addVertex(pose, cx + half, cy + half, 0.0F).setColor(colour);
		buffer.addVertex(pose, cx - half, cy + half, 0.0F).setColor(colour);
		buffer.addVertex(pose, cx - half, cy + half, 0.0F).setColor(colour);
		buffer.addVertex(pose, cx + half, cy + half, 0.0F).setColor(colour);
		buffer.addVertex(pose, cx + half, cy - half, 0.0F).setColor(colour);
		buffer.addVertex(pose, cx - half, cy - half, 0.0F).setColor(colour);
	}
}
