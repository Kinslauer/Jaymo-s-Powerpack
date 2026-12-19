package com.jaymoskingdoms.client;

import com.jaymoskingdoms.StoneSense;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The Stoneborn's Seismic Sense and Earth Search on their own screen ({@link StoneSense}): each creature the pulse felt is
 * outlined through the walls in its colour (the glow, {@code MinecraftGlowMixin}; the colour, {@code StoneSenseColorMixin})
 * with a line running to it from the chest, and the ore Earth Search found has a line and a box. They fade out at the end.
 */
public final class StoneSenseClient {
	private record Felt(int colour, long until) {
	}

	private static final Map<Integer, Felt> CREATURES = new HashMap<>();
	private static final List<BlockPos> ORES = new ArrayList<>();
	private static long oresUntil;

	private StoneSenseClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(StoneSense.Felt.TYPE, (payload, context) -> {
			ClientLevel level = Minecraft.getInstance().level;
			if (level == null) {
				return;
			}
			long until = level.getGameTime() + payload.ticks();
			if (!payload.ids().isEmpty()) {
				CREATURES.clear();
				for (int i = 0; i < payload.ids().size(); i++) {
					CREATURES.put(payload.ids().get(i), new Felt(payload.colours().get(i), until));
				}
			}
			if (!payload.ores().isEmpty()) {
				ORES.clear();
				ORES.addAll(payload.ores());
				oresUntil = until;
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(StoneSenseClient::render);
	}

	/** The colour {@code entity} is felt in on this screen now, or -1. */
	public static int colour(Entity entity) {
		Felt felt = CREATURES.get(entity.getId());
		// in colour-blind colours when that switch is on (Andy's accessibility picks, 2026-12-19)
		return felt == null || entity.level().getGameTime() > felt.until ? -1 : ColourBlind.stone(felt.colour);
	}

	/** Whether {@code entity} is felt through the walls on this screen. */
	public static boolean senses(Entity entity) {
		return colour(entity) >= 0;
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		LocalPlayer player = minecraft.player;
		if (level == null || player == null) {
			return;
		}
		long now = level.getGameTime();
		CREATURES.values().removeIf(f -> now > f.until);
		if (now > oresUntil) {
			ORES.clear();
		}
		if (CREATURES.isEmpty() && ORES.isEmpty()) {
			return;
		}
		float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		Vec3 chest = player.getPosition(partialTick).add(0.0, player.getBbHeight() * 0.55, 0.0).subtract(camera);
		float width = minecraft.gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth * 1.5F;
		PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, buffer) -> {
			for (Map.Entry<Integer, Felt> e : CREATURES.entrySet()) {
				Entity entity = level.getEntity(e.getKey());
				if (entity == null) {
					continue;
				}
				int color = ARGB.color(alpha(e.getValue().until - now), ColourBlind.stone(e.getValue().colour));
				Vec3 to = entity.getPosition(partialTick).add(0.0, entity.getBbHeight() * 0.5, 0.0).subtract(camera);
				segment(buffer, pose, chest, to, color, width);
			}
			int ore = ARGB.color(alpha(oresUntil - now), StoneSense.ORE);
			for (BlockPos pos : ORES) {
				Vec3 c = Vec3.atCenterOf(pos).subtract(camera);
				segment(buffer, pose, chest, c, ore, width);
				box(buffer, pose, c, ore, width);
			}
		});
	}

	/** Bright, then fading over the last second. */
	private static int alpha(long left) {
		return (int) Math.max(30, Math.min(230, left * 230 / 20));
	}

	private static void segment(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, int color, float width) {
		Vec3 n = b.subtract(a).normalize();
		buffer.addVertex(pose, (float) a.x, (float) a.y, (float) a.z).setColor(color).setNormal(pose, (float) n.x, (float) n.y, (float) n.z).setLineWidth(width);
		buffer.addVertex(pose, (float) b.x, (float) b.y, (float) b.z).setColor(color).setNormal(pose, (float) n.x, (float) n.y, (float) n.z).setLineWidth(width);
	}

	private static void box(VertexConsumer buffer, PoseStack.Pose pose, Vec3 c, int color, float width) {
		double h = 0.5;
		Vec3[] p = new Vec3[8];
		for (int i = 0; i < 8; i++) {
			p[i] = c.add((i & 1) == 0 ? -h : h, (i & 2) == 0 ? -h : h, (i & 4) == 0 ? -h : h);
		}
		int[][] edges = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
		for (int[] e : edges) {
			segment(buffer, pose, p[e[0]], p[e[1]], color, width);
		}
	}
}
