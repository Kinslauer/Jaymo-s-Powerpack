package com.jaymospowers.client.power.nanite.cloud;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.client.power.nanite.look.Pixels;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import com.jaymospowers.client.power.nanite.mixin.RenderSetupAccessor;
import com.jaymospowers.client.power.nanite.mixin.RenderTypeAccessor;
import com.jaymospowers.client.power.nanite.voxel.VoxelCube;
import com.jaymospowers.power.nanite.form.MobCopy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The cube version of a copied mob: the mob is "drawn" once, standing still and facing forward, into something
 * that only takes notes, and every texel of every box it would have drawn (its body, wool, clothes, eyes...)
 * becomes a spot for a cube, in that texel's color. The body's cubes fly into these spots while it changes;
 * once they're all there, the real mob is drawn instead (see MobLook).
 */
public final class MobShape {
	private MobShape() {
	}

	/** Shapes already worked out, by copy (a handful at most). */
	private static final Map<MobCopy, FormShape> CACHE = new LinkedHashMap<>(8, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(final Map.Entry<MobCopy, FormShape> eldest) {
			return this.size() > 8;
		}
	};

	/** Spots closer than this (blocks) are the same spot (an overlay drawn on top of the body, like a villager's clothes). */
	private static final float SAME_SPOT = 1.0F / 32.0F;

	/** The shape for this copy, made with the world's own models and pictures; {@code cubes} is how many cubes the body has. */
	public static FormShape of(final MobCopy copy, final Level level, final int cubes) {
		synchronized (CACHE) {
			final FormShape known = CACHE.get(copy);
			if (known != null) {
				return known;
			}
		}
		FormShape shape = null;
		try {
			shape = build(copy, level, cubes);
		} catch (RuntimeException e) {
			NaniteBody.LOG.warn("Couldn't work out the cube shape of a {}: {}", copy.type(), e.toString());
		}
		if (shape == null) {
			shape = FormShapes.squeeze();
		}
		synchronized (CACHE) {
			CACHE.put(copy, shape);
		}
		return shape;
	}

