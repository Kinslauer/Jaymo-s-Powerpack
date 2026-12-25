package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;
import com.jaymospowers.client.power.nanite.seed.SeedLook;
import com.jaymospowers.power.nanite.mob.NaniteSwarm;
import com.jaymospowers.power.nanite.wild.WildStrain;
import net.minecraft.client.Minecraft;
import com.jaymospowers.client.power.nanite.bloom.Outlines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * A Nanite Swarm: a cloud of grey nanite cubes, each on its own looping path around the middle, a few of them lit.
 * On someone, the cloud spreads out over them; hit, it scatters for a moment; dying, it falls apart; on fire, its cubes
 * catch one after another, glow and drift up as embers. In the dark it's mostly its lit cubes you see moving.
 */
public final class NaniteSwarmRenderer extends EntityRenderer<NaniteSwarm, NaniteSwarmRenderer.State> {
	/** How many cubes, how many of them lit, and how big (half their size, smallest and the most added). */
	private static final int CUBES = 46;
	private static final float LIT = 0.2F;
	/** A wild swarm lights more of them: the pulse from black to its strain's colour is how you tell it. */
	private static final float WILD_LIT = 0.4F;
	private static final float HALF = 0.032F;
	private static final float HALF_MORE = 0.026F;
	/** How far out they go, calm (most of them nearer than this), and spread out over someone. */
	private static final float CALM_OUT = 0.42F;
	private static final float SPREAD_OUT = 0.85F;
	/** Never darker than this (a swarm in a black cave is still a shape you can make out, just). */
	private static final int LEAST_LIGHT = 3;
	/** Cubes this near your eye aren't drawn (one picking at you shouldn't cover your view). */
	private static final float NOT_IN_YOUR_EYE = 0.45F;

	/** A wild swarm's cubes: near-black, glossy, the corruption in them. */
	private static final int[] WILD_GREYS = {0xFF121016, 0xFF1A1720, 0xFF24202C, 0xFF2E2938};

	public static final class State extends EntityRenderState {
		int id;
		float time;
		float spread;
		float hurt;
		float dying;
		/** A wild one's strain colour (its glints pulse up to it from black, its cubes darker), or -1. */
		int wild = -1;
		/** Where your eye is from it. */
		float eyeX;
		float eyeY;
		float eyeZ;
	}

