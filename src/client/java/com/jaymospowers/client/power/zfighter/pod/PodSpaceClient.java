package com.jaymospowers.client.power.zfighter.pod;

import com.jaymospowers.client.power.zfighter.FlightClient;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pod.PodFlight;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * What is out in deep space round a pod on a crossing ({@code PodSpace}), drawn where it is: rock fields (lumps of the stone of
 * the world they broke from), a derelict pod tumbling slowly, gutted once it is stripped, raider pods in their red, their bolts of
 * fire, and a Galactic Patrol post (a hub on two arms, its panels out). Dust hangs in the dark round the pod and streams past it,
 * so you feel the speed. Only the pod's pilot and passenger see these (they are the crossing's, not the world's). Positions come
 * from the last two {@link PodFlight.State}s, smoothed between.
 */
public final class PodSpaceClient {
	// ---- tuning ----
	/** Beyond this (blocks) nothing is drawn: past it the dark has it anyway. */
	static final double DRAW_RANGE = 320.0;
	/** A rock's lumps: rings and segments round it, and how far its face rises and falls (share of its size). */
	static final int ROCK_RINGS = 6, ROCK_SEGMENTS = 10;
	static final float ROCK_LUMP = 0.32F;
	/** How much bigger a raider's pod and a derelict are drawn than a pod you fly (they are seen far off). */
	static final float RAIDER_SCALE = 2.6F, WRECK_SCALE = 2.4F;
	/** A raider's red, a derelict's grey, a stripped one's darker grey. */
	static final int RAIDER_TINT = 0xFFE0706A, WRECK_TINT = 0xFF9A9A9A, GUTTED_TINT = 0xFF5A5A5A;
	/** A bolt of raider fire: its colour and size. */
	static final int BOLT_RGB = 0xFF8A40;
	static final float BOLT_SIZE = 1.2F;
	/** Dust: the cells it hangs in (blocks), how many cells either way, how big a speck is, and how long a streak per block a tick of speed. */
	static final double DUST_CELL = 9.0;
	static final int DUST_REACH = 3;
	static final float DUST_SIZE = 0.05F, DUST_STREAK = 1.6F;
	/** Faster than this (blocks a tick) isn't flying: a jump's end, or a snare's. */
	static final double FASTEST = 14.0;
	/** How fast the dark seems to run past in a jump (blocks a tick), for the streaks. */
	static final double LEAP_RUSH = 7.0;
	/** How much longer the streaks are at full boost (times as long again). */
	static final float DUST_RUSH = 2.2F;

	/** The stone of each world a rock may break from, by index (home first, then the far worlds in order; the giant, the Reef). */
	private static final Identifier[] STONES = {
		mc("cobblestone"), mc("andesite"), mc("granite"), mc("packed_ice"), mc("blackstone"), mc("obsidian"), mc("mossy_cobblestone"), mc("stone_bricks"),
		mc("calcite"), mc("blackstone")};
	private static final Identifier IRON = mc("iron_block"), PANEL = mc("light_blue_stained_glass"), WHITE = mc("white_concrete");
	private static final String[] RAIDER_PARTS = {"keel", "fin_l", "fin_r", "fin_b", "bell", "tank", "plate_f", "plate_r", "plate_b", "plate_l", "mast"};
	private static final String[] WRECK_PARTS = {"keel", "fin_r", "bell", "plate_f", "plate_b", "gash_f", "gash_b"};

	private PodSpaceClient() {
	}

	private static Identifier mc(String block) {
		return Identifier.withDefaultNamespace("textures/block/" + block + ".png");
	}

