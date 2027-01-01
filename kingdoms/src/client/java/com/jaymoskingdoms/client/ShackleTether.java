package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Shackles;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * (0.7.584) A captive's collar and tether as everyone sees it ({@link Shackles#TETHER}): an iron collar with a chain of
 * links, or a rope noose with a rope, sagging from the neck to the stake beside them. In your own first person only the
 * line is drawn, falling away from under your chin.
 */
public final class ShackleTether {
	static final Identifier CHAIN = JaymosKingdoms.id("textures/entity/shackle/chain.png");
	static final Identifier IRON = JaymosKingdoms.id("textures/entity/shackle/iron.png");
	public static final Identifier ROPE = JaymosKingdoms.id("textures/entity/shackle/rope.png");
	/** A chain link's length, its width; the rope's radius; the collar's radius and thickness (blocks). */
	static final double LINK = 0.16, LINK_WIDTH = 0.11, ROPE_RADIUS = 0.035, COLLAR = 0.24, COLLAR_THICK = 0.05;
	/** How far below the eyes the neck is, and how much the line sags per block of length. */
	static final double NECK_DROP = 0.22, SAG = 0.18;
	/** The least share of its sag a line keeps when drawn out to the chain's full reach. */
	static final double TAUT = 0.15;
	/** Sides round the rope and collar, pieces round the collar, pieces along the rope. */
	static final int SIDES = 6, RING = 16, PIECES = 12;
	/** Pieces the rope is smoothed into between each two of its points; one run of its twist's texture is this long (blocks). */
	static final int ROPE_SMOOTH = 3;
	static final double ROPE_TILE = 0.3;

	private ShackleTether() {
	}

