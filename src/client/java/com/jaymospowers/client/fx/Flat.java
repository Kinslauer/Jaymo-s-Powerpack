package com.jaymospowers.client.fx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Plain coloured shapes for what the god-tier ultimates draw straight into the world (Heaven's Armoury, the Dying Star): quads with a
 * colour at each corner, camera-relative, for the untextured render types; and the small sums that lay the same things out on every
 * client from one seed.
 */
public final class Flat {
	/** For opaque shapes ({@link #solidBall}): it writes depth, so clouds and far things drawn later don't come over it. */
	private static final RenderType SOLID = RenderTypes.entityCutout(Identifier.fromNamespaceAndPath("jaymosnanites", "textures/misc/white.png"));

	private Flat() {
	}

	/** Something drawn in both of {@link #glow}'s passes: every alpha in it times {@code share}. */
	@FunctionalInterface
	public interface Drawn {
		void draw(VertexConsumer buffer, PoseStack.Pose pose, float share);
	}

	/**
	 * Draws {@code drawn} laid down plain ({@code plain} of its alphas), then as added light ({@code light} of them): light alone, added
	 * to a day sky, turns gold and fire white.
	 */
	public static void glow(LevelRenderContext context, float plain, float light, Drawn drawn) {
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> drawn.draw(buffer, pose, plain));
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> drawn.draw(buffer, pose, light));
	}

	/** A black ball, solid. */
	public static void solidBall(LevelRenderContext context, Vec3 c, double r, int rings, int sides) {
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), SOLID, (pose, buffer) -> {
			for (int i = 0; i < rings; i++) {
				float a = Mth.PI * i / rings, b = Mth.PI * (i + 1) / rings;
				for (int j = 0; j < sides; j++) {
					float u = Mth.TWO_PI * j / sides, v = Mth.TWO_PI * (j + 1) / sides;
					for (Vec3 at : new Vec3[] {on(c, r, a, u), on(c, r, b, u), on(c, r, b, v), on(c, r, a, v)}) {
						buffer.addVertex(pose, (float)at.x, (float)at.y, (float)at.z).setColor(0xFF000000).setUv(0.5F, 0.5F)
							.setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0.0F, 1.0F, 0.0F);
					}
				}
			}
		});
	}

	/** 0-1, the same on every client for the same seed, number and use. */
	public static float hash(int seed, int k, int use) {
		int h = seed * 31 + k * 0x9E3779B1 + use * 0x85EBCA77;
		h = (h ^ h >>> 15) * 0x2C1B3C6D;
		h = (h ^ h >>> 12) * 0x297A2D39;
		return ((h ^ h >>> 15) & 0xFFFFFF) / (float)0x1000000;
	}

	/** The top of the ground at {@code x, z}, a little above or below {@code y}; {@code y} itself with none there. */
	public static float ground(ClientLevel level, double x, double y, double z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int middle = Mth.floor(y);
		for (int dy = 7; dy >= -9; dy--) {
			pos.set(Mth.floor(x), middle + dy, Mth.floor(z));
			if (level.getBlockState(pos).isSolid() && !level.getBlockState(pos.above()).isSolid()) {
				return pos.getY() + 1.0F;
			}
		}
		return (float)y;
	}

	public static Vec3 around(Vec3 right, Vec3 up, float angle) {
		return right.scale(Mth.cos(angle)).add(up.scale(Mth.sin(angle)));
	}

	/** To the right of {@code way}, level with the ground. */
	public static Vec3 side(Vec3 way) {
		return way.cross(Math.abs(way.y) > 0.999 ? new Vec3(0.0, 0.0, 1.0) : new Vec3(0.0, 1.0, 0.0)).normalize();
	}

	public static int shade(int rgb, float by) {
		return ARGB.color(255, (int)((rgb >> 16 & 255) * by), (int)((rgb >> 8 & 255) * by), (int)((rgb & 255) * by));
	}

	public static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, int ca, Vec3 b, int cb, Vec3 c, int cc, Vec3 d, int cd) {
		vertex(buffer, pose, a, ca);
		vertex(buffer, pose, b, cb);
		vertex(buffer, pose, c, cc);
		vertex(buffer, pose, d, cd);
	}

	/** Drawn both ways round, so it shows from either side. */
	public static void both(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, int ca, Vec3 b, int cb, Vec3 c, int cc, Vec3 d, int cd) {
		quad(buffer, pose, a, ca, b, cb, c, cc, d, cd);
		quad(buffer, pose, d, cd, c, cc, b, cb, a, ca);
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, int color) {
		buffer.addVertex(pose, (float)at.x, (float)at.y, (float)at.z).setColor(color);
	}

	/** A box of {@code half} its side about {@code c}, turned by {@code turn}, each pair of faces shaded apart. */
	public static void cube(VertexConsumer buffer, PoseStack.Pose pose, Vec3 c, float half, float turn, int rgb) {
		Vec3 x = new Vec3(Mth.cos(turn) * half, Mth.sin(turn * 0.7F) * half * 0.5, Mth.sin(turn) * half);
		Vec3 y = side(x).cross(x).normalize().scale(half), z = x.cross(y).normalize().scale(half);
		face(buffer, pose, c, x, y, z, shade(rgb, 0.8F));
		face(buffer, pose, c, y, z, x, shade(rgb, 1.0F));
		face(buffer, pose, c, z, x, y, shade(rgb, 0.62F));
	}

	private static void face(VertexConsumer buffer, PoseStack.Pose pose, Vec3 c, Vec3 out, Vec3 a, Vec3 b, int color) {
		for (int way = -1; way <= 1; way += 2) {
			Vec3 m = c.add(out.scale(way));
			quad(buffer, pose, m.subtract(a).subtract(b), color, m.add(a).subtract(b), color, m.add(a).add(b), color, m.subtract(a).add(b), color);
		}
	}

	/** A ball of one colour, {@code rings} bands of {@code sides}. */
	public static void ball(VertexConsumer buffer, PoseStack.Pose pose, Vec3 c, double r, int rings, int sides, int color) {
		for (int i = 0; i < rings; i++) {
			float a = Mth.PI * i / rings, b = Mth.PI * (i + 1) / rings;
			for (int j = 0; j < sides; j++) {
				float u = Mth.TWO_PI * j / sides, v = Mth.TWO_PI * (j + 1) / sides;
				quad(buffer, pose, on(c, r, a, u), color, on(c, r, b, u), color, on(c, r, b, v), color, on(c, r, a, v), color);
			}
		}
	}

	private static Vec3 on(Vec3 c, double r, float down, float round) {
		return c.add(Mth.sin(down) * Mth.cos(round) * r, Mth.cos(down) * r, Mth.sin(down) * Mth.sin(round) * r);
	}

	/** A flat band about {@code c} in the plane of {@code side} and {@code up}, its colour going from {@code in} to {@code out}. */
	public static void band(VertexConsumer buffer, PoseStack.Pose pose, Vec3 c, Vec3 side, Vec3 up, double inner, double outer, int sides, int in, int out) {
		for (int i = 0; i < sides; i++) {
			Vec3 a = around(side, up, i * Mth.TWO_PI / sides), b = around(side, up, (i + 1) * Mth.TWO_PI / sides);
			both(buffer, pose, c.add(a.scale(inner)), in, c.add(a.scale(outer)), out, c.add(b.scale(outer)), out, c.add(b.scale(inner)), in);
		}
	}
}