	public static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(PodSpaceClient::render);
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		PodFlight.State state = FlightClient.state();
		if (state == null || state.phase() != PodFlight.PHASE_SPACE || minecraft.level == null) {
			return;
		}
		PodFlight.State before = FlightClient.previous();
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float t = FlightClient.between(partial);
		Map<Integer, PodFlight.Obj> was = new HashMap<>();
		if (before != null) {
			for (PodFlight.Obj o : before.objs()) {
				was.put(o.id(), o);
			}
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poseStack = context.poseStack();
		SubmitNodeCollector collector = context.submitNodeCollector();
		float time = minecraft.level.getGameTime() + partial;
		Vec3 pod = new Vec3(state.x(), state.y(), state.z());
		for (PodFlight.Obj o : state.objs()) {
			PodFlight.Obj p = was.getOrDefault(o.id(), o);
			Vec3 at = new Vec3(Mth.lerp(t, p.x(), o.x()), Mth.lerp(t, p.y(), o.y()), Mth.lerp(t, p.z(), o.z()));
			Vec3 rel = at.subtract(camera);
			if (rel.length() > DRAW_RANGE + o.r()) {
				continue;
			}
			switch (o.kind()) {
				case PodFlight.ROCK -> rock(collector, poseStack, rel, o, time);
				case PodFlight.WRECK -> pod(collector, poseStack, rel, WRECK_PARTS, WRECK_SCALE, o.f() <= 0.0F && o.id() != state.toolTarget() ? GUTTED_TINT : WRECK_TINT,
					time * 0.6F + o.id() * 47.0F, (time * 0.35F + o.id() * 13.0F) % 360.0F);
				case PodFlight.RAIDER -> {
					Vec3 face = pod.subtract(at);
					float yaw = (float) Math.toDegrees(Math.atan2(-face.x, face.z));
					pod(collector, poseStack, rel, RAIDER_PARTS, RAIDER_SCALE * (o.tag() == 1 ? 1.25F : 1.0F), RAIDER_TINT, yaw, 0.0F);
				}
				case PodFlight.BOLT -> bolt(collector, poseStack, rel);
				case PodFlight.POST -> post(collector, poseStack, rel, o, time);
				default -> {
				}
			}
		}
		dust(collector, poseStack, camera, state, before == null ? state : before);
	}

	// ---------------------------------------------------------------- rocks

	/** A lumpy rock of the stone it broke from, turning slowly, as big as it is. */
	private static void rock(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, PodFlight.Obj o, float time) {
		int ore = Mth.clamp(o.tag() - 1, ZFighterSpace.HOME_INDEX, STONES.length - 2) + 1;
		RenderType type = RenderTypes.entitySolid(STONES[ore]);
		float r = o.r();
		int id = o.id();
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		poseStack.rotate(Axis.YP.rotationDegrees(time * 0.3F + id * 37.0F));
		poseStack.rotate(Axis.XP.rotationDegrees(id * 23.0F));
		collector.submitCustomGeometry(poseStack, type, (pose, buffer) -> {
			float[][][] at = new float[ROCK_RINGS + 1][ROCK_SEGMENTS][];
			for (int i = 0; i <= ROCK_RINGS; i++) {
				double lat = Math.PI * i / ROCK_RINGS - Math.PI / 2.0;
				for (int j = 0; j < ROCK_SEGMENTS; j++) {
					double lon = Math.PI * 2.0 * j / ROCK_SEGMENTS;
					boolean pole = i == 0 || i == ROCK_RINGS;
					float size = r * (pole ? 0.8F : 1.0F - ROCK_LUMP + ROCK_LUMP * 2.0F * lump(id, i, j));
					// a little flattened, as most rocks are
					at[i][j] = new float[] {(float) (Math.cos(lat) * Math.cos(lon)) * size, (float) Math.sin(lat) * size * 0.8F,
						(float) (Math.cos(lat) * Math.sin(lon)) * size};
				}
			}
			for (int i = 0; i < ROCK_RINGS; i++) {
				for (int j = 0; j < ROCK_SEGMENTS; j++) {
					int k = (j + 1) % ROCK_SEGMENTS;
					face(buffer, pose, at[i][j], at[i][k], at[i + 1][k], at[i + 1][j], 0xFFFFFFFF);
				}
			}
		});
		poseStack.popPose();
	}

	/** How far out a rock's face is at ring {@code i}, segment {@code j}: 0 to 1, its own for each rock. */
	private static float lump(int id, int i, int j) {
		int h = id * 73856093 ^ i * 19349663 ^ j * 83492791;
		h ^= h >>> 13;
		h *= 0x5bd1e995;
		h ^= h >>> 15;
		return (h & 0xFFFF) / 65535.0F;
	}

	// ---------------------------------------------------------------- pods: raiders and a derelict

	/** A pod of the parts named, {@code scale} times a pod's size, tinted, turned to {@code yaw} and tumbled {@code roll} degrees. */
	private static void pod(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, String[] parts, float scale, int tint, float yaw, float roll) {
		RenderType solid = RenderTypes.entityCutout(PodModel.TEXTURE);
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		poseStack.rotate(Axis.YP.rotationDegrees(-yaw));
		poseStack.rotate(Axis.ZP.rotationDegrees(roll));
		poseStack.scale(scale, scale, scale);
		// the model stands on its feet: lifted so it turns about its middle
		poseStack.translate(0.0F, -1.0F, 0.0F);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		for (String name : parts) {
			ModelPart part = PodModel.part(name);
			collector.submitModelPart(part, poseStack, solid, LIGHT, OverlayTexture.NO_OVERLAY, null, tint);
		}
		poseStack.popPose();
	}

	// ---------------------------------------------------------------- bolts

