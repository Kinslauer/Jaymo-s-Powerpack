package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.archery.LegShots;
import com.jaymoskitchen.client.gore.blood.Heartbeat;
import com.jaymoskitchen.ragdoll.GetUp;
import com.jaymoskitchen.ragdoll.LevelRagdollWorld;
import com.jaymoskitchen.ragdoll.LivingRagdolls;
import com.jaymoskitchen.ragdoll.MeasuredRig;
import com.jaymoskitchen.ragdoll.MobRagdolls;
import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.jaymoskitchen.ragdoll.RagdollShapes;
import com.jaymoskitchen.ragdoll.balance.BalanceBody;
import com.jaymoskitchen.ragdoll.balance.BeastBody;
import com.jaymoskitchen.ragdoll.balance.BeastBuild;
import com.jaymoskitchen.ragdoll.balance.RagdollGround;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.QuadrupedModel;
import net.minecraft.client.model.animal.wolf.WolfModel;
import net.minecraft.client.model.monster.creeper.CreeperModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The bodies on four legs catching their balance on this client: what {@link BalanceClient} is for people, with one
 * {@link BeastBody} each, drawn by {@link BeastDraw}. Only the drawing: nothing here moves the entity or is told to the
 * server, which alone says who falls. A body nobody has measured ({@link MeasuredRig}) is left as the game draws it, as its
 * legs aren't known; so is one being ridden, sitting, rearing or lying down.
 */
final class BeastClient {
	/** Most bodies at once, and with the lighter graphics. */
	private static final int MOST = 8, MOST_THIN = 3;
	/** How far from the view (blocks) one is worked out. */
	private static final double NEAR = 32.0;
	/** How much of the pose comes in, and goes out, a tick; and how fast it comes back after another pose had the body. */
	private static final float IN = 0.5F, OUT = 1.0F / 6.0F, BACK = 0.34F;
	/** The word of a shove comes ahead of the shove itself as it's seen (ticks); and the longest it goes on after its reel. */
	private static final int AHEAD = 10, LATEST = 80;
	/** A horse no further up than this was standing when it was struck. */
	private static final float DOWN = 0.1F;
	/** Moved further than this in a tick (blocks), it was put there. */
	private static final double PUT = 3.0;
	/** How badly a leg is hurt, as far as a client is told: only that it's under half. The other of the two is stood on, but shorter. */
	private static final float HURT = 0.5F, OTHER = 0.3F;

	/** How far round its head goes from the way the trunk is drawn, and how far in a tick (degrees). */
	private static final float NECK = 75.0F, NECK_TURNS = 20.0F;

	/** A body gone limp is waited for this long (ticks): the word of it and its ragdoll's first points may come apart. */
	private static final int LEFT_TICKS = 5;

	private static final Int2ObjectMap<Track> TRACKS = new Int2ObjectOpenHashMap<>();
	/** The bodies that went limp while they were catching their balance: their ragdolls take over from them ({@link #leaving}). */
	private static final Int2ObjectMap<Track> LEFT = new Int2ObjectOpenHashMap<>();
	/** The bodies drawn since the last tick with a hurt leg. */
	private static final IntSet SEEN = new IntOpenHashSet();

	private static final boolean POWERS = FabricLoader.getInstance().isModLoaded("jaymospowers");
	private static final boolean EMF = FabricLoader.getInstance().isModLoaded("entity_model_features");
	private static final @Nullable MethodHandle HURT_PARTS = hurtParts();
	private static final int FRONT = bit("FRONT_LEGS"), HIND = bit("HIND_LEGS");

	private BeastClient() {
	}

