package com.jaymoskitchen.client.footing;

import com.geckolib.animation.state.ControllerState;
import com.geckolib.cache.animation.Animation;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.constant.DataTickets;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskitchen.client.mixin.GeoEntityRendererAccessor;
import com.jaymoskitchen.client.ragdoll.BalanceDraw;
import com.jaymoskitchen.client.ragdoll.LimpMobs;
import com.jaymoskitchen.client.ragdoll.RagdollPose;
import com.jaymoskitchen.client.ragdoll.RisePose;
import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * How the pack's GeckoLib mobs are drawn from one animation to the next and over the ground: a pose carries over into the next
 * animation ({@link GeoEase}), a walk is played at the pace the mob goes ({@link GeoPace}), and its feet stay where they're
 * set down ({@link GeoSteps}). Drawing only: where a mob is, what it does and when, and what its blows reach are left alone.
 * Dragons and the actors of a scene move their own way and are passed over, as is a body that's limp, getting up or catching
 * its balance. {@link GeoFootingSetting} turns it off.
 */
public final class GeoFooting {
	/** What's known of a model. */
	private static final class Body {
		final BakedGeoModel model;
		final @Nullable GeoLegs legs;
		final GeoBone[] bones;
		final Map<Animation, Optional<GeoPace>> paces = new IdentityHashMap<>();

		Body(BakedGeoModel model) {
			this.model = model;
			this.legs = GeoLegs.of(model);
			List<GeoBone> all = new ArrayList<>();
			for (GeoBone bone : model.topLevelBones()) {
				gather(bone, all);
			}
			this.bones = all.toArray(new GeoBone[0]);
		}

		private static void gather(GeoBone bone, List<GeoBone> all) {
			all.add(bone);
			for (GeoBone child : bone.children()) {
				gather(child, all);
			}
		}
	}

	/** One mob as it's drawn: made when it's first seen, and its own bone updater, so a frame makes nothing new. */
	private static final class Kept<R extends GeoRenderState> implements RenderPassInfo.BoneUpdater<R> {
		final Body body;
		final GeoEase ease;
		final @Nullable GeoSteps steps;
		ControllerState[] states = NONE;
		float scale = 1.0F, rate = 1.0F, pace, half, back, yaw, passed;
		double now;
		boolean near, standing, walks;

		Kept(Body body) {
			this.body = body;
			this.ease = new GeoEase(body.bones);
			this.steps = body.legs == null ? null : new GeoSteps(body.legs.legs.length);
		}

		@Override
		public void run(RenderPassInfo<R> info, BoneSnapshots bones) {
			this.ease.update(this.states, bones, this.now);
			if (this.steps != null && !this.steps.rests(this.walks && this.pace > 0.0F)) {
				this.steps.update(this.body.legs, bones, this.passed, this.yaw, this.scale, this.pace, this.half, this.back, this.walks);
			}
			// (drawn again in the same frame it stays so)
			this.passed = 0.0F;
		}
	}

	/** Further off than FAR (blocks) a mob is drawn as its animation has it, and past NEAR only its pace is set; a big one's is further by its scale. */
	private static final double FAR = 64.0, NEAR = 32.0;
	private static final ControllerState[] NONE = new ControllerState[0];

	private static final RenderStateDataKey<Kept<?>> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:geo_footing");
	private static final RenderStateDataKey<Boolean> BLENDS = RenderStateDataKey.create(() -> "jaymoskitchen:geo_blends");
	private static final Map<Entity, Kept<?>> KEPT = new WeakHashMap<>();
	/** (softly, since each holds its own model: one from before the resources were loaded again can go) */
	private static final Map<BakedGeoModel, SoftReference<Body>> BODIES = new WeakHashMap<>();
	/** Mobs that are left alone, by the names of their classes: this mod doesn't know them. */
	private static final ClassValue<Boolean> OWN_WAY = new ClassValue<>() {
		@Override
		protected Boolean computeValue(Class<?> type) {
			for (Class<?> over = type; over != null; over = over.getSuperclass()) {
				if (over.getName().equals("com.jaymoskingdoms.dragons.WindDragon") || over.getName().equals("com.jaymoskingdoms.films.FilmActor")) {
					return true;
				}
			}
			return false;
		}
	};

	private GeoFooting() {
	}