	/** A bolt of raider fire: a hot core in a glow, turned to the camera. */
	private static void bolt(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel) {
		RenderType glow = RenderTypes.entityTranslucentEmissive(WHITE);
		collector.submitCustomGeometry(poseStack, glow, (pose, buffer) -> {
			billboard(buffer, pose, rel, BOLT_SIZE * 2.4F, 0x60 << 24 | BOLT_RGB);
			billboard(buffer, pose, rel, BOLT_SIZE, 0xFF << 24 | 0xFFE0A0);
		});
	}

	// ---------------------------------------------------------------- a Patrol post

	/** A Patrol post: a hub, two arms across, panels on their ends, turning slowly. */
	private static void post(SubmitNodeCollector collector, PoseStack poseStack, Vec3 rel, PodFlight.Obj o, float time) {
		float r = o.r();
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		poseStack.rotate(Axis.YP.rotationDegrees(time * 0.2F));
		float hub = r * 0.35F, arm = r * 1.6F, thick = r * 0.07F;
		collector.submitCustomGeometry(poseStack, RenderTypes.entitySolid(IRON), (pose, buffer) -> {
			box(buffer, pose, -hub, -hub, -hub, hub, hub, hub, 0xFFFFFFFF);
			box(buffer, pose, -arm, -thick, -thick, arm, thick, thick, 0xFFFFFFFF);
			box(buffer, pose, -thick, -thick, -arm, thick, thick, arm, 0xFFFFFFFF);
			// the docking ring under the hub
			box(buffer, pose, -hub * 0.6F, -hub * 1.6F, -hub * 0.6F, hub * 0.6F, -hub, hub * 0.6F, 0xFFB0B8C8);
		});
		float pw = r * 0.45F, pl = r * 0.7F;
		collector.submitCustomGeometry(poseStack, RenderTypes.entitySolid(PANEL), (pose, buffer) -> {
			box(buffer, pose, arm - pw * 0.2F, -thick * 0.5F, -pl, arm + pw * 1.8F, thick * 0.5F, pl, 0xFF8FB8FF);
			box(buffer, pose, -arm - pw * 1.8F, -thick * 0.5F, -pl, -arm + pw * 0.2F, thick * 0.5F, pl, 0xFF8FB8FF);
			box(buffer, pose, -pl, -thick * 0.5F, arm - pw * 0.2F, pl, thick * 0.5F, arm + pw * 1.8F, 0xFF8FB8FF);
			box(buffer, pose, -pl, -thick * 0.5F, -arm - pw * 1.8F, pl, thick * 0.5F, -arm + pw * 0.2F, 0xFF8FB8FF);
		});
		poseStack.popPose();
	}

	// ---------------------------------------------------------------- dust

