package com.jaymospowers.client.blood;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlas;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ParticleGroupRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;

/**
 * (0.15.93) How {@link BloodPuddle}s are drawn (Iron's Simple Blood's {@code BloodDecalRenderState}, ported to 26.3):
 * their own particle group ({@link #TYPE}, registered through Fabric's {@code ParticleGroupRegistry}), whose render
 * state is a {@link QuadParticleRenderState} that hands vanilla's quad particle renderer ready-made vertices instead of
 * camera-facing squares, so a puddle can be cut to the block tops it lies on.
 */
public final class BloodDecals {
	public static final ParticleRenderType TYPE = new ParticleRenderType("jaymospowers:blood_decal", "BD");

	/** The puddles', footprints' and wall marks' pipeline: the translucent particle pipeline with a depth bias, so a
	 * decal coplanar with a block wins the depth test against it instead of z-fighting with it past a few dozen blocks.
	 * {@link RenderPipelines} keeps {@code PARTICLE_SNIPPET} private, so it is taken reflectively and only the
	 * depth-stencil state changes; {@link #registerPipeline} puts it with the pipelines the engine compiles at startup. */
	private static final RenderPipeline DECAL_PIPELINE = decalPipeline();

	static {
		registerPipeline(DECAL_PIPELINE);
		BloodDecalsIris.assign(DECAL_PIPELINE);
	}

