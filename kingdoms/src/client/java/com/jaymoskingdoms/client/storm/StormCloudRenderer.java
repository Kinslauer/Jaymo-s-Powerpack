package com.jaymoskingdoms.client.storm;

import com.jaymoskingdoms.storm.StormCloudEntity;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Thunderstorm's dark cloud ({@link StormCloudEntity}): a few dozen soft puffs ({@link StormPuffs}) in a flat dome over
 * its ground point, turning slowly, gathering as it forms and fading as it goes, with short arcs flickering inside it that
 * light the puffs round them. Its size and height are the cloud's own ({@link StormCloudEntity#radius},
 * {@link StormCloudEntity#cloudBase}), so it sits lower under a roof. Ported from Stormcaller's StormCloudRenderer and
 * StormCloudFx (MIT, Drehverschluss); its bolts to the ground are the cloud's own (server side), not drawn here.
 */
public final class StormCloudRenderer extends EntityRenderer<StormCloudEntity, StormCloudRenderer.State> {
	private static final int APPEAR_TICKS = 14, FADE_TICKS = 10;
	/** The whole cloud's slow turn (radians a tick). */
	private static final float SPIN = 0.0025F;
	/** An arc inside the cloud: how many ticks each may last, its chance in each such window (a radius-4 cloud), how far it lights the puffs. */
	private static final int ARC_WINDOW = 3;
	private static final float ARC_CHANCE = 0.5F, GLOW_RANGE = 3.2F;
	/** Further than this (blocks) no arcs are drawn in it. */
	private static final double ARC_DISTANCE = 128.0;

	/** One puff round the ground point: its angle and distance, its height over the base, half size, shade, alpha, phase, shape. */
	private record Puff(double angle, double distance, double y, float size, float shade, float alpha, float phase, int variant) {
	}

	private record Layout(float radius, List<Puff> puffs) {
	}

	public static final class State extends EntityRenderState {
		final List<StormPuffs.Quad> puffs = new ArrayList<>();
		/** This tick's arc inside the cloud (from the entity), or null; and how bright it still is. */
		List<Vec3> arc;
		float arcAlpha;
	}

	private final Map<Integer, Layout> layouts = new HashMap<>();

	StormCloudRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.0F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(StormCloudEntity cloud, State state, float partialTicks) {
		super.extractRenderState(cloud, state, partialTicks);
		state.puffs.clear();
		state.arc = null;
		float radius = cloud.radius();
		if (radius <= 0.1F) {
			return;
		}
		float age = cloud.tickCount + partialTicks;
		float appear = StormPuffs.smooth(age / APPEAR_TICKS);
		float fade = cloud.clientDespawnStart < 0 ? 1.0F
			: Mth.clamp(1.0F - (cloud.tickCount - cloud.clientDespawnStart + partialTicks) / FADE_TICKS, 0.0F, 1.0F);
		if (fade <= 0.0F) {
			return;
		}
		double base = cloud.cloudBase();
		// an arc inside it now and then, the same through its few ticks, more often in a bigger cloud
		Vec3 glowAt = null;
		if (state.distanceToCameraSq < ARC_DISTANCE * ARC_DISTANCE) {
			int window = cloud.tickCount / ARC_WINDOW;
			RandomSource random = RandomSource.create(cloud.getId() * 6151L + window);
			float rate = Math.max(0.5F, radius * radius / 16.0F) * (cloud.isDespawning() ? 0.4F : 1.0F);
			if (random.nextFloat() < ARC_CHANCE * Math.min(1.5F, rate)) {
				Vec3 a = pointInCloud(random, radius * 0.85, base);
				double angle = random.nextDouble() * Math.PI * 2.0, length = 1.2 + random.nextDouble() * 1.8;
				Vec3 b = a.add(Math.cos(angle) * length, (random.nextDouble() - 0.5) * 0.6, Math.sin(angle) * length);
				// a new zigzag each tick
				state.arc = StormArcs.jagged(a, b, 0.18F, 0.5F, 0.25F, 10, RandomSource.create(cloud.getId() * 31L + cloud.tickCount));
				state.arcAlpha = (1.0F - ((cloud.tickCount % ARC_WINDOW) + partialTicks) / (ARC_WINDOW + 1.0F)) * fade;
				glowAt = a;
			}
		}
		Layout layout = layoutFor(cloud.getId(), radius);
		float[] color = StormPuffs.baseColor(cloud.level());
		float spin = age * SPIN;
		for (Puff puff : layout.puffs()) {
			double angle = puff.angle() + spin;
			Vec3 at = new Vec3(Math.cos(angle) * puff.distance(), base + puff.y() + Math.sin(age * 0.05F + puff.phase()) * 0.07,
				Math.sin(angle) * puff.distance());
			float glow = glowAt == null ? 0.0F : state.arcAlpha * (float)Mth.clamp(1.0 - at.distanceTo(glowAt) / GLOW_RANGE, 0.0, 1.0);
			state.puffs.add(StormPuffs.quad(at, puff.size() * (0.35F + 0.65F * appear), color, puff.shade(), glow,
				puff.alpha() * appear * fade, puff.variant(), null, 0.0F));
		}
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (!state.puffs.isEmpty()) {
			Vec3 eye = camera.pos.subtract(state.x, state.y, state.z);
			StormPuffs.sortFarToNear(state.puffs, eye);
			StormPuffs.Quad[] quads = state.puffs.toArray(StormPuffs.Quad[]::new);
			collector.submitCustomGeometry(poseStack, StormPuffs.TYPE, (pose, consumer) -> StormPuffs.draw(pose, consumer, quads, camera.orientation));
			List<Vec3> arc = state.arc;
			if (arc != null) {
				float alpha = state.arcAlpha;
				collector.submitCustomGeometry(poseStack, StormArcs.TYPE, (pose, consumer) -> StormArcs.strip(consumer, pose, eye, arc, 0.04F, 0.2F, alpha));
			}
		}
		super.submit(state, poseStack, collector, camera);
	}

	/** It floats above its box: drawn while only the cloud is in view. */
	@Override
	protected AABB getBoundingBoxForCulling(StormCloudEntity cloud, float partialTicks) {
		return cloud.cullingBox();
	}

	private static Vec3 pointInCloud(RandomSource random, double radius, double base) {
		double angle = random.nextDouble() * Math.PI * 2.0, distance = Math.sqrt(random.nextDouble()) * radius;
		double y = base + 0.2 + random.nextDouble() * (StormCloudEntity.THICKNESS * 0.6);
		return new Vec3(Math.cos(angle) * distance, y, Math.sin(angle) * distance);
	}

	/** A cloud's puffs: the same for it all its life, built again when its radius changes. */
	private Layout layoutFor(int id, float radius) {
		Layout layout = this.layouts.get(id);
		if (layout != null && Math.abs(layout.radius() - radius) < 0.05F) {
			return layout;
		}
		if (this.layouts.size() > 64) {
			this.layouts.clear();
		}
		layout = new Layout(radius, build(id, radius));
		this.layouts.put(id, layout);
		return layout;
	}

	private static List<Puff> build(int seed, float radius) {
		RandomSource random = RandomSource.create(seed * 7919L + 17);
		List<Puff> puffs = new ArrayList<>();
		float scale = Mth.clamp(radius / 4.0F, 0.8F, 1.3F);
		int n = Mth.clamp(Math.round(1.4F * radius * radius), 10, 140);
		// the main layer: spread evenly (a sunflower spiral), domed a little to the middle
		for (int i = 0; i < n; i++) {
			double distance = radius * 0.9 * Math.sqrt((i + 0.5) / n);
			double y = 0.1 + random.nextDouble() * 0.35 + (1.0 - distance / radius) * 0.35;
			puffs.add(new Puff(i * 2.39996 + random.nextDouble() * 0.4, distance, y, (1.15F + random.nextFloat() * 0.5F) * scale,
				random.nextFloat() * 0.06F - 0.03F, 0.9F, random.nextFloat() * 6.28F, random.nextInt(StormPuffs.VARIANTS)));
		}
		// the top: fewer, smaller, a little lighter
		for (int i = 0; i < n / 2; i++) {
			double distance = radius * 0.7 * Math.sqrt(random.nextDouble());
			double y = 0.6 + random.nextDouble() * 0.45 + (1.0 - distance / radius) * 0.3;
			puffs.add(new Puff(random.nextDouble() * Math.PI * 2.0, distance, y, (0.9F + random.nextFloat() * 0.4F) * scale, 0.05F, 0.85F,
				random.nextFloat() * 6.28F, random.nextInt(StormPuffs.VARIANTS)));
		}
		// a ragged dark underside
		for (int i = 0; i < Math.max(4, n / 3); i++) {
			double distance = radius * 0.95 * Math.sqrt(random.nextDouble());
			puffs.add(new Puff(random.nextDouble() * Math.PI * 2.0, distance, -0.15 - random.nextDouble() * 0.15,
				(0.85F + random.nextFloat() * 0.35F) * scale, -0.07F, 0.8F, random.nextFloat() * 6.28F, random.nextInt(StormPuffs.VARIANTS)));
		}
		return puffs;
	}
}