	public NaniteSwarmRenderer(final EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.25F;
		this.shadowStrength = 0.5F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(final NaniteSwarm entity, final float partialTicks) {
		return super.getBoundingBoxForCulling(entity, partialTicks).inflate(1.0);
	}

	@Override
	public void extractRenderState(final NaniteSwarm entity, final State state, final float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.id = entity.getId();
		state.time = (entity.tickCount + partialTicks) / 20.0F;
		state.spread = entity.spread(partialTicks);
		state.hurt = entity.hurtTime > 0 ? (entity.hurtTime - partialTicks) / 10.0F : 0.0F;
		final WildStrain strain = com.jaymospowers.power.nanite.wild.WildNanites.strain(entity);
		state.wild = strain != null ? strain.color : -1;
		state.dying = entity.deathTime > 0 ? Math.min(1.0F, (entity.deathTime + partialTicks) / 20.0F) : 0.0F;
		final Vec3 eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
		final Vec3 at = entity.getPosition(partialTicks);
		state.eyeX = (float) (eye.x - at.x);
		state.eyeY = (float) (eye.y - at.y);
		state.eyeZ = (float) (eye.z - at.z);
	}

	/** One cube this frame: where (from the swarm's feet), half its size, its grey, lit or not, burning (0 not, up to 1 white-hot). */
	private record Cube(float x, float y, float z, float half, int color, boolean lit, float heat, float pulse) {
	}

	/** A number from 0 to 1 that's always the same for these two numbers. */
	private static float hash(final long a, final long b) {
		long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return (h >>> 40) / (float) (1L << 24);
	}

	@Override
	public void submit(final State state, final PoseStack poseStack, final SubmitNodeCollector collector, final CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		if (state.isInvisible) {
			return;
		}
		final List<Cube> cubes = new ArrayList<>(CUBES);
		final float t = state.time;
		final float spread = state.spread;
		// the middle: half its height up; spread out over someone it rises a little and stretches tall
		final float middle = state.boundingBoxHeight * 0.5F + 0.35F * spread;
		final float tall = 1.0F + 0.9F * spread;
		final float out = CALM_OUT + (SPREAD_OUT - CALM_OUT) * spread;
		final float scatter = 1.0F + 0.7F * state.hurt;
		for (int i = 0; i < CUBES; i++) {
			final long id = state.id;
			// its own path: around and around (some one way, some the other), bobbing up and down as it goes
			final float r = out * (0.35F + 0.65F * (float) Math.sqrt(hash(id, i * 11L))) * scatter;
			final float turn = (1.4F + 2.6F * hash(id, i * 11L + 1)) * (hash(id, i * 11L + 2) < 0.5F ? -1.0F : 1.0F);
			final float around = (float) (Math.PI * 2.0) * hash(id, i * 11L + 3) + t * turn;
			final float bob = (float) Math.sin(t * (1.1F + 1.7F * hash(id, i * 11L + 4)) + 6.28F * hash(id, i * 11L + 5)) * 0.95F;
			final float jitter = 0.025F * (float) Math.sin(t * 13.0F + i * 2.3F);
			float x = r * (float) (Math.cos(bob) * Math.cos(around)) + jitter;
			float y = middle + r * (float) Math.sin(bob) * tall;
			float z = r * (float) (Math.cos(bob) * Math.sin(around)) - jitter;
			float half = HALF + HALF_MORE * hash(id, i * 11L + 6);
			// falling apart: each cube drops and drifts out, smaller and smaller
			if (state.dying > 0.0F) {
				final float d = state.dying;
				x *= 1.0F + 1.2F * d;
				z *= 1.0F + 1.2F * d;
				y = Math.max(half, y - (1.6F + 1.2F * hash(id, i * 11L + 7)) * d * d);
				half *= 1.0F - 0.85F * d;
			}
			// on fire: a third of the cubes are burning, each in its own turn: hotter, then up and away as an ember, then back
			float heat = 0.0F;
			if (state.displayFireAnimation && hash(id, i * 11L + 8) < 0.35F) {
				final float k = (t * 1.4F + hash(id, i * 11L + 9)) % 1.0F;
				heat = 1.0F - k;
				y += k * k * 0.9F;
				x *= 1.0F + 0.4F * k;
				z *= 1.0F + 0.4F * k;
				half *= 1.0F - 0.5F * k;
			}
			// (not right in your eye)
			final float ex = x - state.eyeX;
			final float ey = y - state.eyeY;
			final float ez = z - state.eyeZ;
			if (ex * ex + ey * ey + ez * ez < NOT_IN_YOUR_EYE * NOT_IN_YOUR_EYE) {
				continue;
			}
			final boolean lit = hash(id, i * 11L + 10) < (state.wild >= 0 ? WILD_LIT : LIT);
			final int[] greys = state.wild >= 0 ? WILD_GREYS : SeedLook.GOO;
			final int color = greys[(int) (hash(id, i * 11L + 11) * greys.length) % greys.length];
			cubes.add(new Cube(x, y, z, half, color, lit, heat, 0.5F + 0.5F * (float) Math.sin(t * 7.0F + i * 1.9F)));
		}
		if (cubes.isEmpty()) {
			return;
		}
		final int light = LightCoordsUtil.pack(Math.max(LEAST_LIGHT, LightCoordsUtil.block(state.lightCoords)), LightCoordsUtil.sky(state.lightCoords));
		final int overlay = state.hurt > 0.0F ? OverlayTexture.pack(0, OverlayTexture.RED_OVERLAY_V) : OverlayTexture.NO_OVERLAY;
		Outlines.submit(collector, poseStack, RenderTypes.entityTranslucent(CloudDraw.WHITE), state.outlineColor, (pose, buffer) -> {
			final CubeBatch batch = CubeBatch.of(pose);
			for (Cube cube : cubes) {
				if (!cube.lit() && cube.heat() <= 0.0F) {
					batch.cube(buffer, cube.x(), cube.y(), cube.z(), cube.half(), cube.color(), light, overlay, true);
				} else if (state.wild >= 0 && cube.heat() <= 0.0F) {
					// (solid, at full light: light added over a bright day washes out to white, and the strain couldn't be told)
					batch.cube(buffer, cube.x(), cube.y(), cube.z(), cube.half(), WildStrain.pulsed(state.wild, cube.pulse()), LightCoordsUtil.FULL_BRIGHT,
						overlay, false);
				}
			}
		});
		collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final Matrix4f m = pose.pose();
			final Vector3f p = new Vector3f();
			final Vector3f axis = new Vector3f();
			final float[] axes = new float[9];
			for (Cube cube : cubes) {
				if (cube.heat() <= 0.0F && (!cube.lit() || state.wild >= 0)) {
					continue;
				}
				final float half = cube.half() * 0.85F;
				for (int j = 0; j < 3; j++) {
					m.transformDirection(j == 0 ? half : 0.0F, j == 1 ? half : 0.0F, j == 2 ? half : 0.0F, axis);
					axes[j * 3] = axis.x;
					axes[j * 3 + 1] = axis.y;
					axes[j * 3 + 2] = axis.z;
				}
				m.transformPosition(cube.x(), cube.y(), cube.z(), p);
				if (cube.heat() > 0.0F) {
					// an ember: from yellow-hot to a dull red glow
					final float glow = cube.heat();
					Glow.box(buffer, p.x, p.y, p.z, axes, Glow.color(0.95F * glow, 0.6F * glow, 0.0F, glow > 0.6F ? 0xFFB347 : 0xFF6A1C));
				} else {
					Glow.box(buffer, p.x, p.y, p.z, axes, Glow.color(0.55F + 0.35F * cube.pulse(), 0.5F));
				}
			}
		});
	}
}
