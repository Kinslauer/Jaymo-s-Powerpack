package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;
import com.jaymospowers.client.power.nanite.voxel.VoxelCube;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * A nanite mob's look (see mob.NaniteMobs): some of its texels are loose cubes, in the mob's own colors, standing a
 * little proud of its body and breathing in and out, a few of them drifting off and coming back; and here and there one
 * glints, pulsing from black up to amethyst and back (Andy: wild nanites pulse black to amethyst, the corruption in them). The same texels for every mob of a kind, so a nanite cow always looks like a nanite cow.
 */
public final class NaniteMobLayer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
	/** How many of a mob's texels are loose cubes, how many of those drift off now and then, and how many glint. */
	private static final float LOOSE = 0.13F;
	private static final float DRIFTERS = 0.035F;
	private static final float GLINTS = 0.012F;
	/** Beyond this far (blocks) only the glints are drawn. */
	private static final double FAR = 40.0;
	private static final Map<Identifier, Optional<Pixels.Image>> IMAGES = new HashMap<>();

	private final LivingEntityRenderer<?, S, M> renderer;

	public NaniteMobLayer(final LivingEntityRenderer<?, S, M> renderer) {
		super(renderer);
		this.renderer = renderer;
	}

	/** Forgets the pictures read (a resource pack can change them). */
	public static void clear() {
		synchronized (IMAGES) {
			IMAGES.clear();
		}
	}

	private static Pixels.Image image(final Identifier texture) {
		synchronized (IMAGES) {
			return IMAGES.computeIfAbsent(texture, id -> Optional.ofNullable(Pixels.read(id))).orElse(null);
		}
	}

	/** A loose cube this frame (in the layer's own space), its color, and whether it glints (and how brightly). */
	private record Loose(float x, float y, float z, float half, int color, boolean glint, float glow) {
	}

	@Override
	public void submit(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final S state, final float yRot, final float xRot) {
		final Integer id = ((FabricRenderState) state).getData(CloudRegistry.NANITE_MOB);
		if (id == null) {
			return;
		}
		// invisible (a creeper sitting still, a phantom up high, a fox slipping away, a cat pulling itself back together):
		// only its glints show, a faint shimmer you can catch if you look
		final boolean shimmer = state.isInvisible;
		final Identifier texture = this.renderer.getTextureLocation(state);
		final Pixels.Image image = texture != null ? image(texture) : null;
		if (image == null || image.width() == 0) {
			return;
		}
		final boolean far = state.distanceToCameraSq > FAR * FAR;
		final List<Loose> cubes = new ArrayList<>();
		final int[] index = {0};
		this.walk(this.getParentModel().root(), new PoseStack(), texture, image, state.ageInTicks, far, cubes, index);
		if (cubes.isEmpty()) {
			return;
		}
		final int overlay = LivingEntityRenderer.getOverlayCoords(state, 0.0F);
		// (wild nanites: their glints pulse up to their strain's colour instead)
		final Integer wild = ((FabricRenderState) state).getData(CloudRegistry.WILD);
		// (the model is drawn upside down and mirrored, the game's way: undo that, so the cubes are lit and shaded the right way up)
		poseStack.pushPose();
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(CloudDraw.WHITE), (pose, buffer) -> {
			final CubeBatch batch = CubeBatch.of(pose);
			for (Loose cube : cubes) {
				if (!cube.glint() && !shimmer) {
					batch.cube(buffer, -cube.x(), -cube.y(), cube.z(), cube.half(), cube.color(), light, overlay, true);
				} else if (cube.glint() && wild != null && !shimmer) {
					// (solid, at full light: light added over a bright day washes out to white, and the strain couldn't be told)
					batch.cube(buffer, -cube.x(), -cube.y(), cube.z(), cube.half(),
						com.jaymospowers.power.nanite.wild.WildStrain.pulsed(wild, cube.glow() / 0.9F), net.minecraft.util.LightCoordsUtil.FULL_BRIGHT, overlay, false);
				}
			}
		});
		collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final Matrix4f m = pose.pose();
			final Vector3f p = new Vector3f();
			final Vector3f axis = new Vector3f();
			final float[] axes = new float[9];
			for (Loose cube : cubes) {
				if (!cube.glint() || wild != null && !shimmer) {
					continue;
				}
				for (int j = 0; j < 3; j++) {
					m.transformDirection(j == 0 ? cube.half() : 0.0F, j == 1 ? cube.half() : 0.0F, j == 2 ? cube.half() : 0.0F, axis);
					axes[j * 3] = axis.x;
					axes[j * 3 + 1] = axis.y;
					axes[j * 3 + 2] = axis.z;
				}
				m.transformPosition(-cube.x(), -cube.y(), cube.z(), p);
				Glow.box(buffer, p.x, p.y, p.z, axes, wild != null ? Glow.color(cube.glow(), 0.3F, 0.0F, wild) : Glow.color(cube.glow(), 0.45F));
			}
		});
		poseStack.popPose();
	}

	private void walk(final ModelPart part, final PoseStack walk, final Identifier texture, final Pixels.Image image, final float age, final boolean far,
		final List<Loose> cubes, final int[] index) {
		if (!part.visible) {
			return;
		}
		final ModelPartAccessor access = (ModelPartAccessor) (Object) part;
		walk.pushPose();
		part.translateAndRotate(walk);
		if (!part.skipDraw) {
			for (ModelPart.Cube box : access.nanotech$getCubes()) {
				this.box(VoxelCube.of(box, texture, 0), walk.last().pose(), image, age, far, cubes, index[0]++);
			}
		}
		for (ModelPart child : access.nanotech$getChildren().values()) {
			this.walk(child, walk, texture, image, age, far, cubes, index);
		}
		walk.popPose();
	}

	/** A number from 0 to 1, always the same for these two. */
	private static float hash(final long a, final long b) {
		long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL + 0x632BE59BD9B4E019L;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return (h >>> 40) / (float) (1L << 24);
	}

	private void box(final VoxelCube voxels, final Matrix4f m, final Pixels.Image image, final float age, final boolean far, final List<Loose> cubes,
		final int boxIndex) {
		final float scale = new Vector3f(m.m00(), m.m01(), m.m02()).length();
		if (scale < 1.0E-5F) {
			return;
		}
		final float[] d = voxels.data;
		final Vector3f out = new Vector3f();
		for (int v = 0; v < voxels.count; v++) {
			final float pick = hash(boxIndex, v);
			if (pick >= LOOSE) {
				continue;
			}
			final boolean glint = pick < GLINTS;
			if (far && !glint) {
				continue;
			}
			final int o = v * VoxelCube.STRIDE;
			int color = 0;
			for (int face = 0; face < 6 && color == 0; face++) {
				final int x = Math.max(0, Math.min(image.width() - 1, (int) (d[o + VoxelCube.UV + face * 2] * image.width())));
				final int y = Math.max(0, Math.min(image.height() - 1, (int) (d[o + VoxelCube.UV + face * 2 + 1] * image.height())));
				final int argb = image.at(x, y);
				if ((argb >>> 24) >= 26) {
					color = ARGB.opaque(argb);
				}
			}
			if (color == 0) {
				continue; // see-through: nothing there to come loose
			}
			// breathing out and in a little, each at its own pace; the drifters wander off now and then and come back
			final float phase = hash(boxIndex, v + 7919L) * Mth2.TAU;
			float lift = 0.35F + 0.35F * (float) Math.sin(age * 0.11F + phase);
			if (pick < DRIFTERS) {
				final float cycle = (age * 0.02F + hash(boxIndex, v + 104729L)) % 1.0F;
				lift += cycle < 0.5F ? cycle * 9.0F : (1.0F - cycle) * 9.0F;
			}
			final float texel = scale / 16.0F;
			out.set(d[o + VoxelCube.OUTWARD], d[o + VoxelCube.OUTWARD + 1], d[o + VoxelCube.OUTWARD + 2]);
			m.transformDirection(out);
			if (out.lengthSquared() > 1.0E-8F) {
				out.normalize().mul(lift * texel);
			}
			final float cx = d[o] / 16.0F;
			final float cy = d[o + 1] / 16.0F;
			final float cz = d[o + 2] / 16.0F;
			final float px = m.m00() * cx + m.m10() * cy + m.m20() * cz + m.m30() + out.x;
			final float py = m.m01() * cx + m.m11() * cy + m.m21() * cz + m.m31() + out.y;
			final float pz = m.m02() * cx + m.m12() * cy + m.m22() * cz + m.m32() + out.z;
			// black (no light at all) up to full amethyst and back, slowly
			final float glow = glint ? 0.45F + 0.45F * (float) Math.sin(age * 0.12F + phase) : 0.0F;
			cubes.add(new Loose(px, py, pz, texel * (glint ? 0.42F : 0.58F), color, glint, glow));
		}
	}

	/** (A whole turn, in radians.) */
	private static final class Mth2 {
		static final float TAU = (float) (Math.PI * 2.0);
	}
}
