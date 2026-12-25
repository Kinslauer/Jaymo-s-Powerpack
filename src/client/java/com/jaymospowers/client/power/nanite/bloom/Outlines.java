package com.jaymospowers.client.power.nanite.bloom;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * The glowing outline (a Nanite Tag's, a Spectral Arrow's, the scan's) for the mod's own drawn-by-hand creatures:
 * their shapes are drawn again into the outline, in its color, so a tagged Tumbler (or Sentry, Shard...) shows through walls
 * like any other mob.
 */
public final class Outlines {
	private Outlines() {
	}

	/** Draws it as usual and, when it's outlined ({@code outlineColor} isn't 0), into the outline too. */
	public static void submit(final SubmitNodeCollector collector, final PoseStack poseStack, final RenderType type, final int outlineColor,
		final SubmitNodeCollector.CustomGeometryRenderer renderer) {
		collector.submitCustomGeometry(poseStack, type, renderer);
		outline(collector, poseStack, outlineColor, renderer);
	}

	/** Draws it into the outline only (when it's outlined). */
	public static void outline(final SubmitNodeCollector collector, final PoseStack poseStack, final int outlineColor,
		final SubmitNodeCollector.CustomGeometryRenderer renderer) {
		if (outlineColor == 0) {
			return;
		}
		final RenderType outline = RenderTypes.entityCutout(CloudDraw.WHITE).outline().orElse(null);
		if (outline == null) {
			return;
		}
		final int color = 0xFF000000 | outlineColor & 0xFFFFFF;
		collector.submitCustomGeometry(poseStack, outline, (pose, buffer) -> renderer.render(pose, new Colored(buffer, color)));
	}

	/** Passes everything on, but every vertex in the outline's color. */
	private record Colored(VertexConsumer to, int color) implements VertexConsumer {
		@Override
		public VertexConsumer addVertex(final float x, final float y, final float z) {
			this.to.addVertex(x, y, z);
			return this;
		}

		@Override
		public VertexConsumer setColor(final int r, final int g, final int b, final int a) {
			this.to.setColor(this.color);
			return this;
		}

		@Override
		public VertexConsumer setColor(final int argb) {
			this.to.setColor(this.color);
			return this;
		}

		@Override
		public VertexConsumer setUv(final float u, final float v) {
			this.to.setUv(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv1(final int u, final int v) {
			this.to.setUv1(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv2(final int u, final int v) {
			this.to.setUv2(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv3(final float u, final float v) {
			this.to.setUv3(u, v);
			return this;
		}

		@Override
		public VertexConsumer setNormal(final float x, final float y, final float z) {
			this.to.setNormal(x, y, z);
			return this;
		}

		@Override
		public VertexConsumer setLineWidth(final float width) {
			this.to.setLineWidth(width);
			return this;
		}
	}
}
