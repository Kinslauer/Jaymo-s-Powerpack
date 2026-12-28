package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.zfighter.incursion.PatronPortion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.serialization.MapCodec;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.NoDataSpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * The {@link PatronPortion}, wherever it's seen (in the hand, in a slot, filling the screen as it's taken): a small turning world whose blocks
 * are each off another world, in rays and shells of light with motes going round it. On its way to somebody it stands in a pillar of light too.
 */
public final class PatronPortionClient implements NoDataSpecialModelRenderer {
	// ---- tuning (blocks, of an item one block wide; turns are radians a second) ----
	private static final int BLOCKS = 110, BLOCKS_LOW = 50, RAYS = 18, RAYS_LOW = 9, MOTES = 12;
	private static final float BALL = 0.17F, TURNS = 0.9F, RAY_FROM = 0.15F, RAY = 0.5F, RAY_WIDE = 0.045F;
	private static final float PILLAR = 7.0F, PILLAR_WIDE = 0.42F, PILLAR_CORE = 0.13F;
	private static final int WARM = 0xFFCC6B, PALE = 0xFFF5DB, COOL = 0x9ECCFF;

	public static void init() {
		SpecialModelRenderers.ID_MAPPER.put(JaymosPowers.id("patron_portion"), Unbaked.MAP_CODEC);
		EntityRendererRegistry.register(PatronPortion.LOOSE, Loose::new);
		ClientPlayNetworking.registerGlobalReceiver(PatronPortion.Taken.TYPE, (payload, context) -> context.player().displayItemActivation(new ItemStack(PatronPortion.ITEM)));
	}