	/** The layer {@link BloodPuddle}s, {@linkplain BloodPuddle#printQuad footprints} and {@link BloodWallMark}s are
	 * drawn with: translucent textured quads on the particles atlas through {@link #DECAL_PIPELINE}. */
	public static final SingleQuadParticle.Layer DECAL_LAYER =
		new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_PARTICLES, DECAL_PIPELINE, RenderPipelines.OIT_PARTICLE);

	/** (Andy's Visceral pick) Blood soaked into a block's own pattern ({@link BloodPuddle}): the block atlas, same pipeline. */
	public static final SingleQuadParticle.Layer SOAK_LAYER =
		new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_BLOCKS, DECAL_PIPELINE, RenderPipelines.OIT_PARTICLE);

	private BloodDecals() {
	}

	/** The texture a block shows (its particle texture, as its breaking crumbs use), or null if it has none to show. */
	static net.minecraft.client.renderer.texture.@org.jspecify.annotations.Nullable TextureAtlasSprite blockSprite(
		net.minecraft.world.level.block.state.BlockState state) {
		Object models = net.minecraft.client.Minecraft.getInstance().getModelManager().getBlockStateModelSet();
		if (models != spriteModels) {
			// resources reloaded: the sprites looked up before are stale
			SPRITES.clear();
			spriteModels = models;
		}
		// looked up once per block state (every puddle soak asks every frame), null kept as NO_SPRITE
		Object cached = SPRITES.get(state);
		if (cached != null) {
			return cached == NO_SPRITE ? null : (net.minecraft.client.renderer.texture.TextureAtlasSprite) cached;
		}
		net.minecraft.client.renderer.texture.TextureAtlasSprite found = lookUpBlockSprite(state);
		SPRITES.put(state, found == null ? NO_SPRITE : found);
		return found;
	}

	/** {@link #blockSprite} by block state, for the model set {@link #spriteModels}; render thread only. */
	private static final Map<net.minecraft.world.level.block.state.BlockState, Object> SPRITES = new IdentityHashMap<>();
	private static final Object NO_SPRITE = new Object();
	private static @org.jspecify.annotations.Nullable Object spriteModels;

	private static net.minecraft.client.renderer.texture.@org.jspecify.annotations.Nullable TextureAtlasSprite lookUpBlockSprite(
		net.minecraft.world.level.block.state.BlockState state) {
		try {
			net.minecraft.client.renderer.texture.TextureAtlasSprite sprite = net.minecraft.client.Minecraft.getInstance().getModelManager()
				.getBlockStateModelSet().getParticleMaterial(state).sprite();
			return sprite.atlasLocation().equals(TextureAtlas.LOCATION_BLOCKS) ? sprite : null;
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** (0.19.63) Anything drawn as ready-made quads in this group: blood and water puddles, underwater light shafts. */
	public interface Decal {
		/** Whether the camera could see it. */
		boolean visible(Frustum frustum);

		/** Lays its quads into {@code decals} for this frame. */
		void emit(State decals, Camera camera, float partialTick);
	}

	/** The puddles (and other {@link Decal}s); each frame lays the ones in view into its {@link State}. */
	static final class Group extends ParticleGroup<net.minecraft.client.particle.Particle> {
		private final State state = new State();

		Group(ParticleEngine engine) {
			super(engine);
		}

		@Override
		public ParticleGroupRenderState extractRenderState(Frustum frustum, Camera camera, float partialTick) {
			for (net.minecraft.client.particle.Particle particle : this.particles) {
				if (particle instanceof Decal decal && decal.visible(frustum)) {
					decal.emit(this.state, camera, partialTick);
				}
			}
			return this.state;
		}
	}

	/** This frame's puddle vertices (camera-relative), by layer, four to a quad. Cleared by vanilla each frame. */
	public static final class State extends QuadParticleRenderState {
		private final Map<SingleQuadParticle.Layer, Vertices> layers = new IdentityHashMap<>();
		private int count;

		public void add(SingleQuadParticle.Layer layer, float x, float y, float z, float u, float v, int color, int light) {
			this.layers.computeIfAbsent(layer, l -> new Vertices()).add(x, y, z, u, v, color, light);
			this.count++;
		}

		@Override
		public void clear() {
			this.layers.values().forEach(Vertices::clear);
			this.count = 0;
		}

		@Override
		public boolean isEmpty() {
			return this.count == 0;
		}

		@Override
		public Set<SingleQuadParticle.Layer> layers() {
			Set<SingleQuadParticle.Layer> used = new HashSet<>();
			this.layers.forEach((layer, vertices) -> {
				if (vertices.size > 0) {
					used.add(layer);
				}
			});
			return used;
		}

		@Override
		public void buildLayer(SingleQuadParticle.Layer layer, VertexConsumer consumer) {
			Vertices vertices = this.layers.get(layer);
			if (vertices != null) {
				vertices.build(consumer);
			}
		}

		@Override
		public void submit(SubmitNodeCollector collector, CameraRenderState camera) {
			if (this.count > 0) {
				collector.submitQuadParticleGroup(this);
			}
		}
	}

	/** A growable list of vertices: position and UV as floats, colour and light as ints. */
	private static final class Vertices {
		private float[] floats = new float[1024 * 5];
		private int[] ints = new int[1024 * 2];
		private int size;

		void add(float x, float y, float z, float u, float v, int color, int light) {
			if (this.size * 2 >= this.ints.length) {
				this.floats = Arrays.copyOf(this.floats, this.floats.length * 2);
				this.ints = Arrays.copyOf(this.ints, this.ints.length * 2);
			}
			int f = this.size * 5, i = this.size * 2;
			this.floats[f] = x;
			this.floats[f + 1] = y;
			this.floats[f + 2] = z;
			this.floats[f + 3] = u;
			this.floats[f + 4] = v;
			this.ints[i] = color;
			this.ints[i + 1] = light;
			this.size++;
		}

		void build(VertexConsumer consumer) {
			for (int n = 0; n < this.size; n++) {
				int f = n * 5, i = n * 2;
				consumer.addVertex(this.floats[f], this.floats[f + 1], this.floats[f + 2]).setUv(this.floats[f + 3], this.floats[f + 4])
					.setColor(this.ints[i]).setLight(this.ints[i + 1]);
			}
		}

		void clear() {
			this.size = 0;
		}
	}

	/** The translucent particle pipeline with a depth bias: {@code PARTICLE_SNIPPET} is private on {@link RenderPipelines},
	 * so this takes it reflectively; only the depth-stencil state changes. */
	private static RenderPipeline decalPipeline() {
		try {
			Field snippet = RenderPipelines.class.getDeclaredField("PARTICLE_SNIPPET");
			snippet.setAccessible(true);
			RenderPipeline.Snippet base = (RenderPipeline.Snippet) snippet.get(null);
			return RenderPipeline.builder(base)
				.withLocation("pipeline/jaymospowers_blood_decal")
				// the snippet has no colour target; without one the pipeline doesn't match the particle pass and the
				// game crashes on the first decal drawn ("color attachment count must match"): same as TRANSLUCENT_PARTICLE
				.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
				.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true, 1.0F, 1.0F))
				.build();
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("jaymospowers: couldn't build the blood decal pipeline", e);
		}
	}

	/** Puts {@code pipeline} with {@link RenderPipelines}' private {@code register} so the engine compiles it at startup
	 * with the required pipelines. */
	private static void registerPipeline(RenderPipeline pipeline) {
		try {
			Method register = RenderPipelines.class.getDeclaredMethod("register", RenderPipeline.class);
			register.setAccessible(true);
			register.invoke(null, pipeline);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("jaymospowers: couldn't register the blood decal pipeline", e);
		}
	}
}