	/** Specks fixed in the dark round the camera, each drawn as a short streak back along the pod's way. */
	private static void dust(SubmitNodeCollector collector, PoseStack poseStack, Vec3 camera, PodFlight.State now, PodFlight.State before) {
		Vec3 motion = new Vec3(now.x() - before.x(), now.y() - before.y(), now.z() - before.z());
		if (motion.lengthSqr() > FASTEST * FASTEST) {
			motion = Vec3.ZERO;
		}
		// through a jump the ship stands still, and the dark runs past it instead
		float leap = ShipView.leap(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
		if (leap > 0.02F) {
			motion = motion.add(Vec3.directionFromRotation(now.pitch(), now.yaw()).scale(LEAP_RUSH * leap));
		}
		// boosted, it hangs further out and is drawn out into long streaks
		float rush = Math.min(1.0F, ShipView.rush(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)));
		int reach = rush > 0.2F && !com.jaymospowers.client.LowEndMode.on() ? DUST_REACH + 1 : DUST_REACH;
		Vec3 streak = motion.scale(-DUST_STREAK * (1.0F + DUST_RUSH * rush));
		int ix0 = Mth.floor(camera.x / DUST_CELL), iy0 = Mth.floor(camera.y / DUST_CELL), iz0 = Mth.floor(camera.z / DUST_CELL);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(WHITE), (pose, buffer) -> {
			for (int ix = ix0 - reach; ix <= ix0 + reach; ix++) {
				for (int iy = iy0 - reach; iy <= iy0 + reach; iy++) {
					for (int iz = iz0 - reach; iz <= iz0 + reach; iz++) {
						int h = (ix * 73856093) ^ (iy * 19349663) ^ (iz * 83492791);
						h ^= h >>> 13;
						h *= 0x5bd1e995;
						h ^= h >>> 15;
						if ((h & 3) != 0) {
							continue;
						}
						Vec3 at = new Vec3((ix + (h >>> 4 & 255) / 255.0) * DUST_CELL, (iy + (h >>> 12 & 255) / 255.0) * DUST_CELL,
							(iz + (h >>> 20 & 255) / 255.0) * DUST_CELL).subtract(camera);
						double d = at.length();
						if (d < 1.5 || d > DUST_CELL * reach) {
							continue;
						}
						int alpha = (int) (200 * (1.0 - d / (DUST_CELL * reach)));
						streak(buffer, pose, at, at.add(streak), DUST_SIZE, alpha << 24 | 0xD8E0F0);
					}
				}
			}
		});
	}

	// ---------------------------------------------------------------- drawing

	static final int LIGHT = 15728880;

	/** A box from (x0, y0, z0) to (x1, y1, z1), its faces lit by which way they face. */
	private static void box(VertexConsumer buffer, PoseStack.Pose pose, float x0, float y0, float z0, float x1, float y1, float z1, int colour) {
		float[] a = {x0, y0, z0}, b = {x1, y0, z0}, c = {x1, y1, z0}, d = {x0, y1, z0};
		float[] e = {x0, y0, z1}, f = {x1, y0, z1}, g = {x1, y1, z1}, h = {x0, y1, z1};
		face(buffer, pose, d, c, b, a, colour);
		face(buffer, pose, e, f, g, h, colour);
		face(buffer, pose, a, e, h, d, colour);
		face(buffer, pose, c, g, f, b, colour);
		face(buffer, pose, h, g, c, d, colour);
		face(buffer, pose, a, b, f, e, colour);
	}

	/** One face, the whole texture on it, its normal from its corners. */
	private static void face(VertexConsumer buffer, PoseStack.Pose pose, float[] p0, float[] p1, float[] p2, float[] p3, int colour) {
		float ux = p2[0] - p0[0], uy = p2[1] - p0[1], uz = p2[2] - p0[2];
		float vx = p3[0] - p1[0], vy = p3[1] - p1[1], vz = p3[2] - p1[2];
		float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
		float n = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (n < 1.0E-6F) {
			nx = 0.0F;
			ny = 1.0F;
			nz = 0.0F;
		} else {
			nx /= -n;
			ny /= -n;
			nz /= -n;
		}
		vertex(buffer, pose, p0, colour, 0.0F, 0.0F, nx, ny, nz);
		vertex(buffer, pose, p1, colour, 1.0F, 0.0F, nx, ny, nz);
		vertex(buffer, pose, p2, colour, 1.0F, 1.0F, nx, ny, nz);
		vertex(buffer, pose, p3, colour, 0.0F, 1.0F, nx, ny, nz);
	}

	/** A square {@code size} across at {@code at}, turned to the camera (at the origin), shown from both sides. */
	private static void billboard(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, float size, int colour) {
		Vec3 n = at.normalize();
		Vec3 side = Math.abs(n.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : n.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		Vec3 up = side.cross(n).normalize();
		float h = size * 0.5F;
		Vec3 s = side.scale(h), u = up.scale(h);
		float[] p0 = point(at.subtract(s).add(u)), p1 = point(at.add(s).add(u)), p2 = point(at.add(s).subtract(u)), p3 = point(at.subtract(s).subtract(u));
		twoSided(buffer, pose, p0, p1, p2, p3, colour);
	}

	/** A thin streak from {@code a} to {@code b}, its flat side to the camera. */
	private static void streak(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, float width, int colour) {
		Vec3 along = b.subtract(a);
		if (along.lengthSqr() < 1.0E-4) {
			billboard(buffer, pose, a, width * 2.0F, colour);
			return;
		}
		Vec3 across = along.cross(a).normalize().scale(width);
		twoSided(buffer, pose, point(a.add(across)), point(b.add(across)), point(b.subtract(across)), point(a.subtract(across)), colour);
	}

	private static void twoSided(VertexConsumer buffer, PoseStack.Pose pose, float[] p0, float[] p1, float[] p2, float[] p3, int colour) {
		vertex(buffer, pose, p0, colour, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p1, colour, 1.0F, 0.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p2, colour, 1.0F, 1.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p3, colour, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p3, colour, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p2, colour, 1.0F, 1.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p1, colour, 1.0F, 0.0F, 0.0F, 1.0F, 0.0F);
		vertex(buffer, pose, p0, colour, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F);
	}

	private static float[] point(Vec3 v) {
		return new float[] {(float) v.x, (float) v.y, (float) v.z};
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float[] p, int colour, float u, float v, float nx, float ny, float nz) {
		buffer.addVertex(pose, p[0], p[1], p[2]).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LIGHT)
			.setNormal(pose, nx, ny, nz);
	}
}