	/** Once a mob's render state is filled in, its animations' included. */
	public static void extract(GeoEntityRenderer<?, ?> renderer, Entity entity, EntityRenderState state) {
		if (!(entity instanceof LivingEntity body) || !(state instanceof LivingEntityRenderState living) || !((Object) state instanceof GeoRenderState geo)) {
			return;
		}
		living.setData(KEY, null);
		boolean mine = GeoFootingSetting.on() && !OWN_WAY.get(entity.getClass());
		living.setData(BLENDS, mine ? Boolean.TRUE : null);
		double big = Math.max(1.0, ((GeoEntityRendererAccessor) renderer).jaymoskitchen$scaleHeight() * living.scale);
		if (!mine || body.isDeadOrDying() || state.isInvisible || state.distanceToCameraSq > FAR * FAR * big * big
			|| state.getData(LimpMobs.PLACE) != null || state.getData(RagdollPose.KEY) != null || state.getData(RisePose.KEY) != null || state.getData(BalanceDraw.KEY) != null) {
			KEPT.remove(entity);
			return;
		}
		BakedGeoModel model = model(renderer, geo);
		Kept<?> kept = KEPT.get(entity);
		if (kept == null || kept.body.model != model) {
			SoftReference<Body> had = BODIES.get(model);
			Body known = had == null ? null : had.get();
			if (known == null) {
				known = new Body(model);
				BODIES.put(model, new SoftReference<>(known));
			}
			KEPT.put(entity, kept = new Kept<>(known));
		}
		kept.near = state.distanceToCameraSq < NEAR * NEAR * big * big;
		kept.scale = ((GeoEntityRendererAccessor) renderer).jaymoskitchen$scaleHeight() * living.scale;
		kept.standing = entity.onGround() && !entity.isInWater() && !entity.isPassenger();
		kept.now = state.ageInTicks;
		kept.yaw = living.bodyRot;
		ControllerState[] states = geo.getOrDefaultGeckolibData(DataTickets.ANIMATION_CONTROLLER_STATES, NONE);
		kept.states = states;
		kept.pace = 0.0F;
		if (kept.steps != null) {
			float passed = kept.steps.follow(state.ageInTicks, state.x, state.y, state.z, entity.getX() - entity.xo, entity.getZ() - entity.zo);
			// (what went by since its bones were last set)
			kept.passed = passed < 0.0F || kept.passed < 0.0F || !kept.near ? -1.0F : kept.passed + passed;
			for (ControllerState playing : states) {
				GeoPace pace = pace(kept.body, playing.animationPoint().animation(), geo);
				if (pace != null) {
					kept.pace = pace.pace() * kept.scale * kept.rate;
					kept.half = pace.half() / kept.rate;
					kept.back = pace.back() / kept.rate;
				}
			}
			kept.walks = kept.near && kept.standing && kept.rate > 0.0F;
		}
		if (kept.near) {
			living.setData(KEY, kept);
		}
	}

	/** Has the bones set to it once the animation has set them. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void apply(RenderPassInfo<?> info) {
		Kept<?> kept = (Object) info.renderState() instanceof EntityRenderState state ? state.getData(KEY) : null;
		if (kept != null && kept.body.model == info.model()) {
			((RenderPassInfo) info).addBoneUpdater(kept);
		}
	}

	/** How fast to play {@code animation} on this body when its own controller would at {@code speed}: a walk at the pace it goes. */
	public static double rate(Object animatable, Animation animation, double speed) {
		Kept<?> kept = animatable instanceof LivingEntity entity ? KEPT.get(entity) : null;
		Optional<GeoPace> pace = kept == null || kept.steps == null ? null : kept.body.paces.get(animation);
		if (pace == null || pace.isEmpty()) {
			return speed;
		}
		// (one that sets its own speed keeps it)
		kept.rate = speed != 1.0 || !kept.standing || !kept.steps.started() ? (float) speed : pace.get().rate(kept.steps.speed(), kept.scale);
		return kept.rate;
	}

	/** Whether the body drawn with this state has its animations blended into each other. */
	public static boolean blends(Object state) {
		return state instanceof EntityRenderState drawn && drawn.getData(BLENDS) != null;
	}

	private static @Nullable GeoPace pace(Body body, Animation animation, GeoRenderState state) {
		Optional<GeoPace> pace = body.paces.get(animation);
		if (pace == null) {
			body.paces.put(animation, pace = Optional.ofNullable(GeoPace.of(body.legs, body.model, animation, state)));
		}
		return pace.orElse(null);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static BakedGeoModel model(GeoEntityRenderer renderer, GeoRenderState state) {
		return renderer.getGeoModel().getBakedModel(renderer.getGeoModel().getModelResource(state));
	}
}
