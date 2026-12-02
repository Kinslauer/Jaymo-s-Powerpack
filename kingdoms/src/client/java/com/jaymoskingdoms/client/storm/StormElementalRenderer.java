package com.jaymoskingdoms.client.storm;

import com.jaymoskingdoms.storm.StormElementalEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * The Storm Elemental ({@link StormElementalEntity}) drawn from soft cloud puffs ({@link StormPuffs}), posed in code
 * ({@link StormElementalPose}): a small dense head, a big chest with broad shoulders, arms as chains of puffs thinning to
 * the hands, and a spinning funnel narrowing to a tip. Head and chest are darker and denser than the arms and funnel, so
 * the figure reads from 10 to 20 blocks. A glowing core in its chest pulses and flares as it casts, two eye slits turn
 * with its head, and every few ticks an arc runs from its core to its head, a hand, a shoulder or its tip, lighting the
 * puffs at both ends. Hurt, its puffs flicker red and twitch; forming, they gather from a whirl at the ground; going or
 * dying, they drift apart and fade. Past {@link #DETAIL_DISTANCE} blocks only the main puffs are drawn, a little bigger.
 * Ported from Stormcaller's StormElementalRenderer and ElementalFx (MIT, Drehverschluss).
 */
public final class StormElementalRenderer extends EntityRenderer<StormElementalEntity, StormElementalRenderer.State> {
	private static final double DETAIL_DISTANCE = 24.0, ARC_DISTANCE = 48.0, GLOW_DISTANCE = 96.0;
	private static final float[] HURT = {0.78F, 0.12F, 0.10F};
	/** An arc in the body every this many ticks (sometimes one more between), and how far it lights the puffs. */
	private static final int ARC_EVERY = 4;
	private static final float GLOW_RANGE = 0.45F;
	private static final StormElementalPose.Anchor[] ARC_ENDS = {
		StormElementalPose.Anchor.HEAD, StormElementalPose.Anchor.HAND_LEFT, StormElementalPose.Anchor.HAND_RIGHT,
		StormElementalPose.Anchor.TIP, StormElementalPose.Anchor.TIP, StormElementalPose.Anchor.SHOULDER_LEFT,
		StormElementalPose.Anchor.SHOULDER_RIGHT, StormElementalPose.Anchor.HAND_LEFT, StormElementalPose.Anchor.HAND_RIGHT,
	};

	private enum Part {
		TORSO, HEAD, ARM_LEFT, ARM_RIGHT, VORTEX
	}

	/**
	 * One puff: where it sits ({@code local}, or a small jitter on an arm or the funnel at {@code t} along it), half size,
	 * shade, alpha, phase, its delay as it forms, which way it drifts as it goes, and whether it's left out from afar.
	 */
	private record Puff(Part part, Vec3 local, double t, float size, float shade, float alpha, float phase, float delay, int variant,
		Vec3 dir, boolean detail) {
	}

	public static final class State extends EntityRenderState {
		final List<StormPuffs.Quad> puffs = new ArrayList<>();
		boolean glows;
		Vec3 core = Vec3.ZERO;
		float coreRadius, coreAlpha, eyeAlpha;
		Vec3[] eyes;
		Vec3 eyeUp = Vec3.ZERO;
		/** This tick's arc in the body (from the entity), or null. */
		List<Vec3> arc;
		float arcAlpha;
	}

	private final Map<Integer, List<Puff>> layouts = new HashMap<>();

	StormElementalRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.4F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(StormElementalEntity e, State state, float partialTicks) {
		super.extractRenderState(e, state, partialTicks);
		state.puffs.clear();
		state.glows = false;
		state.arc = null;
		if (e.isInvisible()) {
			return;
		}
		StormElementalPose pose = new StormElementalPose(e, partialTicks);
		if (pose.vanish >= 1.0F) {
			return;
		}
		double distanceSq = state.distanceToCameraSq;
		boolean far = distanceSq > DETAIL_DISTANCE * DETAIL_DISTANCE;
		float presence = pose.appear * (1.0F - pose.vanish);
		float pulse = 0.5F + 0.5F * Mth.sin(pose.age * 0.12F);
		// the core and eyes
		if (distanceSq < GLOW_DISTANCE * GLOW_DISTANCE && presence > 0.01F) {
			state.glows = true;
			state.core = pose.anchor(StormElementalPose.Anchor.CORE);
			state.coreRadius = (0.15F + 0.03F * pulse + 0.2F * pose.coreBoost) * presence;
			state.coreAlpha = Mth.clamp((0.6F + 0.15F * pulse + 0.4F * pose.coreBoost) * presence, 0.0F, 1.0F);
			state.eyes = pose.eyes();
			state.eyeUp = pose.eyeUp();
			state.eyeAlpha = 0.95F * presence;
		}
		// an arc from its core every few ticks, the same through them, a new zigzag each tick
		Vec3 arcEnd = null;
		if (distanceSq < ARC_DISTANCE * ARC_DISTANCE && pose.appear >= 0.6F && pose.vanish <= 0.5F) {
			int phase = Math.floorMod(e.tickCount + e.getId() * 3, ARC_EVERY);
			int window = Math.floorDiv(e.tickCount + e.getId() * 3, ARC_EVERY);
			RandomSource pick = RandomSource.create(e.getId() * 977L + window);
			StormElementalPose.Anchor end = ARC_ENDS[pick.nextInt(ARC_ENDS.length)];
			boolean extra = pick.nextFloat() < 0.35F;
			if (phase < ARC_EVERY / 2 || extra) {
				float life = phase < ARC_EVERY / 2 ? phase : phase - ARC_EVERY / 2;
				Vec3 from = pose.anchor(StormElementalPose.Anchor.CORE);
				arcEnd = pose.anchor(extra && phase >= ARC_EVERY / 2 ? ARC_ENDS[pick.nextInt(ARC_ENDS.length)] : end);
				state.arc = StormArcs.jagged(from, arcEnd, 0.18F, 0.16F, 0.12F, 12, RandomSource.create(e.getId() * 31L + e.tickCount));
				state.arcAlpha = (1.0F - (life + partialTicks) / (ARC_EVERY / 2 + 1.0F)) * (1.0F - pose.vanish);
			}
		}
		// the puffs
		float sizeScale = far ? 1.15F : 1.0F;
		float tint = pose.hurt * 0.6F;
		float coreLight = 0.15F + 0.1F * pulse + 0.6F * pose.coreBoost;
		RandomSource jitter = RandomSource.create(e.getId() * 131L + e.tickCount);
		float[] color = StormPuffs.baseColor(e.level());
		Vec3 core = pose.anchor(StormElementalPose.Anchor.CORE);
		for (Puff puff : layoutFor(e.getId())) {
			if (puff.detail() && far) {
				continue;
			}
			Vec3 local = switch (puff.part()) {
				case TORSO, HEAD -> puff.local();
				case ARM_LEFT -> pose.armLocal(true, puff.t()).add(puff.local());
				case ARM_RIGHT -> pose.armLocal(false, puff.t()).add(puff.local());
				case VORTEX -> pose.vortexLocal(puff.t(), puff.phase()).add(puff.local());
			};
			local = local.add(0.025 * Math.sin(pose.age * 0.07 + puff.phase()), 0.025 * Math.sin(pose.age * 0.09 + puff.phase() * 1.3),
				0.025 * Math.sin(pose.age * 0.06 + puff.phase() * 0.7));
			float size = puff.size() * sizeScale, alpha = puff.alpha();
			// forming: gathered from a whirl at the ground
			if (pose.appear < 1.0F) {
				float p = StormPuffs.smooth(pose.appear * 1.35F - puff.delay());
				double angle = puff.phase() * 3.0 + pose.age * 0.35;
				local = new Vec3(Math.cos(angle) * 0.55, 0.1 + 0.5 * (puff.phase() / 6.28), Math.sin(angle) * 0.55).lerp(local, p);
				size *= 0.4F + 0.6F * p;
				alpha *= Mth.clamp(pose.appear * 2.0F, 0.0F, 1.0F);
			}
			// going: drifted apart and faded
			if (pose.vanish > 0.0F) {
				local = local.add(puff.dir().scale(pose.vanish * 1.3)).add(0.0, pose.vanish * 0.5, 0.0);
				alpha *= (float)Math.pow(1.0F - pose.vanish, 1.3);
				size *= 1.0F + 0.4F * pose.vanish;
			}
			double trail = switch (puff.part()) {
				case ARM_LEFT, ARM_RIGHT -> puff.t() * 0.8;
				case VORTEX -> puff.t();
				default -> 0.0;
			};
			Vec3 at = pose.offset(local, puff.part() == Part.HEAD, trail);
			if (pose.hurt > 0.0F) {
				at = at.add((jitter.nextDouble() - 0.5) * 0.1 * pose.hurt, (jitter.nextDouble() - 0.5) * 0.1 * pose.hurt,
					(jitter.nextDouble() - 0.5) * 0.1 * pose.hurt);
			}
			float glow = 0.0F;
			if (puff.part() == Part.TORSO) {
				glow += coreLight * (float)Mth.clamp(1.0 - local.distanceTo(StormElementalPose.CORE) / 0.4, 0.0, 1.0);
			}
			if (state.arc != null) {
				glow += state.arcAlpha * (float)(0.6 * Mth.clamp(1.0 - at.distanceTo(core) / GLOW_RANGE, 0.0, 1.0)
					+ Mth.clamp(1.0 - at.distanceTo(arcEnd) / GLOW_RANGE, 0.0, 1.0));
			}
			state.puffs.add(StormPuffs.quad(at, size, color, puff.shade(), glow, alpha, puff.variant(), HURT, tint));
		}
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		Vec3 eye = camera.pos.subtract(state.x, state.y, state.z);
		if (!state.puffs.isEmpty()) {
			StormPuffs.sortFarToNear(state.puffs, eye);
			StormPuffs.Quad[] quads = state.puffs.toArray(StormPuffs.Quad[]::new);
			collector.submitCustomGeometry(poseStack, StormPuffs.TYPE, (pose, consumer) -> StormPuffs.draw(pose, consumer, quads, camera.orientation));
		}
		if (state.glows || state.arc != null) {
			boolean glows = state.glows;
			// the core is pulled toward the camera, so it shines through the body from every side
			Vec3 toCamera = eye.subtract(state.core);
			double distance = toCamera.length();
			Vec3 core = distance > 0.4 ? state.core.add(toCamera.scale(0.3 / distance)) : state.core;
			float coreRadius = state.coreRadius, coreAlpha = state.coreAlpha, eyeAlpha = state.eyeAlpha, arcAlpha = state.arcAlpha;
			Vec3[] eyes = state.eyes;
			Vec3 eyeUp = state.eyeUp;
			List<Vec3> arc = state.arc;
			collector.submitCustomGeometry(poseStack, StormArcs.TYPE, (pose, consumer) -> {
				if (glows) {
					StormArcs.flash(consumer, pose, core, camera.orientation, coreRadius, coreAlpha);
					StormArcs.slit(consumer, pose, eyes[0], eyes[1], eyeUp, 0.03F, 0.08F, eyeAlpha);
					StormArcs.slit(consumer, pose, eyes[2], eyes[3], eyeUp, 0.03F, 0.08F, eyeAlpha);
				}
				if (arc != null) {
					StormArcs.strip(consumer, pose, eye, arc, 0.03F * 1.1F, 0.15F * 1.1F, arcAlpha);
				}
			});
		}
		super.submit(state, poseStack, collector, camera);
	}

	private List<Puff> layoutFor(int id) {
		List<Puff> layout = this.layouts.get(id);
		if (layout == null) {
			if (this.layouts.size() > 64) {
				this.layouts.clear();
			}
			layout = build(id);
			this.layouts.put(id, layout);
		}
		return layout;
	}

	/** One elemental's puffs: the same all its life, and a little different from every other's. */
	private static List<Puff> build(int seed) {
		RandomSource r = RandomSource.create(seed * 7919L + 4242L);
		List<Puff> puffs = new ArrayList<>();
		// the chest: shoulders and a ball of puffs, dark and dense
		for (int side = -1; side <= 1; side += 2) {
			puffs.add(puff(r, Part.TORSO, new Vec3(side * 0.30, 1.30, 0.0), 0.0, 0.22F, -0.05F, 0.96F, false));
		}
		// a neck, so the head doesn't float
		puffs.add(puff(r, Part.TORSO, new Vec3(0.0, 1.38, 0.0), 0.0, 0.16F, -0.06F, 0.96F, false));
		for (int i = 0; i < 14; i++) {
			puffs.add(puff(r, Part.TORSO, inEllipsoid(r, new Vec3(0.0, 1.12, 0.0), 0.28, 0.22, 0.16), 0.0, 0.20F + r.nextFloat() * 0.06F,
				-0.05F + r.nextFloat() * 0.03F, 0.95F, i >= 8));
		}
		// the head: small, dense, darkest
		for (int i = 0; i < 7; i++) {
			puffs.add(puff(r, Part.HEAD, inEllipsoid(r, StormElementalPose.HEAD_CENTER, 0.11, 0.10, 0.10), 0.0, 0.15F + r.nextFloat() * 0.04F,
				-0.07F, 0.97F, i >= 5));
		}
		// the arms: chains thinning to the hands
		for (Part arm : new Part[] {Part.ARM_LEFT, Part.ARM_RIGHT}) {
			for (int i = 0; i < 7; i++) {
				double t = i / 6.0;
				puffs.add(puff(r, arm, jitter(r), t, Mth.lerp((float)t, 0.18F, 0.11F), -0.03F, Mth.lerp((float)t, 0.94F, 0.78F), i % 2 == 1));
			}
		}
		// the funnel: a spiral down to a tip, lighter and thinner toward the bottom
		for (int i = 0; i < 18; i++) {
			double t = i / 17.0;
			puffs.add(puff(r, Part.VORTEX, jitter(r), t, Mth.lerp((float)t, 0.22F, 0.08F), Mth.lerp((float)t, -0.03F, 0.03F),
				Mth.lerp((float)t, 0.92F, 0.6F), i % 2 == 1));
		}
		return puffs;
	}

	private static Vec3 jitter(RandomSource r) {
		return new Vec3((r.nextDouble() - 0.5) * 0.03, (r.nextDouble() - 0.5) * 0.03, (r.nextDouble() - 0.5) * 0.03);
	}

	private static Puff puff(RandomSource r, Part part, Vec3 local, double t, float size, float shade, float alpha, boolean detail) {
		Vec3 dir = new Vec3(r.nextDouble() - 0.5, r.nextDouble() * 0.6 - 0.2, r.nextDouble() - 0.5).normalize();
		return new Puff(part, local, t, size, shade, alpha, r.nextFloat() * 6.28F, r.nextFloat() * 0.35F, r.nextInt(StormPuffs.VARIANTS), dir, detail);
	}

	private static Vec3 inEllipsoid(RandomSource r, Vec3 center, double rx, double ry, double rz) {
		double u = r.nextDouble() * 2.0 - 1.0, phi = r.nextDouble() * Math.PI * 2.0, rad = Math.cbrt(0.35 + 0.65 * r.nextDouble());
		double s = Math.sqrt(1.0 - u * u);
		return center.add(Math.cos(phi) * s * rad * rx, u * rad * ry, Math.sin(phi) * s * rad * rz);
	}
}
