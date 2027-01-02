package com.jaymoskingdoms.client.dragons;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.AnimationProcessor;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationPoint;
import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.cache.animation.Animation;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.dragons.WindDragon;
import com.mojang.blaze3d.platform.NativeImage;
import it.unimi.dsi.fastutil.objects.Reference2DoubleOpenHashMap;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Keeps a GeckoLib dragon's feet on the ground it's really on, and its tail, neck and wings out of it. Each dragon drawn has
 * its own {@link Gait}; each model has one {@link Grounding}, measured the first time it's drawn. The renderers call
 * {@link #extract} from {@code addRenderData} and {@link #apply} last of all from {@code adjustModelBonesForRender}.
 * Nothing here reaches the server: where the dragon is, its hitbox and its riders' seats are left alone.
 */
final class DragonFeet<T extends WindDragon & GeoEntity> {
	/**
	 * What's drawn this frame: the model's measure, its feet, how far a move has them, the ground about it, how much it's on
	 * the ground, and the animation it's walking in (null while it isn't) with how far through it its feet are (0 to 1).
	 */
	record Now(Grounding body, Gait gait, float acting, float[] low, float amount, @Nullable Animation going, float through) {
	}

	private static final class Kept {
		Gait gait;
		final float[] low = new float[Grounding.SPOTS], seen = new float[Grounding.SPOTS];
		float acting;
		double time = Double.NaN;
		int looked = -1;
	}

	/** Further off than this (blocks) it's drawn as its animation has it. */
	static final double FAR = 96.0;
	/** Ticks a move takes its feet over in, and gives them back in. */
	static final float TAKE = 6.0F, GIVE = 7.0F;
	/** How far up and down the ground is looked for, for a tail, a head or a wing (blocks). */
	static final double UP = 1.1, DOWN = 2.0;

	/** The animations it walks in, by the end of their names. */
	private static final Pattern WALKS = Pattern.compile("(.*\\.)?(walk|run|prowl)2?");
	/** How many poses of one are looked at to see how it steps. */
	private static final int ROUND = 24;

	static final DataTicket<Now> NOW = DataTicket.create("jaymoskingdoms_dragon_feet", Now.class);

	private final GeoEntityRenderer<T, LivingEntityRenderState> renderer;
	private final Map<WindDragon, Kept> kept = new WeakHashMap<>();
	/** Measured bodies, by the animation they stand in; dropped when the models are loaded again. */
	private final Map<BakedGeoModel, Map<String, Optional<Grounding>>> bodies = new WeakHashMap<>();

	DragonFeet(GeoEntityRenderer<T, LivingEntityRenderState> renderer) {
		this.renderer = renderer;
	}

	/**
	 * From {@code addRenderData}, after all else it puts there. {@code model}: its model's name ({@link Grounding#plan});
	 * {@code standing}: the animation it stands in; {@code scale}: how big it's drawn before its own scale;
	 * {@code shifting}: it's getting up or down by an animation of its own.
	 */
	void extract(T dragon, LivingEntityRenderState state, float partialTick, String model, String standing, float scale, boolean shifting) {
		float fly = Mth.lerp(partialTick, dragon.flyAnimO, dragon.flyAnim), swim = Mth.lerp(partialTick, dragon.swimAnimO, dragon.swimAnim);
		float amount = (1.0F - fly) * (1.0F - swim) * (1.0F - Mth.clamp((dragon.deathTime + (dragon.deathTime > 0 ? partialTick : 0.0F)) / 12.0F, 0.0F, 1.0F));
		if (amount <= 0.0F || state.distanceToCameraSq > FAR * FAR || state.isInvisible) {
			this.kept.remove(dragon);
			return;
		}
		Grounding body = body(dragon, state, model, standing);
		if (body == null) {
			return;
		}
		Kept mine = this.kept.computeIfAbsent(dragon, d -> new Kept());
		if (mine.gait == null || mine.gait.legs != body.homes.length) {
			mine.gait = new Gait(body.homes.length);
		}
		float s = scale * state.scale;
		double now = dragon.tickCount + partialTick, dt = now - mine.time;
		boolean fresh = !(dt >= 0.0 && dt < Gait.LOST);
		mine.time = now;
		Animation plays = null;
		boolean moved = false;
		AnimationController<?> move = null;
		for (AnimationController<?> controller : dragon.getAnimatableInstanceCache().getManagerForId(dragon.getId()).getAnimationControllers().values()) {
			AnimationPoint point = controller.getCurrentAnimationPoint();
			if (point == null || !controller.isAnimatingBones()) {
				continue;
			}
			if (controller.getName().equals("move")) {
				move = controller;
				plays = point.animation();
			} else {
				// (a tail sweep or a claw comes with no action of ours, and may swing the whole body round)
				moved |= controller.getPlayState() != PlayState.STOP && body.steps(point.animation());
			}
		}
		Gait.Way way = plays == null ? null : body.ways.computeIfAbsent(plays, a -> Optional.ofNullable(WALKS.matcher(a.name()).matches() ? round(body, state, a) : null)).orElse(null);
		// (a stretch it plays as it walks leaves its feet to its walk)
		boolean busy = shifting || moved && way == null || dragon.actionSeen != 0 || dragon.landAnim > 0.0F || dragon.sitAnim > 0.0F || dragon.crashAnim > 0.0F;
		mine.acting = fresh ? busy ? 1.0F : 0.0F : Mth.approach(mine.acting, busy ? 1.0F : 0.0F, (float) dt / (busy ? TAKE : GIVE));
		Level level = dragon.level();
		mine.gait.update(now, state.x, state.y, state.z, state.bodyRot, s, body.homes, way, fly < 0.5F && swim < 0.5F, dragon.isVehicle(),
			(x, y, z, wide) -> top(level, dragon, x, y, z, wide, UP, DOWN));
		about(dragon, state, body, mine, s, fresh, fresh ? 0.0F : (float) dt, level);
		if (way != null) {
			// its animation's own clock (and so the sounds in it) keeps about in step with its feet
			float ahead = mine.gait.through(way) - (float) (move.getCurrentAnimationTime() / plays.length());
			move.setAnimationSpeed(Mth.clamp(plays.length() * 20.0 * mine.gait.pace() / way.rounds() * (1.0F + 0.5F * Mth.sin(ahead * Mth.TWO_PI)), 0.2, 3.0));
		}
		state.addGeckolibData(NOW, new Now(body, mine.gait, mine.acting, mine.low, amount, way == null ? null : plays, way == null ? 0.0F : mine.gait.through(way)));
	}

	/** How an animation steps, from a round of its poses. */
	private static Gait.@Nullable Way round(Grounding body, LivingEntityRenderState state, Animation walk) {
		List<BoneSnapshot> made = new ArrayList<>();
		try {
			return body.way(ROUND, i -> {
				made.forEach(BoneSnapshot::cleanup);
				made.clear();
				BoneSnapshots snapshots = BoneSnapshots.createForModel(body.model, made);
				AnimationProcessor.createBoneSnapshots(PoseCarry.at(walk, walk.length() * i / ROUND, state, new Reference2DoubleOpenHashMap<>()), snapshots);
				return snapshots;
			});
		} finally {
			made.forEach(BoneSnapshot::cleanup);
		}
	}

	/** Lays the body on the ground, over all that's been done to its bones this frame. */
	static void apply(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
		Now now = info.getGeckolibData(NOW);
		if (now != null && now.body.of(info.model())) {
			now.body.pose(snapshots, now.gait, now.acting, now.low, now.amount);
		}
	}

	/** The ground round it, one spot looked up each tick, and eased to. */
	private void about(T dragon, LivingEntityRenderState state, Grounding body, Kept mine, float scale, boolean fresh, float dt, Level level) {
		if (fresh || mine.looked != dragon.tickCount) {
			mine.looked = dragon.tickCount;
			float angle = (180.0F - state.bodyRot) * Mth.DEG_TO_RAD, cos = Mth.cos(angle), sin = Mth.sin(angle);
			for (int i = 0; i < Grounding.SPOTS; i++) {
				if (fresh || i == dragon.tickCount % Grounding.SPOTS) {
					float x = body.spots[i].x * scale, z = body.spots[i].z * scale;
					double top = top(level, dragon, state.x + x * cos + z * sin, state.y, state.z - x * sin + z * cos, 0.2F, UP, DOWN);
					mine.seen[i] = Double.isNaN(top) ? (float) -DOWN : (float) (top - state.y);
				}
			}
		}
		float ease = fresh ? 1.0F : 1.0F - (float) Math.exp(-dt / 3.0);
		for (int i = 0; i < Grounding.SPOTS; i++) {
			mine.low[i] += (mine.seen[i] / scale - mine.low[i]) * ease;
		}
	}

	/** The highest block top under a square {@code wide} out from a spot that isn't a wall beside it, or NaN. */
	static double top(Level level, WindDragon dragon, double x, double y, double z, float wide, double up, double down) {
		double high = Double.NaN;
		AABB box = new AABB(x - wide, y - down, z - wide, x + wide, y + up, z + wide);
		for (VoxelShape shape : level.getBlockCollisions(dragon, box)) {
			for (AABB part : shape.toAabbs()) {
				if (part.intersects(box) && !(part.maxY <= high)) {
					high = part.maxY;
				}
			}
		}
		return high > y + up ? Double.NaN : high;
	}

	private @Nullable Grounding body(T dragon, LivingEntityRenderState state, String name, String standing) {
		BakedGeoModel model = this.renderer.getGeoModel().getBakedModel(this.renderer.getGeoModel().getModelResource(state));
		Map<String, Optional<Grounding>> known = this.bodies.computeIfAbsent(model, m -> new HashMap<>());
		Optional<Grounding> body = known.get(standing);
		if (body == null) {
			body = Optional.ofNullable(measure(dragon, state, model, name, standing));
			known.put(standing, body);
		}
		return body.orElse(null);
	}

	private @Nullable Grounding measure(T dragon, LivingEntityRenderState state, BakedGeoModel model, String name, String standing) {
		Grounding.Plan plan = Grounding.plan(name);
		if (plan == null || !plan.fits(model)) {
			return null;
		}
		List<BoneSnapshot> made = new ArrayList<>();
		BoneSnapshots snapshots = BoneSnapshots.createForModel(model, made);
		try (NativeImage skin = read(this.renderer.getTextureLocation(state))) {
			Animation idle = this.renderer.getGeoModel().getBakedAnimation(dragon, standing);
			AnimationProcessor.createBoneSnapshots(PoseCarry.at(idle, 0.0, state, new Reference2DoubleOpenHashMap<>()), snapshots);
			return new Grounding(model, plan, snapshots, skin == null ? (u, v) -> true : (u, v) -> {
				int x = Math.floorMod(Mth.floor(u * skin.getWidth()), skin.getWidth()), y = Math.floorMod(Mth.floor(v * skin.getHeight()), skin.getHeight());
				return skin.getPixel(x, y) >>> 24 > 25;
			});
		} catch (RuntimeException e) {
			// a model or an animation from a resource pack that isn't built as ours: drawn as it's animated
			return null;
		} finally {
			made.forEach(BoneSnapshot::cleanup);
		}
	}

	private static @Nullable NativeImage read(Identifier texture) {
		Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(texture);
		if (resource.isEmpty()) {
			return null;
		}
		try (InputStream in = resource.get().open()) {
			return NativeImage.read(in);
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}
}