	private static @Nullable MethodHandle hurtParts() {
		if (!POWERS) {
			return null;
		}
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.MobHurtStances"), "hurt",
				MethodType.methodType(int.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	/** The bit of Powers' mask for one of its body parts. */
	private static int bit(String name) {
		if (HURT_PARTS == null) {
			return 0;
		}
		try {
			for (Object part : Class.forName("com.jaymospowers.core.wounds.BodyPart").getEnumConstants()) {
				if (((Enum<?>) part).name().equals(name)) {
					return 1 << ((Enum<?>) part).ordinal();
				}
			}
		} catch (ReflectiveOperationException | LinkageError e) {
			// (none)
		}
		return 0;
	}

	/** Which of its pairs of legs are hurt: {@link #FRONT}, {@link #HIND}. */
	private static int hurt(LivingEntity body) {
		if (HURT_PARTS == null || LegShots.crawlAmount(body, 1.0F) > 0.0F) {
			return 0;
		}
		try {
			return (int) HURT_PARTS.invokeExact(body) & (FRONT | HIND);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** One body keeping its balance. */
	static final class Track {
		final BeastBody body;
		final BeastBuild build;
		/** A model pixel as this body is drawn (blocks). */
		final double pixel;
		/** Nothing to draw it on: a model without four legs of its own. */
		boolean useless;
		/** What it's drawn from, the last few looks at it ({@link BalanceDraw#frame}). */
		BeastDraw.Frame[] frames;
		int framed;
		private final RagdollGround ground;
		private int tickCount, since = AHEAD, reel;
		private boolean catching, hurt, hid;
		/**
		 * The game has a horse rear when it's struck, half the way up in the first tick, and slide off on its hind hooves as it is
		 * knocked along: one that catches its balance isn't drawn rearing.
		 */
		boolean keepsDown;
		private double x, y, z;
		private float weight, weightO, gate = 1.0F, gateO = 1.0F;
		/** Which way its head is turned from the way the trunk is drawn (degrees). */
		private float neck, neckO;
		/** How fast the game would have it walking, without the start that it gives the walk of any body that's struck: its tail would fly round in one tick. */
		private float walk, walkO;
		/** That changes by no more than this in a tick, and the fastest that a body walks (one just struck says more). */
		private static final float WALKS = 0.15F, WALK = 1.0F;
		/** How far down the game has it looking (degrees). */
		private float nods;
		/** When its latest pose is the one to be drawn ({@link ClientRagdolls#clock}). */
		double until;
		final int id;
		final UUID who;
		/** How long ago it went limp (ticks). */
		private int left;

		Track(LivingEntity entity, BeastBuild build, int seed) {
			this.build = build;
			this.pixel = BalanceDraw.whole(entity, entity.getDimensions(Pose.STANDING).height());
			this.body = new BeastBody(build, seed);
			this.id = entity.getId();
			this.who = entity.getUUID();
			this.body.place(entity.getX(), entity.getY(), entity.getZ(), entity.yBodyRot);
			// who falls is the server's say
			this.body.mayFall(false);
			this.ground = new RagdollGround(new LevelRagdollWorld(entity.level(), entity));
			this.tickCount = entity.tickCount;
			this.neck = this.neckO = Mth.wrapDegrees(entity.yHeadRot - entity.yBodyRot);
			this.nods = entity.getXRot();
			float speed = entity.walkAnimation.speed();
			this.walk = this.walkO = speed > WALK ? 0.0F : speed;
			at(entity);
		}

		private void at(LivingEntity entity) {
			this.x = entity.getX();
			this.y = entity.getY();
			this.z = entity.getZ();
		}

		private void hurt(LivingEntity entity) {
			int parts = BeastClient.hurt(entity);
			// (which of the two isn't told: always the same one on the same body, for every viewer)
			boolean right = (entity.getId() & 1) == 0, front = (parts & FRONT) != 0, hind = (parts & HIND) != 0;
			// it can only carry one
			float f = front ? HURT : 0.0F, h = hind ? front ? OTHER : HURT : 0.0F;
			this.hurt = front || hind;
			this.body.hurt(right ? f : 0.0F, right ? 0.0F : f, right ? h : 0.0F, right ? 0.0F : h);
		}

		private void shoved(LivingEntity entity, double vx, double vy, double vz, double height, float strength, int ticks, int seed) {
			hurt(entity);
			if (this.weight <= 0.0F && this.weightO <= 0.0F && this.body.resting()) {
				float stride = BalanceClient.stride(entity);
				if (Math.abs(stride) < 0.05F || walksPlain(entity)) {
					// whole from the first frame on, and from where the game has its legs
					this.body.met(-stride, stride, stride, -stride);
					this.weight = this.weightO = 1.0F;
				}
			}
			// (where along its side it was struck isn't told: anywhere near the middle)
			this.body.shove(vx, vy, vz, height, ((seed >>> 8 & 255) / 255.0 - 0.5) * 0.8);
			if (ticks > 0) {
				this.body.stagger(vx, vz, strength, ticks);
			}
			this.reel = Math.max(this.reel - this.since, ticks);
			this.since = 0;
			this.catching = this.keepsDown = true;
		}

		private int unseen;
		private boolean asleep;

		/** As BalanceClient's. */
		void look(LivingEntity entity) {
			this.unseen = 0;
			if (this.asleep) {
				this.asleep = false;
				this.body.place(entity.getX(), entity.getY(), entity.getZ(), entity.yBodyRot);
			}
		}

		/** One tick along the way the game moved it. False once it's over. */
		private boolean tick(LivingEntity entity) {
			if (entity.tickCount == this.tickCount) {
				// the game is paused, or holds this body still
				return true;
			}
			this.tickCount = entity.tickCount;
			if (this.useless || entity.distanceToSqr(this.x, this.y, this.z) > PUT * PUT) {
				return false;
			}
			at(entity);
			this.nods = entity.getXRot();
			this.until = ClientRagdolls.clock() + 1.0;
			hurt(entity);
			if (BalanceClient.drew && ++this.unseen > BalanceClient.UNSEEN) {
				this.asleep = true;
				this.catching = this.keepsDown = false;
				return this.hurt;
			}
			this.walkO = this.walk;
			gait(entity);
			if (this.body.resting()) {
				this.ground.forget();
			}
			this.body.tickFollowed(this.ground, this.x, this.y, this.z, entity.yBodyRot);
			// (its legs go over to the game's walk while that goes on, so that is under way by then)
			this.walk += Mth.clamp((this.catching && !this.body.walksOn() ? 0.0F : Math.min(WALK, entity.walkAnimation.speed())) - this.walk, -WALKS, WALKS);
			float lag = (float) (this.body.yaw() - entity.yBodyRot);
			float looks = Mth.wrapDegrees(entity.yHeadRot - entity.yBodyRot), to = looks;
			if (Math.abs(Mth.wrapDegrees(lag)) > 0.1F) {
				to = Mth.clamp(Mth.wrapDegrees(looks - lag), -NECK, NECK);
			}
			this.neckO = this.neck;
			this.neck += Mth.clamp(to - this.neck, -NECK_TURNS, NECK_TURNS);
			this.since++;
			if (this.body.resting() && this.since > AHEAD || this.since > this.reel + LATEST) {
				this.catching = false;
			}
			// (it would go up all at once if this let go of it before the game does)
			this.keepsDown &= this.catching || reared(entity, 1.0F) > 0.0F;
			boolean over = !this.catching && !this.hurt && !this.keepsDown;
			this.weightO = this.weight;
			this.weight = Mth.clamp(this.weight + (over ? -OUT : IN), 0.0F, 1.0F);
			this.gateO = this.gate;
			this.gate = this.hid ? 0.0F : Math.min(1.0F, this.gate + BACK);
			this.hid = false;
			return !over || this.weight > 0.0F;
		}

		/** Tells the body how the game walks it, for each leg's last step to come down where that has the foot. */
		private void gait(LivingEntity entity) {
			BeastDraw.Pace pace = BeastDraw.pace(entity);
			if (pace.walks()) {
				this.body.gait(pace.gait);
				return;
			}
			this.body.gait(null);
			float speed = Math.min(WALK, entity.walkAnimation.speed()), shows = Math.min(speed, this.walk + STEP_TICKS * WALKS);
			float front = swings(entity, true), hind = swings(entity, false);
			this.body.gait(entity.walkAnimation.position() * ROUND, front != 0.0F ? speed * ROUND : 0.0F, front * shows, hind * shows);
		}

		/** How much of the pose shows this frame (0 to 1), when nothing else has the body. */
		float share(float partial) {
			return Mth.lerp(partial, this.weightO, this.weight) * Mth.lerp(partial, this.gateO, this.gate) * this.body.share(partial);
		}

		/** As {@link #share(float)}, for one of its legs. */
		float share(int leg, float partial) {
			return Mth.lerp(partial, this.weightO, this.weight) * Mth.lerp(partial, this.gateO, this.gate) * this.body.share(leg, partial);
		}

		/** How fast it's drawn walking this frame, where the pose leaves that to the game. */
		float walk(float partial) {
			return Mth.lerp(partial, this.walkO, this.walk);
		}

		/** Which way its head is turned from the way the trunk is drawn this frame (degrees). */
		float neck(float partial) {
			return Mth.lerp(partial, this.neckO, this.neck);
		}

		/** Its latest pose as a ragdoll of {@code rig}, for that to be drawn falling out of. */
		RagdollBody handover(RagdollRig rig) {
			return this.body.handover(rig, this.neck, this.nods);
		}

		/** What that ragdoll's points can't say of the pose, {@code share} of it showing. */
		BeastDraw.Leaves leaves(float share) {
			double[] folds = new double[4], turns = new double[24], joints = new double[12];
			this.body.rest(this.neck, this.nods, folds, turns, joints);
			return new BeastDraw.Leaves(this.build, (float) this.pixel, folds, turns, joints, share);
		}

		/** Nothing of it shows, this tick or the last. */
		boolean idle() {
			return this.weight <= 0.0F && this.weightO <= 0.0F;
		}

		/** Another pose has the body this frame: this one is gone at once, and eases back in when that lets go. */
		void hide() {
			this.hid = true;
			this.gate = this.gateO = 0.0F;
		}
	}

	/** How far round the game's walk goes for each of its steps (radians), and how long one of ours takes (ticks). */
	static final float ROUND = 0.6662F;
	private static final int STEP_TICKS = 5;

	/** How far the game's model swings its front or its hind legs at a full walk (radians), or 0 if it has another walk than that; under 0 if its right front leg starts back instead of forward. */
	static float swings(LivingEntity entity, boolean front) {
		if (entity instanceof AbstractHorse && !(entity instanceof Camel)) {
			return front ? -0.8F : -0.5F;
		}
		return entity instanceof Ravager ? 0.4F : entity instanceof Hoglin || entity instanceof Zoglin ? -1.2F : walksPlain(entity) ? 1.4F : 0.0F;
	}

	/** Whether the game walks it as it walks a cow: the legs across from each other together, as far as {@code BalanceClient.stride} says. */
	private static boolean walksPlain(LivingEntity entity) {
		if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity) instanceof LivingEntityRenderer<?, ?, ?> renderer)) {
			return false;
		}
		EntityModel<?> model = renderer.getModel();
		return model instanceof QuadrupedModel<?> || model instanceof WolfModel || model instanceof CreeperModel;
	}

	/** Whether {@code body} is one on four legs, standing free on them. */
	static boolean onFours(LivingEntity body) {
		return !(body instanceof AbstractHorse horse && horse.isStanding()) && free(body);
	}

	/** How far up on its hind legs the game has a horse (0 to 1). */
	private static float reared(LivingEntity body, float partial) {
		return body instanceof AbstractHorse horse ? horse.getStandAnim(partial) : 0.0F;
	}

	/** As {@link #onFours}, whether it rears or not. */
	private static boolean free(LivingEntity body) {
		if (!body.isAlive() || body.isSpectator() || body.isBaby() || body.isPassenger() || body.isVehicle() || body.isSleeping()
			|| body.isInWater() || body.isInLava() || body.getPose() != Pose.STANDING && body.getPose() != Pose.CROUCHING
			|| body instanceof TamableAnimal tame && tame.isInSittingPose()
			|| LivingRagdolls.isLimp(body) || MobRagdolls.isLimp(body) || GetUp.rising(body)) {
			return false;
		}
		return shaped(body);
	}

	/** Whether {@code body}'s kind goes on four legs at all. */
	static boolean shaped(LivingEntity body) {
		EntityDimensions size = body.getDimensions(Pose.STANDING);
		return RagdollShapes.of(body.getType(), size.width(), size.height()) == RagdollRig.Shape.QUADRUPED;
	}

	/** Its true proportions, or null if nobody has measured them. */
	private static @Nullable BeastBuild build(LivingEntity body) {
		EntityDimensions size = body.getDimensions(Pose.STANDING);
		MeasuredRig rig = MeasuredRig.get(MeasuredRig.fit(BuiltInRegistries.ENTITY_TYPE.getKey(body.getType()).toString(), size.width(),
			size.height(), RagdollRig.Shape.QUADRUPED));
		return rig == null ? null : BeastBuild.of(rig, size.height() / rig.height);
	}

	/** As {@link BalanceClient#shove}. */
	static boolean shove(LivingEntity entity, double vx, double vy, double vz, double height, float strength, int ticks, int seed) {
		Track track = TRACKS.get(entity.getId());
		// (the blow itself has a horse rear, and the word of that comes first: only one that was up already is left to it)
		if (!free(entity) || reared(entity, 0.0F) > DOWN && (track == null || !track.keepsDown)) {
			return false;
		}
		if (track == null) {
			track = track(entity, seed, true);
			if (track == null) {
				return false;
			}
		}
		track.shoved(entity, vx, vy, vz, height, strength, ticks, seed);
		return true;
	}

	private static @Nullable Track track(LivingEntity entity, int seed, boolean shoved) {
		BeastBuild build = build(entity);
		if (build == null || !room(entity, shoved)) {
			return null;
		}
		Track track = new Track(entity, build, seed);
		TRACKS.put(entity.getId(), track);
		return track;
	}

	/** Whether {@code entity} is catching its balance here now. */
	static boolean on(Entity entity) {
		Track track = get(entity);
		return track != null && track.catching;
	}

	static @Nullable Track get(Entity entity) {
		return TRACKS.isEmpty() ? null : TRACKS.get(entity.getId());
	}

	/** {@code entity} is being drawn with nothing of ours on it: with a hurt leg, it may be set to limp. */
	static void seen(LivingEntity entity) {
		if (HURT_PARTS != null && !(EMF && BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace().equals("minecraft"))
			&& hurt(entity) != 0) {
			SEEN.add(entity.getId());
		}
	}

	/** The body is gone; if it died, its corpse may take over from it ({@link #died}). */
	static void forget(int id) {
		Track gone = TRACKS.remove(id);
		if (gone != null) {
			LEFT.put(id, gone);
		}
	}

	/** As {@link BalanceClient#died}, for one on four legs. */
	static @Nullable Track died(UUID who) {
		for (Int2ObjectMap<Track> tracks : List.of(LEFT, TRACKS)) {
			for (Track track : tracks.values()) {
				if (track.who.equals(who)) {
					return leaving(track.id);
				}
			}
		}
		return null;
	}

	/** As {@link BalanceClient#leaving}, for one on four legs. */
	static @Nullable Track leaving(int id) {
		Track track = TRACKS.remove(id);
		Track left = LEFT.remove(id);
		return track != null ? track : left;
	}

	static void clear() {
		TRACKS.clear();
		LEFT.clear();
		SEEN.clear();
	}

	/** Makes room for one more at {@code entity}: for one that was {@code shoved}, by dropping the farthest if it's farther. */
	private static boolean room(LivingEntity entity, boolean shoved) {
		Entity camera = Minecraft.getInstance().getCameraEntity();
		if (camera == null) {
			return false;
		}
		Vec3 eye = camera.position();
		double here = entity.distanceToSqr(eye);
		if (here > NEAR * NEAR) {
			return false;
		}
		int most = Heartbeat.thin() ? MOST_THIN : MOST;
		while (TRACKS.size() >= most) {
			int drop = 0;
			double far = here;
			boolean found = false;
			for (Int2ObjectMap.Entry<Track> e : TRACKS.int2ObjectEntrySet()) {
				Track track = e.getValue();
				double d = eye.distanceToSqr(track.x, track.y, track.z);
				if (d > far) {
					far = d;
					drop = e.getIntKey();
					found = true;
				}
			}
			if (!shoved || !found) {
				return false;
			}
			TRACKS.remove(drop);
		}
		return true;
	}

	/** Once a client tick, after the entities' own. */
	static void tick(Minecraft minecraft) {
		if (TRACKS.isEmpty() && LEFT.isEmpty() && SEEN.isEmpty()) {
			return;
		}
		if (minecraft.level == null) {
			clear();
			return;
		}
		LEFT.values().removeIf(track -> ++track.left > LEFT_TICKS);
		for (Iterator<Int2ObjectMap.Entry<Track>> all = TRACKS.int2ObjectEntrySet().iterator(); all.hasNext();) {
			Int2ObjectMap.Entry<Track> e = all.next();
			if (!(minecraft.level.getEntity(e.getIntKey()) instanceof LivingEntity entity)) {
				all.remove();
			} else if (!(e.getValue().keepsDown ? free(entity) : onFours(entity))) {
				if (entity.isDeadOrDying() || MobRagdolls.isLimp(entity) || LivingRagdolls.isLimp(entity)) {
					LEFT.put(e.getIntKey(), e.getValue());
				}
				all.remove();
			} else if (!e.getValue().tick(entity)) {
				all.remove();
			}
		}
		// (a new one is measured off its renderer, which may see others)
		for (int id : SEEN.toIntArray()) {
			if (!TRACKS.containsKey(id) && minecraft.level.getEntity(id) instanceof LivingEntity entity && onFours(entity)) {
				track(entity, id * 31 + entity.tickCount, false);
			}
		}
		SEEN.clear();
	}
}