	public static void clear() {
		synchronized (CACHE) {
			CACHE.clear();
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static @Nullable FormShape build(final MobCopy copy, final Level level, final int cubes) {
		final Mob mob = copy.makeStandIn(level);
		if (mob == null) {
			return null;
		}
		mob.setSilent(true);
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player != null) {
			// somewhere loaded (its light and shadow are worked out too, though only its shape is wanted)
			mob.setPos(minecraft.player.getX(), minecraft.player.getY(), minecraft.player.getZ());
		}
		final EntityRenderer renderer = minecraft.getEntityRenderDispatcher().getRenderer((Entity) mob);
		final EntityRenderState state = renderer.createRenderState(mob, 1.0F);
		if (state instanceof LivingEntityRenderState living) {
			// standing still, facing forward (+z), looking straight ahead
			living.bodyRot = 0.0F;
			living.yRot = 0.0F;
			living.xRot = 0.0F;
			living.walkAnimationPos = 0.0F;
			living.walkAnimationSpeed = 0.0F;
			living.deathTime = 0.0F;
			living.hasRedOverlay = false;
			living.isInvisible = false;
			living.isInvisibleToPlayer = false;
		}
		state.nameTag = null;
		state.scoreText = null;
		state.leashStates = null;
		final Notes notes = new Notes(cubes);
		renderer.submit(state, new PoseStack(), notes, new CameraRenderState());
		return notes.shape();
	}

	/** Where the texture of a model is (the picture its boxes are cut from), from what it'd be drawn with. */
	private static @Nullable Identifier textureOf(final RenderType type) {
		try {
			final Map<String, ?> textures = ((RenderSetupAccessor) (Object) ((RenderTypeAccessor) type).nanotech$state()).nanotech$textures();
			final Object binding = textures.get("Sampler0");
			if (binding == null) {
				return null;
			}
			return (Identifier) locationOf(binding).invoke(binding);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	private static @Nullable Method location;

	private static Method locationOf(final Object binding) throws NoSuchMethodException {
		Method found = location;
		if (found == null) {
			final RecordComponent[] parts = binding.getClass().getRecordComponents();
			if (parts != null) {
				for (RecordComponent part : parts) {
					if (part.getType() == Identifier.class) {
						found = part.getAccessor();
						break;
					}
				}
			}
			if (found == null) {
				found = binding.getClass().getDeclaredMethod("location");
			}
			found.setAccessible(true);
			location = found;
		}
		return found;
	}

	/** A box the mob drew, as it sits in the world: the way into its own frame (blocks), and its corners there. */
	private record Box(Matrix4f inverse, float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
		/** How far inside a box a spot must be to be hidden by it (a spot on a box's own surface sits half a texel in). */
		private static final float DEEP = 0.6F / 16.0F;

		static Box of(final ModelPart.Cube cube, final Matrix4f m) {
			float minX = Float.MAX_VALUE;
			float minY = Float.MAX_VALUE;
			float minZ = Float.MAX_VALUE;
			float maxX = -Float.MAX_VALUE;
			float maxY = -Float.MAX_VALUE;
			float maxZ = -Float.MAX_VALUE;
			for (ModelPart.Polygon polygon : cube.polygons) {
				for (ModelPart.Vertex vertex : polygon.vertices()) {
					minX = Math.min(minX, vertex.x());
					minY = Math.min(minY, vertex.y());
					minZ = Math.min(minZ, vertex.z());
					maxX = Math.max(maxX, vertex.x());
					maxY = Math.max(maxY, vertex.y());
					maxZ = Math.max(maxZ, vertex.z());
				}
			}
			final Matrix4f inverse = new Matrix4f(m);
			if (Math.abs(inverse.determinant()) < 1.0E-12F) {
				return new Box(inverse, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F); // squashed flat: hides nothing
			}
			inverse.invert();
			return new Box(inverse, minX / 16.0F, minY / 16.0F, minZ / 16.0F, maxX / 16.0F, maxY / 16.0F, maxZ / 16.0F);
		}

		/** Is this spot (form space; changed in place) well inside this box? */
		boolean covers(final Vector3f spot) {
			this.inverse.transformPosition(spot);
			return spot.x > this.minX + DEEP && spot.x < this.maxX - DEEP
				&& spot.y > this.minY + DEEP && spot.y < this.maxY - DEEP
				&& spot.z > this.minZ + DEEP && spot.z < this.maxZ - DEEP;
		}
	}

	/** Takes notes of what the mob draws: every model it draws becomes spots. Everything else is ignored. */
	private static final class Notes implements SubmitNodeCollector {
		private final int cubes;
		private final Map<Long, Integer> where = new HashMap<>();
		private final List<float[]> spots = new ArrayList<>();
		private final List<int[]> colors = new ArrayList<>();
		/** Which drawn box each spot is on (an index into {@link #boxes}). */
		private final List<Integer> owners = new ArrayList<>();
		/** Every box the mob drew: the way into its own frame, and its size there (blocks, puffed-out layers included). */
		private final List<Box> boxes = new ArrayList<>();
		private final Vector3f ax = new Vector3f();
		private final Vector3f ay = new Vector3f();
		private final Vector3f az = new Vector3f();
		private final Matrix3f axes = new Matrix3f();
		private final Quaternionf turn = new Quaternionf();

		Notes(final int cubes) {
			this.cubes = cubes;
		}

		@Override
		public <S> void submitModel(
			final Model<? super S> model, final S state, final PoseStack poseStack, final RenderType renderType, final int lightCoords,
			final int overlayCoords, final int tintedColor, final @Nullable UvMapping uvMapping, final int outlineColor
		) {
			if (uvMapping != null) {
				return; // drawn from a shared picture sheet: rare for mobs, and not worth the trouble
			}
			final Identifier texture = textureOf(renderType);
			final Pixels.Image image = texture != null ? Pixels.read(texture) : null;
			if (image == null || image.width() == 0) {
				return;
			}
			model.setupAnim(state);
			final PoseStack walk = new PoseStack();
			walk.last().set(poseStack.last());
			this.walk(model.root(), walk, texture, image, tintedColor);
		}

		private void walk(final ModelPart part, final PoseStack poseStack, final Identifier texture, final Pixels.Image image, final int tint) {
			if (!part.visible) {
				return;
			}
			final ModelPartAccessor access = (ModelPartAccessor) (Object) part;
			poseStack.pushPose();
			part.translateAndRotate(poseStack);
			if (!part.skipDraw) {
				for (ModelPart.Cube cube : access.nanotech$getCubes()) {
					this.cube(cube, VoxelCube.of(cube, texture, 0), poseStack.last().pose(), image, tint);
				}
			}
			for (ModelPart child : access.nanotech$getChildren().values()) {
				this.walk(child, poseStack, texture, image, tint);
			}
			poseStack.popPose();
		}

		private void cube(final ModelPart.Cube cube, final VoxelCube voxels, final Matrix4f m, final Pixels.Image image, final int tint) {
			this.ax.set(m.m00(), m.m01(), m.m02());
			this.ay.set(m.m10(), m.m11(), m.m12());
			this.az.set(m.m20(), m.m21(), m.m22());
			final float lx = this.ax.length() / 16.0F;
			final float ly = this.ay.length() / 16.0F;
			final float lz = this.az.length() / 16.0F;
			if (lx < 1.0E-5F || ly < 1.0E-5F || lz < 1.0E-5F) {
				return; // squashed flat (a hidden part): nothing to see
			}
			this.axes.set(this.ax.normalize(), this.ay.normalize(), this.az.normalize());
			this.axes.getNormalizedRotation(this.turn);
			final int owner = this.boxes.size();
			this.boxes.add(Box.of(cube, m));
			final float[] d = voxels.data;
			for (int v = 0; v < voxels.count; v++) {
				final int o = v * VoxelCube.STRIDE;
				final int[] faces = new int[6];
				int main = 0;
				for (int face = 0; face < 6; face++) {
					final float u = d[o + VoxelCube.UV + face * 2];
					final float t = d[o + VoxelCube.UV + face * 2 + 1];
					final int x = Math.max(0, Math.min(image.width() - 1, (int) (u * image.width())));
					final int y = Math.max(0, Math.min(image.height() - 1, (int) (t * image.height())));
					final int argb = image.at(x, y);
					if ((argb >>> 24) >= 26) {
						faces[face] = ARGB.opaque(ARGB.multiply(argb, tint));
						if (main == 0) {
							main = faces[face];
						}
					}
				}
				if (main == 0) {
					continue; // see-through all round
				}
				for (int face = 0; face < 6; face++) {
					if (faces[face] == 0) {
						faces[face] = main;
					}
				}
				final float cx = d[o] / 16.0F;
				final float cy = d[o + 1] / 16.0F;
				final float cz = d[o + 2] / 16.0F;
				final float px = m.m00() * cx + m.m10() * cy + m.m20() * cz + m.m30();
				final float py = m.m01() * cx + m.m11() * cy + m.m21() * cz + m.m31();
				final float pz = m.m02() * cx + m.m12() * cy + m.m22() * cz + m.m32();
				final float[] spot = {
					px, py, pz,
					d[o + VoxelCube.HALF] * lx, d[o + VoxelCube.HALF + 1] * ly, d[o + VoxelCube.HALF + 2] * lz,
					this.turn.x, this.turn.y, this.turn.z, this.turn.w
				};
				final long key = key(px, py, pz);
				final Integer already = this.where.get(key);
				if (already != null) {
					// drawn over something already there (clothes over a body): the top one shows
					this.spots.set(already, spot);
					this.colors.set(already, faces);
					this.owners.set(already, owner);
				} else {
					this.where.put(key, this.spots.size());
					this.spots.add(spot);
					this.colors.add(faces);
					this.owners.add(owner);
				}
			}
		}

		private static long key(final float x, final float y, final float z) {
			final long qx = Math.round(x / SAME_SPOT) & 0x1FFFFF;
			final long qy = Math.round(y / SAME_SPOT) & 0x1FFFFF;
			final long qz = Math.round(z / SAME_SPOT) & 0x1FFFFF;
			return qx << 42 | qy << 21 | qz;
		}

		@Nullable FormShape shape() {
			// spots covered over by another box (a sheep's body under its wool, the top of a leg inside the body) can't be seen:
			// no cubes go there
			final Vector3f local = new Vector3f();
			for (int i = this.spots.size() - 1; i >= 0; i--) {
				final float[] spot = this.spots.get(i);
				final int owner = this.owners.get(i);
				for (int b = 0; b < this.boxes.size(); b++) {
					if (b != owner && this.boxes.get(b).covers(local.set(spot[0], spot[1], spot[2]))) {
						this.spots.remove(i);
						this.colors.remove(i);
						this.owners.remove(i);
						break;
					}
				}
			}
			final int count = this.spots.size();
			if (count == 0) {
				return null;
			}
			// With more spots than cubes, not every spot gets one: the cubes grow to cover the gaps.
			final float grow = count > this.cubes ? Math.min(2.5F, (float) Math.sqrt((double) count / this.cubes)) : 1.0F;
			final float[] flat = new float[count * 3];
			final float[] halves = new float[count * 3];
			final float[] turns = new float[count * 4];
			final int[] flatColors = new int[count * 6];
			float midX = 0.0F;
			float midY = 0.0F;
			float midZ = 0.0F;
			for (int s = 0; s < count; s++) {
				final float[] spot = this.spots.get(s);
				flat[s * 3] = spot[0];
				flat[s * 3 + 1] = spot[1];
				flat[s * 3 + 2] = spot[2];
				halves[s * 3] = spot[3] * grow;
				halves[s * 3 + 1] = spot[4] * grow;
				halves[s * 3 + 2] = spot[5] * grow;
				System.arraycopy(spot, 6, turns, s * 4, 4);
				System.arraycopy(this.colors.get(s), 0, flatColors, s * 6, 6);
				midX += spot[0];
				midY += spot[1];
				midZ += spot[2];
			}
			// left-over cubes tuck away in the middle of the mob
			return new FormShape(flat, 0.5F / 16.0F, new int[count], flatColors, midX / count, midY / count, midZ / count, true, false, false,
				halves, turns);
		}

		// ------------------------------------------------------------ everything else the mob might draw: ignored

		@Override
		public OrderedSubmitNodeCollector order(final int order) {
			return this;
		}

		@Override
		public void submitShadow(final PoseStack poseStack, final float radius, final List<EntityRenderState.ShadowPiece> pieces) {
		}

		@Override
		public void submitNameTag(
			final PoseStack poseStack, final @Nullable Vec3 nameTagAttachment, final int offset, final Component name, final boolean seeThrough,
			final int lightCoords, final CameraRenderState camera
		) {
		}

		@Override
		public void submitText(
			final PoseStack poseStack, final float x, final float y, final FormattedCharSequence string, final boolean dropShadow,
			final Font.DisplayMode displayMode, final int lightCoords, final int color, final int backgroundColor, final int outlineColor
		) {
		}

		@Override
		public void submitTextBackground(
			final PoseStack poseStack, final float x0, final float y0, final float x1, final float y1, final int color, final Font.DisplayMode displayMode,
			final int lightCoords
		) {
		}

		@Override
		public void submitFlame(final PoseStack poseStack, final EntityRenderState renderState, final Quaternionf rotation) {
		}

		@Override
		public void submitLeash(final PoseStack poseStack, final EntityRenderState.LeashState leashState) {
		}

		@Override
		public <S> void submitCrumblingOverlay(
			final Model<? super S> model, final S state, final PoseStack poseStack, final RenderType renderType, final int lightCoords,
			final int overlayCoords, final int tintedColor, final ModelFeatureRenderer.CrumblingOverlay crumblingOverlay
		) {
		}

		@Override
		public void submitMovingBlock(final PoseStack poseStack, final MovingBlockRenderState movingBlockRenderState, final int outlineColor) {
		}

		@Override
		public void submitBlockModel(
			final PoseStack poseStack, final RenderType renderType, final List<BlockStateModelPart> parts, final int[] tintLayers, final int lightCoords,
			final int overlayCoords, final int outlineColor
		) {
		}

		@Override
		public void submitBreakingBlockModel(final PoseStack poseStack, final List<BlockStateModelPart> parts, final int progress, final boolean isBlockTranslucent) {
		}

		@Override
		public void submitShapeOutline(
			final PoseStack poseStack, final VoxelShape shape, final RenderType renderType, final int color, final float width, final boolean afterTerrain
		) {
		}

		@Override
		public void submitItem(
			final PoseStack poseStack, final ItemDisplayContext displayContext, final int lightCoords, final int overlayCoords, final int outlineColor,
			final int[] tintLayers, final ItemQuads quads, final ItemStackRenderState.FoilType foilType
		) {
		}

		@Override
		public void submitCustomGeometry(final PoseStack poseStack, final RenderType renderType, final SubmitNodeCollector.CustomGeometryRenderer customGeometryRenderer) {
		}

		@Override
		public void submitQuadParticleGroup(final QuadParticleRenderState particles) {
		}

		@Override
		public void submitGizmoPrimitives(
			final net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives.Group group, final CameraRenderState camera, final boolean onTop
		) {
		}

		@Override
		public void submitBlockModel(
			final PoseStack poseStack, final java.util.function.Function<net.minecraft.client.renderer.chunk.ChunkSectionLayer, RenderType> renderTypes,
			final boolean translucent, final List<BlockStateModelPart> parts, final net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh mesh,
			final int[] tintLayers, final int lightCoords, final int overlayCoords, final int outlineColor
		) {
		}

		@Override
		public void submitBreakingBlockModel(
			final PoseStack poseStack, final List<BlockStateModelPart> parts, final net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh mesh, final int progress,
			final boolean isBlockTranslucent
		) {
		}

		@Override
		public void submitItem(
			final PoseStack poseStack, final ItemDisplayContext displayContext, final int lightCoords, final int overlayCoords, final int outlineColor,
			final int[] tintLayers, final ItemQuads quads, final net.fabricmc.fabric.api.client.renderer.v1.mesh.MeshView mesh,
			final ItemStackRenderState.FoilType foilType
		) {
		}
	}
}
