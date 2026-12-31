package com.jaymospowers.client.power.zfighter.others;

import com.jaymospowers.power.zfighter.others.WorldDoors;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The doors between worlds ({@link WorldDoors}), drawn: the Latchlight's (and an Arsenal's bare-handed one) is lamplight standing in
 * the air in the shape of a doorway, the Waydial's a round brass gate whose blades draw back. The light in either is that of the
 * world beyond. Until the far side is ready it stands barely ajar. About forty faces each, and nothing at all with none near.
 */
public final class WorldDoorsClient {
	private static final RenderType LIGHT = RenderTypes.entityTranslucentEmissive(Identifier.fromNamespaceAndPath("jaymosnanites", "textures/misc/white.png"));
	/** How far open it stands till the far side's ready, and how long it takes to open and to shut (ticks). */
	private static final float AJAR = 0.22F, OPENS = 8.0F, SHUTS = 8.0F;
	/** How long one stands ({@code WorldDoors.OPEN}), and a list not heard again within this long is dropped (ticks). */
	private static final int STANDS = 400, STALE = 20;
	/** The doorway: half its width, its height, and the glow round it. */
	private static final double HALF = 0.55, HIGH = 2.2, GLOW = 0.16;
	/** The round gate: how high its middle, how wide it opens, its ring, and its blades. */
	private static final double LIFT = 1.12, ROUND = 1.0, RING = 1.16;
	private static final int BLADES = 8, SIDES = 24;
	private static final int LAMP = 0xFFD890, VOID = 0xC49BFF, BRASS = 0xFFC79A48, BRASS_DARK = 0xFF8A6528, BLADE = 0xFF6E5226, BLADE_DARK = 0xFF533C1A;

	private static List<WorldDoors.Seen> doors = List.of();
	private static long heard;