	private static float seconds() {
		return (Util.getMillis() % 3_600_000L) / 1000.0F;
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, boolean hasFoil, int outline) {
		float t = seconds();
		boolean low = LowEndMode.on();
		poseStack.pushPose();
		poseStack.translate(0.5F, 0.5F, 0.5F);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(HighSkyClient.ATLAS), (pose, buffer) -> ball(buffer, pose, t, low ? BLOCKS_LOW : BLOCKS));
		collector.order(1).submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			float beats = 1.0F + 0.06F * Mth.sin(t * 3.1F);
			shell(buffer, pose, BALL * 1.45F * beats, 46 << 24 | PALE);
			shell(buffer, pose, BALL * 2.1F * beats, 24 << 24 | WARM);
			rays(buffer, pose, t, low ? RAYS_LOW : RAYS);
			hoop(buffer, pose, t * 0.7F, 0.45F, BALL * 1.75F, WARM);
			hoop(buffer, pose, -t * 0.5F, -0.8F, BALL * 2.25F, COOL);
			motes(buffer, pose, t);
		});
		poseStack.popPose();
	}

	@Override
	public void getExtents(Consumer<Vector3fc> output) {
		output.accept(new Vector3f(0.0F, 0.0F, 0.0F));
		output.accept(new Vector3f(1.0F, 1.0F, 1.0F));
	}

	// ---------------------------------------------------------------- the world

	private static void ball(VertexConsumer buffer, PoseStack.Pose pose, float t, int all) {
		double wide = 0.23 * Math.sqrt(420.0 / all) * BALL;
		float across = 0.125F * HighSkyClient.BALL_RIM;
		for (int i = 0; i < all; i++) {
			double y = 1.0 - 2.0 * (i + 0.5) / all, round = i * 2.399963 + t * TURNS, flat = Math.sqrt(1.0 - y * y), own = (i * 0.618034) % 1.0;
			Vec3 way = new Vec3(Math.cos(round) * flat, y, Math.sin(round) * flat);
			// (each block off one world or another, and home most of all)
			int[] cell = i % 3 == 0 ? HighSkyClient.FAR_CELLS[(i / 3) % HighSkyClient.FAR_CELLS.length] : HighSkyClient.HOME_CELL;
			double still = i * 2.399963;
			float u = (cell[0] + 0.5F) * 0.25F + (float) (Math.cos(still) * flat) * across * 0.9F, v = (cell[1] + 0.5F) * 0.25F - (float) y * across * 0.9F;
			Vec3 x = (Math.abs(way.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0)).cross(way).normalize(), z = way.cross(x);
			double h = wide * (0.5 + 0.18 * own);
			cube(buffer, pose, way.scale(BALL * (0.88 + 0.05 * Math.sin(t * 2.0 + i))), new Vec3[] {x, z, way}, h, u, v, 0.012F);
		}
	}

	private static void cube(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, Vec3[] axes, double h, float u, float v, float d) {
		for (int f = 0; f < 6; f++) {
			Vec3 n = axes[f / 2].scale(f % 2 == 0 ? 1.0 : -1.0), a = axes[(f / 2 + 1) % 3].scale(h), b = axes[(f / 2 + 2) % 3].scale(f % 2 == 0 ? h : -h), face = at.add(n.scale(h));
			int grey = Math.round(255.0F * (float) Mth.clamp(0.78 + 0.22 * n.y, 0.5, 1.0)), colour = 0xFF000000 | grey << 16 | grey << 8 | grey;
			solid(buffer, pose, face.subtract(a).subtract(b), colour, u - d, v + d);
			solid(buffer, pose, face.add(a).subtract(b), colour, u + d, v + d);
			solid(buffer, pose, face.add(a).add(b), colour, u + d, v - d);
			solid(buffer, pose, face.subtract(a).add(b), colour, u - d, v - d);
		}
	}

	private static void solid(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, int colour, float u, float v) {
		buffer.addVertex(pose, (float) at.x, (float) at.y, (float) at.z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(15728880).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	// ---------------------------------------------------------------- the light

	private static void lit(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, int colour) {
		buffer.addVertex(pose, (float) at.x, (float) at.y, (float) at.z).setColor(colour);
	}

	/** Four corners of light, seen from both sides. */
	private static void sheet(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int near, int far) {
		lit(buffer, pose, a, near);
		lit(buffer, pose, b, near);
		lit(buffer, pose, c, far);
		lit(buffer, pose, d, far);
		lit(buffer, pose, d, far);
		lit(buffer, pose, c, far);
		lit(buffer, pose, b, near);
		lit(buffer, pose, a, near);
	}

	private static void shell(VertexConsumer buffer, PoseStack.Pose pose, float radius, int colour) {
		int round = 12, down = 7;
		for (int i = 0; i < down; i++) {
			for (int j = 0; j < round; j++) {
				lit(buffer, pose, on(i, j, down, round, radius), colour);
				lit(buffer, pose, on(i, j + 1, down, round, radius), colour);
				lit(buffer, pose, on(i + 1, j + 1, down, round, radius), colour);
				lit(buffer, pose, on(i + 1, j, down, round, radius), colour);
			}
		}
	}

	private static Vec3 on(int i, int j, int down, int round, float radius) {
		double a = Math.PI * i / down, b = Math.PI * 2.0 * j / round, flat = Math.sin(a);
		return new Vec3(Math.cos(b) * flat * radius, Math.cos(a) * radius, Math.sin(b) * flat * radius);
	}

	private static void rays(VertexConsumer buffer, PoseStack.Pose pose, float t, int all) {
		for (int i = 0; i < all; i++) {
			double y = 1.0 - 2.0 * (i + 0.5) / all, round = i * 2.399963 - t * (i % 2 == 0 ? 0.42 : 0.27), flat = Math.sqrt(1.0 - y * y);
			Vec3 way = new Vec3(Math.cos(round) * flat, y, Math.sin(round) * flat), x = way.cross(Math.abs(way.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0)).normalize(), z = way.cross(x);
			double far = RAY * (i % 2 == 0 ? 1.0 : 0.72) * (0.86 + 0.14 * Math.sin(t * 2.7 + i * 1.9));
			int rgb = i % 3 == 0 ? PALE : WARM;
			for (Vec3 side : new Vec3[] {x, z}) {
				Vec3 a = way.scale(RAY_FROM), w = side.scale(RAY_WIDE), b = way.scale(far), thin = side.scale(RAY_WIDE * 0.2);
				sheet(buffer, pose, a.subtract(w), a.add(w), b.add(thin), b.subtract(thin), 120 << 24 | rgb, rgb);
			}
		}
	}

	/** A thin ring round it, leaning. */
	private static void hoop(VertexConsumer buffer, PoseStack.Pose pose, float turn, float lean, float radius, int rgb) {
		int pieces = 32;
		for (int i = 0; i < pieces; i++) {
			Vec3 a = leant(i, pieces, turn, lean), b = leant(i + 1, pieces, turn, lean);
			sheet(buffer, pose, a.scale(radius * 1.04), b.scale(radius * 1.04), b.scale(radius * 0.9), a.scale(radius * 0.9), 150 << 24 | rgb, rgb);
		}
	}

	private static Vec3 leant(int i, int pieces, float turn, float lean) {
		double a = Math.PI * 2.0 * i / pieces, x = Math.cos(a), z = Math.sin(a), y = z * Math.sin(lean), flat = z * Math.cos(lean);
		return new Vec3(x * Math.cos(turn) - flat * Math.sin(turn), y, x * Math.sin(turn) + flat * Math.cos(turn));
	}

	private static void motes(VertexConsumer buffer, PoseStack.Pose pose, float t) {
		for (int i = 0; i < MOTES; i++) {
			double up = (t * 0.32 + i * 0.137) % 1.0, a = i * 2.4 + t * 1.6 + up * 5.0, r = 0.2 + 0.26 * (1.0 - up), h = 0.012;
			int colour = (int) (230 * Math.sin(Math.PI * up)) << 24 | (i % 3 == 0 ? COOL : WARM);
			Vec3 at = new Vec3(Math.cos(a) * r, -0.42 + 0.86 * up, Math.sin(a) * r), x = new Vec3(h, 0.0, 0.0), y = new Vec3(0.0, h, 0.0), z = new Vec3(0.0, 0.0, h);
			sheet(buffer, pose, at.subtract(x).subtract(y), at.add(x).subtract(y), at.add(x).add(y), at.subtract(x).add(y), colour, colour);
			sheet(buffer, pose, at.subtract(z).subtract(y), at.add(z).subtract(y), at.add(z).add(y), at.subtract(z).add(y), colour, colour);
		}
	}

	/** It on its way to somebody: the item as it lies in the world, in its pillar. */
	private static final class Loose extends ItemEntityRenderer {
		Loose(EntityRendererProvider.Context context) {
			super(context);
		}

		@Override
		public void submit(ItemEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
			super.submit(state, poseStack, collector, camera);
			float t = seconds();
			collector.order(1).submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
				for (int i = 0; i < 3; i++) {
					double a = Math.PI * i / 3.0 + t * 0.4;
					Vec3 side = new Vec3(Math.cos(a), 0.0, Math.sin(a));
					pillar(buffer, pose, side.scale(PILLAR_WIDE * (1.0 + 0.08 * Math.sin(t * 2.3))), PILLAR, 40, WARM);
					pillar(buffer, pose, side.scale(PILLAR_CORE), PILLAR * 0.8F, 90, PALE);
				}
			});
		}

		/** Brightest at its middle, nothing at its edges and its top. */
		private static void pillar(VertexConsumer buffer, PoseStack.Pose pose, Vec3 side, float high, int alpha, int rgb) {
			Vec3 foot = new Vec3(0.0, -0.4, 0.0), top = new Vec3(0.0, high, 0.0);
			for (int s = -1; s <= 1; s += 2) {
				Vec3 edge = side.scale(s);
				int middle = alpha << 24 | rgb;
				for (boolean front : new boolean[] {true, false}) {
					Vec3[] at = {foot, foot.add(edge), top.add(edge), top};
					int[] colour = {middle, rgb, rgb, rgb};
					for (int i = 0; i < 4; i++) {
						int k = front ? i : 3 - i;
						lit(buffer, pose, at[k], colour[k]);
					}
				}
			}
		}
	}

	public record Unbaked() implements NoDataSpecialModelRenderer.Unbaked {
		public static final MapCodec<Unbaked> MAP_CODEC = MapCodec.unit(new Unbaked());

		@Override
		public MapCodec<Unbaked> type() {
			return MAP_CODEC;
		}

		@Override
		public SpecialModelRenderer<Void> bake(SpecialModelRenderer.BakingContext context) {
			return new PatronPortionClient();
		}
	}
}