	public static void register() {
		LevelRenderEvents.COLLECT_SUBMITS.register(ShackleTether::render);
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		CameraRenderState cameraState = context.levelState().cameraRenderState;
		Vec3 camera = cameraState.pos;
		// (a hogtied villager tied off on a post wears its rope too, CaptiveLeads)
		for (net.minecraft.world.entity.LivingEntity player : FrameEntities.living(level)) {
			if (com.jaymoskingdoms.Gags.gagged(player) && !player.isSpectator() && !player.isInvisible()
				&& !(player == minecraft.player && cameraState.isFirstPerson) && player.position().distanceToSqr(camera) < 48.0 * 48.0) {
				gag(context, level, player, camera, partialTick);
			}
			Shackles.Tether tether = player.getAttached(Shackles.TETHER);
			if (tether == null || player.isSpectator() || player.position().distanceToSqr(camera) > 64.0 * 64.0) {
				continue;
			}
			boolean self = player == minecraft.player && cameraState.isFirstPerson;
			Vec3 neck = player.getEyePosition(partialTick).subtract(0.0, self ? NECK_DROP + 0.25 : NECK_DROP, 0.0);
			BlockPos stake = tether.stake();
			Vec3 post = new Vec3(stake.getX() + 0.5, stake.getY() + 0.55, stake.getZ() + 0.5);
			int light = net.minecraft.util.LightCoordsUtil.getLightCoords(level, BlockPos.containing(neck));
			PoseStack poseStack = context.poseStack();
			Vec3 from = neck.subtract(camera), to = post.subtract(camera);
			if (tether.rope()) {
				context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(ROPE), (pose, buffer) -> {
					rope(buffer, pose, from, to, light);
					if (!self) {
						collar(buffer, pose, from, COLLAR * 0.9, COLLAR_THICK * 0.8, light);
					}
				});
			} else {
				context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(CHAIN),
					(pose, buffer) -> chain(buffer, pose, from, to, light));
				if (!self) {
					context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(IRON),
						(pose, buffer) -> collar(buffer, pose, from, COLLAR, COLLAR_THICK, light));
				}
			}
		}
	}

	/** A rag gag's band: how far below the eyes the mouth is, how far out from the middle of the head, how thick (of the eye height). */
	static final double GAG_DROP = 0.05, GAG_HALF = 0.165, GAG_THICK = 0.03;
	static final Identifier RAG = Identifier.withDefaultNamespace("textures/block/white_wool.png");

	/**
	 * (Andy, 2026-12-03: a captive caught talking is gagged, CaptiveConduct) A rag tied across the mouth of anyone gagged
	 * ({@link com.jaymoskingdoms.Gags}): a band round the head at the mouth, turned with the head.
	 */
	private static void gag(LevelRenderContext context, ClientLevel level, net.minecraft.world.entity.LivingEntity who, Vec3 camera, float partialTick) {
		double eyes = who.getEyeHeight();
		Vec3 mouth = who.getEyePosition(partialTick).subtract(0.0, GAG_DROP * eyes, 0.0).subtract(camera);
		double half = GAG_HALF * eyes, thick = GAG_THICK * eyes;
		double yaw = Math.toRadians(net.minecraft.util.Mth.rotLerp(partialTick, who.yHeadRotO, who.yHeadRot));
		Vec3 ahead = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw)), side = new Vec3(Math.cos(yaw), 0.0, Math.sin(yaw));
		Vec3[] corners = {
			mouth.add(ahead.scale(half)).add(side.scale(half)), mouth.add(ahead.scale(half)).add(side.scale(-half)),
			mouth.add(ahead.scale(-half)).add(side.scale(-half)), mouth.add(ahead.scale(-half)).add(side.scale(half))
		};
		int light = net.minecraft.util.LightCoordsUtil.getLightCoords(level, BlockPos.containing(who.getEyePosition(partialTick)));
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityCutout(RAG), (pose, buffer) -> {
			for (int i = 0; i < 4; i++) {
				Vec3 a = corners[i], b = corners[(i + 1) % 4];
				Vec3 out = a.add(b).scale(0.5).subtract(mouth).normalize();
				tube(buffer, pose, a, b, out, new Vec3(0.0, 1.0, 0.0), thick, light);
			}
		});
	}

	/**
	 * The line from {@code from} to {@code to} as {@code points} points: slack and sagging close in, drawn nearly taut as
	 * it runs out to the chain's reach ({@code StoryHard.CHAIN_REACH}), like a lead, and hung as a real chain hangs
	 * ({@link Catenary}), so from a neck down to a stake it falls away from the neck and comes in low to the stake.
	 */
	static Vec3[] hang(Vec3 from, Vec3 to, int points) {
		double length = to.subtract(from).length();
		double slack = Math.max(TAUT, 1.0 - length / com.jaymoskingdoms.StoryHard.CHAIN_REACH);
		return Catenary.hang(from, to, Catenary.lengthForSag(length, SAG * slack), points);
	}

	/**
	 * Links of chain along the hanging line, each two crossed quads, every other one turned a quarter. The links are
	 * spaced evenly along the chain, and each one's turn is carried on from the last (Connectible Chains' way) so none
	 * flips as the chain bends.
	 */
	private static void chain(VertexConsumer buffer, PoseStack.Pose pose, Vec3 from, Vec3 to, int light) {
		double straight = to.subtract(from).length();
		int links = Math.max(2, (int)Math.ceil(straight * (1.0 + SAG) / LINK));
		chain(buffer, pose, hang(from, to, links + 1), LINK, LINK_WIDTH, light);
	}

	/** A chain of iron links through {@code points} (from where {@code poseStack} stands), each {@code width} blocks wide. */
	public static void submitChain(PoseStack poseStack, net.minecraft.client.renderer.SubmitNodeCollector collector, Vec3[] points, double width, int light) {
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(CHAIN), (pose, buffer) -> chain(buffer, pose, points, width * LINK / LINK_WIDTH, width, light));
	}

	/** Links through {@code at}'s points, one between each two. */
	private static void chain(VertexConsumer buffer, PoseStack.Pose pose, Vec3[] at, double length, double width, int light) {
		Vec3 side = null;
		for (int i = 0; i < at.length - 1; i++) {
			Vec3 a = at[i], b = at[i + 1];
			Vec3 dir = b.subtract(a);
			if (dir.lengthSqr() < 1.0E-8) {
				continue;
			}
			dir = dir.normalize();
			side = carried(side, dir);
			Vec3 u = side, v = dir.cross(u).normalize();
			if ((i & 1) == 1) {
				Vec3 t = u;
				u = v;
				v = t.scale(-1.0);
			}
			double w = width * 0.5;
			// (a little past each end, so the links hook into each other)
			Vec3 a2 = a.subtract(dir.scale(length * 0.15)), b2 = b.add(dir.scale(length * 0.15));
			quad(buffer, pose, a2.add(u.scale(w)), b2.add(u.scale(w)), b2.subtract(u.scale(w)), a2.subtract(u.scale(w)), v, light);
			quad(buffer, pose, a2.subtract(u.scale(w)), b2.subtract(u.scale(w)), b2.add(u.scale(w)), a2.add(u.scale(w)), v.scale(-1.0), light);
			Vec3 o = (i & 1) == 1 ? u : v;
			double w2 = w * 0.55;
			quad(buffer, pose, a2.add(o.scale(w2)), b2.add(o.scale(w2)), b2.subtract(o.scale(w2)), a2.subtract(o.scale(w2)), (i & 1) == 1 ? v : u, light);
			quad(buffer, pose, a2.subtract(o.scale(w2)), b2.subtract(o.scale(w2)), b2.add(o.scale(w2)), a2.add(o.scale(w2)), ((i & 1) == 1 ? v : u).scale(-1.0), light);
		}
	}

	/**
	 * A side square to {@code dir}, carried on from the last one ({@code side}, null at the start): the last one with its
	 * part along the new direction dropped, so it turns with the line and never flips over.
	 */
	static Vec3 carried(Vec3 side, Vec3 dir) {
		if (side != null) {
			side = side.subtract(dir.scale(side.dot(dir)));
			if (side.lengthSqr() > 1.0E-10) {
				return side.normalize();
			}
		}
		return (Math.abs(dir.y) < 0.95 ? dir.cross(new Vec3(0.0, 1.0, 0.0)) : dir.cross(new Vec3(1.0, 0.0, 0.0))).normalize();
	}

	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 n, int light) {
		vertex(buffer, pose, a, n, 0.0F, 0.0F, light);
		vertex(buffer, pose, b, n, 0.0F, 1.0F, light);
		vertex(buffer, pose, c, n, 1.0F, 1.0F, light);
		vertex(buffer, pose, d, n, 1.0F, 0.0F, light);
	}

	/** A twisted rope, a tube hanging between the two. */
	public static void rope(VertexConsumer buffer, PoseStack.Pose pose, Vec3 from, Vec3 to, int light) {
		Vec3[] centre = hang(from, to, PIECES * 2 + 1);
		int[] lights = new int[centre.length];
		java.util.Arrays.fill(lights, light);
		// already a smooth curve: no smoothing between its points
		rope(buffer, pose, centre, lights, 1);
	}

	/** A twisted rope through {@code centre}'s points, all in one light. */
	public static void rope(VertexConsumer buffer, PoseStack.Pose pose, Vec3[] centre, int light) {
		int[] lights = new int[centre.length];
		java.util.Arrays.fill(lights, light);
		rope(buffer, pose, centre, lights);
	}

	/**
	 * A twisted rope through {@code centre}'s points, {@code light} at each (Andy, 2026-12-14, after Connectible Chains):
	 * smoothed through the points (a Catmull-Rom curve, #ROPE_SMOOTH pieces between each two), its rings carried on from
	 * one to the next so the rope is one unbroken tube with no seams or twists where it bends, and its twist painted at
	 * one length all along (#ROPE_TILE) instead of stretched over each piece.
	 */
	public static void rope(VertexConsumer buffer, PoseStack.Pose pose, Vec3[] centre, int[] light) {
		rope(buffer, pose, centre, light, ROPE_SMOOTH);
	}

	private static void rope(VertexConsumer buffer, PoseStack.Pose pose, Vec3[] centre, int[] light, int pieces) {
		int n = centre.length;
		if (n < 2) {
			return;
		}
		int smooth = n > 2 ? pieces : 1;
		int count = (n - 1) * smooth + 1;
		Vec3[] line = new Vec3[count];
		int[] lights = new int[count];
		for (int i = 0; i < n - 1; i++) {
			Vec3 p0 = centre[Math.max(0, i - 1)], p1 = centre[i], p2 = centre[i + 1], p3 = centre[Math.min(n - 1, i + 2)];
			for (int k = 0; k < smooth; k++) {
				double t = k / (double)smooth;
				line[i * smooth + k] = smooth == 1 ? p1 : catmullRom(p0, p1, p2, p3, t);
				lights[i * smooth + k] = lerpLight(light[i], light[i + 1], t);
			}
		}
		line[count - 1] = centre[n - 1];
		lights[count - 1] = light[n - 1];
		// each point's ring: a side carried along, and the other side square to it and the line
		Vec3[] us = new Vec3[count], vs = new Vec3[count];
		Vec3 side = null;
		for (int i = 0; i < count; i++) {
			Vec3 dir = line[Math.min(count - 1, i + 1)].subtract(line[Math.max(0, i - 1)]);
			if (dir.lengthSqr() < 1.0E-12) {
				if (i > 0) {
					us[i] = us[i - 1];
					vs[i] = vs[i - 1];
				}
				continue;
			}
			dir = dir.normalize();
			side = carried(side, dir);
			us[i] = side;
			vs[i] = dir.cross(side).normalize();
			for (int j = i - 1; j >= 0 && us[j] == null; j--) {
				us[j] = us[i];
				vs[j] = vs[i];
			}
		}
		if (side == null) {
			return;
		}
		double run = 0.0;
		Vec3 at = line[0], u = us[0], v = vs[0];
		int lightAt = lights[0];
		for (int i = 1; i < count; i++) {
			double length = line[i].distanceTo(line[i - 1]);
			double done = 0.0;
			while (length - done > 1.0E-6) {
				double step = Math.min(length - done, ROPE_TILE - run);
				done += step;
				double t = done / length;
				Vec3 to = line[i - 1].lerp(line[i], t), toU = us[i - 1].lerp(us[i], t).normalize(), toV = vs[i - 1].lerp(vs[i], t).normalize();
				int toLight = lerpLight(lights[i - 1], lights[i], t);
				ring(buffer, pose, at, u, v, to, toU, toV, (float)(run / ROPE_TILE), (float)((run + step) / ROPE_TILE), lightAt, toLight);
				run += step;
				if (run >= ROPE_TILE - 1.0E-6) {
					run = 0.0;
				}
				at = to;
				u = toU;
				v = toV;
				lightAt = toLight;
			}
		}
	}

	/** The point {@code t} of the way from {@code p1} to {@code p2} on the smooth curve through all four. */
	private static Vec3 catmullRom(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double t) {
		double t2 = t * t, t3 = t2 * t;
		return p1.scale(2.0).add(p2.subtract(p0).scale(t)).add(p0.scale(2.0).subtract(p1.scale(5.0)).add(p2.scale(4.0)).subtract(p3).scale(t2))
			.add(p1.scale(3.0).subtract(p0).subtract(p2.scale(3.0)).add(p3).scale(t3)).scale(0.5);
	}

	/** Block and sky light each taken {@code t} of the way from {@code a} to {@code b}. */
	static int lerpLight(int a, int b, double t) {
		if (a == b) {
			return a;
		}
		int block = (int)Math.round(net.minecraft.util.LightCoordsUtil.block(a) + (net.minecraft.util.LightCoordsUtil.block(b) - net.minecraft.util.LightCoordsUtil.block(a)) * t);
		int sky = (int)Math.round(net.minecraft.util.LightCoordsUtil.sky(a) + (net.minecraft.util.LightCoordsUtil.sky(b) - net.minecraft.util.LightCoordsUtil.sky(a)) * t);
		return net.minecraft.util.LightCoordsUtil.pack(block, sky);
	}

	/** One piece of the rope's tube, from ring ({@code a}, {@code ua}, {@code va}) to ring ({@code b}, {@code ub}, {@code vb}). */
	private static void ring(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 ua, Vec3 va, Vec3 b, Vec3 ub, Vec3 vb, float v0, float v1,
		int la, int lb) {
		for (int k = 0; k < SIDES; k++) {
			double a0 = k * Math.PI * 2.0 / SIDES, a1 = (k + 1) * Math.PI * 2.0 / SIDES;
			double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
			Vec3 na0 = ua.scale(c0).add(va.scale(s0)), na1 = ua.scale(c1).add(va.scale(s1));
			Vec3 nb0 = ub.scale(c0).add(vb.scale(s0)), nb1 = ub.scale(c1).add(vb.scale(s1));
			float u0 = k / (float)SIDES, u1 = (k + 1) / (float)SIDES;
			vertex(buffer, pose, a.add(na0.scale(ROPE_RADIUS)), na0, u0, v0, la);
			vertex(buffer, pose, b.add(nb0.scale(ROPE_RADIUS)), nb0, u0, v1, lb);
			vertex(buffer, pose, b.add(nb1.scale(ROPE_RADIUS)), nb1, u1, v1, lb);
			vertex(buffer, pose, a.add(na1.scale(ROPE_RADIUS)), na1, u1, v0, la);
		}
	}

	private static void tube(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 u, Vec3 v, double r, int light) {
		for (int k = 0; k < SIDES; k++) {
			double a0 = k * Math.PI * 2.0 / SIDES, a1 = (k + 1) * Math.PI * 2.0 / SIDES;
			Vec3 n0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0))), n1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1)));
			float u0 = k / (float)SIDES, u1 = (k + 1) / (float)SIDES;
			vertex(buffer, pose, a.add(n0.scale(r)), n0, u0, 0.0F, light);
			vertex(buffer, pose, b.add(n0.scale(r)), n0, u0, 1.0F, light);
			vertex(buffer, pose, b.add(n1.scale(r)), n1, u1, 1.0F, light);
			vertex(buffer, pose, a.add(n1.scale(r)), n1, u1, 0.0F, light);
		}
	}

	/** A ring flat round the neck. */
	public static void collar(VertexConsumer buffer, PoseStack.Pose pose, Vec3 neck, double radius, double thick, int light) {
		for (int i = 0; i < RING; i++) {
			double t0 = i * Math.PI * 2.0 / RING, t1 = (i + 1) * Math.PI * 2.0 / RING;
			Vec3 p0 = neck.add(Math.cos(t0) * radius, 0.0, Math.sin(t0) * radius);
			Vec3 p1 = neck.add(Math.cos(t1) * radius, 0.0, Math.sin(t1) * radius);
			Vec3 out = new Vec3(Math.cos((t0 + t1) * 0.5), 0.0, Math.sin((t0 + t1) * 0.5));
			tube(buffer, pose, p0, p1, out, new Vec3(0.0, 1.0, 0.0), thick, light);
		}
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, Vec3 n, float u, float v, int light) {
		buffer.addVertex(pose, (float)p.x, (float)p.y, (float)p.z).setColor(0xFFFFFFFF).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(light).setNormal(pose, (float)n.x, (float)n.y, (float)n.z);
	}
}