	private WorldDoorsClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(WorldDoors.Near.TYPE, (payload, context) -> {
			doors = payload.doors();
			ClientLevel level = context.client().level;
			heard = level == null ? 0L : level.getGameTime();
		});
		ClientPlayNetworking.registerGlobalReceiver(WorldDoors.Menu.TYPE, (payload, context) -> WorldDoorScreen.open(payload));
		ClientPlayNetworking.registerGlobalReceiver(com.jaymospowers.power.zfighter.farwatch.hold.HoldMenu.Open.TYPE, (payload, context) -> HoldScreen.open(payload));
		LevelRenderEvents.COLLECT_SUBMITS.register(WorldDoorsClient::render);
	}

	private static float ease(float t) {
		float x = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
		return 1.0F - x * x;
	}

	/** How far open {@code door} stands at {@code now} (0-1). */
	private static float open(WorldDoors.Seen door, float now) {
		float ajar = AJAR * ease((now - door.opened()) / OPENS);
		if (door.shuts() == 0L) {
			return ajar * (0.85F + 0.15F * Mth.sin(now * 0.5F));
		}
		return Math.min(Math.max(ajar, ease((now - (door.shuts() - STANDS)) / OPENS)), ease((door.shuts() - now) / SHUTS));
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || doors.isEmpty()) {
			return;
		}
		if (Math.abs(level.getGameTime() - heard) > STALE) {
			doors = List.of();
			return;
		}
		float now = level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		for (WorldDoors.Seen door : doors) {
			float open = open(door, now);
			if (open < 0.02F) {
				continue;
			}
			double rad = Math.toRadians(door.yaw());
			Vec3 normal = new Vec3(-Math.sin(rad), 0.0, Math.cos(rad)), right = new Vec3(normal.z, 0.0, -normal.x), base = door.at().subtract(camera);
			context.submitNodeCollector().submitCustomGeometry(context.poseStack(), LIGHT, (pose, buffer) -> {
				Pen pen = new Pen(buffer, pose, right, normal);
				if (door.how() == WorldDoors.DIAL) {
					gate(pen, base, open, now, door.light());
				} else {
					doorway(pen, base, open, now, door.light(), door.how() == WorldDoors.HANDS ? VOID : LAMP);
				}
			});
		}
	}

	/** Lamplight in the shape of a door: the world's light in the middle, the lamp's round the edge, fading out past it. */
	private static void doorway(Pen pen, Vec3 base, float open, float now, int light, int lamp) {
		double w = HALF * open, h = HIGH * Math.min(1.0F, 0.6F + 0.4F * open), g = GLOW * (1.0 + 0.12 * Math.sin(now * 0.35));
		int edge = 0xF0 << 24 | lamp, middle = 0xD0 << 24 | light, out = lamp;
		pen.quad(at(base, pen.right, -w, 0.0), at(base, pen.right, 0.0, 0.0), at(base, pen.right, 0.0, h), at(base, pen.right, -w, h), edge, middle, middle, edge);
		pen.quad(at(base, pen.right, 0.0, 0.0), at(base, pen.right, w, 0.0), at(base, pen.right, w, h), at(base, pen.right, 0.0, h), middle, edge, edge, middle);
		pen.quad(at(base, pen.right, -w - g, 0.0), at(base, pen.right, -w, 0.0), at(base, pen.right, -w, h), at(base, pen.right, -w - g, h), out, edge, edge, out);
		pen.quad(at(base, pen.right, w, 0.0), at(base, pen.right, w + g, 0.0), at(base, pen.right, w + g, h), at(base, pen.right, w, h), edge, out, out, edge);
		pen.quad(at(base, pen.right, -w, h), at(base, pen.right, w, h), at(base, pen.right, w + g, h + g), at(base, pen.right, -w - g, h + g), edge, edge, out, out);
	}

	/** A brass ring, its blades drawn back as far as it's {@code open}, and the world's light in what they've left. */
	private static void gate(Pen pen, Vec3 base, float open, float now, int light) {
		double hole = ROUND * open, turn = now * 0.02 + (1.0 - open) * 2.0;
		int bright = 0xE8 << 24 | light, pale = 0xE8 << 24 | 0xFFFFFF;
		Vec3 mid = at(base, pen.right, 0.0, LIFT);
		for (int i = 0; i < SIDES; i++) {
			double a = i * Mth.TWO_PI / SIDES, b = (i + 1) * Mth.TWO_PI / SIDES;
			pen.quad(mid, round(mid, pen.right, hole, a), round(mid, pen.right, hole, b), mid, pale, bright, bright, pale);
			int ring = i % 2 == 0 ? BRASS : BRASS_DARK;
			pen.quad(round(mid, pen.right, ROUND, a + turn), round(mid, pen.right, RING, a + turn), round(mid, pen.right, RING, b + turn), round(mid, pen.right, ROUND, b + turn),
				ring, ring, ring, ring);
		}
		if (open < 0.98F) {
			for (int i = 0; i < BLADES; i++) {
				// (each blade leans in from the ring, so the hole they leave turns as it opens)
				double a = i * Mth.TWO_PI / BLADES + turn, b = (i + 1) * Mth.TWO_PI / BLADES + turn, lean = (1.0 - open) * 0.9;
				int c = i % 2 == 0 ? BLADE : BLADE_DARK;
				pen.quad(round(mid, pen.right, hole, a + lean), round(mid, pen.right, ROUND, a), round(mid, pen.right, ROUND, b), round(mid, pen.right, hole, b + lean), c, c, c, c);
			}
		}
	}

	private static Vec3 at(Vec3 base, Vec3 right, double across, double up) {
		return base.add(right.x * across, up, right.z * across);
	}

	private static Vec3 round(Vec3 mid, Vec3 right, double r, double angle) {
		return at(mid, right, Math.cos(angle) * r, Math.sin(angle) * r);
	}

	/** Faces drawn from both sides, a colour at each corner. */
	private record Pen(VertexConsumer buffer, PoseStack.Pose pose, Vec3 right, Vec3 normal) {
		void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int ca, int cb, int cc, int cd) {
			point(a, ca, 1.0F);
			point(b, cb, 1.0F);
			point(c, cc, 1.0F);
			point(d, cd, 1.0F);
			point(d, cd, -1.0F);
			point(c, cc, -1.0F);
			point(b, cb, -1.0F);
			point(a, ca, -1.0F);
		}

		private void point(Vec3 p, int color, float side) {
			this.buffer.addVertex(this.pose, (float) p.x, (float) p.y, (float) p.z).setColor(color).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(this.pose, (float) this.normal.x * side, 0.0F, (float) this.normal.z * side);
		}
	}
}
