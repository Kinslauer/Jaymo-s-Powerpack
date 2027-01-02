package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.client.gore.blood.Heartbeat;
import com.jaymoskitchen.ragdoll.BalanceShoves;
import com.jaymoskitchen.ragdoll.LevelRagdollWorld;
import com.jaymoskitchen.ragdoll.LivingRagdolls;
import com.jaymoskitchen.ragdoll.MobRagdolls;
import com.jaymoskitchen.ragdoll.RagdollNet;
import com.jaymoskitchen.ragdoll.balance.BalanceBody;
import com.jaymoskitchen.ragdoll.balance.Build;
import com.jaymoskitchen.ragdoll.balance.RagdollGround;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The bodies catching their balance on this client ({@link BalanceShoves}): one {@link BalanceBody} each, stepped once a
 * client tick along the way the game moves the body, and drawn by {@link BalanceDraw}. Nothing here moves the entity, its
 * box or its gameplay limbs, and nothing goes back to the server. Each viewer plants the feet under the path their own
 * game draws, so two viewers may see a step land a little differently.
 * <p>
 * Someone on a hurt leg, or standing behind a raised shield ({@link BodySigns}), is kept here too while there's room: their
 * legs limp, or are set wide against the blow. Those are {@code quiet}: the arms, the head and the trunk's
 * own pose stay the game's, and a shove takes their place first.
 */
public final class BalanceClient {
	/** Most bodies at once, and with the lighter graphics; past that the farthest from the view goes back to its plain look. */
	private static final int MOST = 12, MOST_THIN = 4;
	/** How far from the view (blocks) a shove is worked out. */
	private static final double NEAR = 32.0;
	/** How much of the pose comes in, and goes out, a tick; and how fast it comes back after another pose had the body. */
	private static final float IN = 0.5F, OUT = 1.0F / 6.0F, BACK = 0.34F;
	/** How fast the arms go to, and from, a guard or a swing, a tick; and how much faster or slower that gets in one. */
	private static final float ARMS = 0.24F, ARMS_START = 0.08F;
	/** The same for arms folded on the chest, which have further to go; and how fast they come out of the fold, a tick. */
	private static final float FOLDED_ARMS = 1.0F / 6.0F, OPENS = 1.0F / 6.0F;
	/** It's over once it has stood steady this long (ticks), and at the latest this long after the reel was to end. */
	private static final int STEADY = 3, LATEST = 80;
	/** Fighting for its balance less than this is standing steady. */
	private static final float CALM = 0.05F;
	/** Moved further than this in a tick (blocks), it was put there. */
	private static final double PUT = 3.0;

	/** Slower than this (blocks a tick) it's standing; it has to for this long (ticks) before its legs are set, and they ease in this much a tick. */
	private static final double STANDS = 0.03;
	private static final int STOOD = 3;
	private static final float SET = 1.0F / 6.0F;
	/** How hard a raised shield is stood behind (0 to 1), and how long each tick's word of it lasts (ticks). */
	private static final double BRACED = 0.8;
	private static final int BRACE_TICKS = 4;
	/** A body gone limp is waited for this long (ticks): the word of it and its ragdoll's first points may come apart. */
	private static final int LEFT_TICKS = 5;
	/** Once the game has walked it on at an even pace (within this, blocks a tick) for this long (ticks), its walk has it again. */
	private static final double EVEN = 0.02;
	private static final int WALKED = 8;
	/** A pace fallen below this much of what it was when it evened out is a push dying away, not a walk. */
	private static final double KEEPS = 0.8;
	/** The word of a shove comes ahead of the shove itself as it's seen (ticks): standing still till then isn't having stood again. */
	private static final int AHEAD = 10;
	/** So long after its last hurt leg (ticks) a body is a sound one: the engine eases out of a limp in less. */
	private static final int MENDED = 12;

	/** A body nobody has looked at for this long (ticks) is left standing until someone does. */
	static final int UNSEEN = 10;
	/** Frames drawn since the last tick, and whether there were any before that one: a game that draws none has no one looking away. */
	private static int frames;
	static boolean drew;

	private static final Int2ObjectMap<Track> TRACKS = new Int2ObjectOpenHashMap<>();
	/** Bodies that went limp while they were catching their balance, till their ragdoll takes over from them. */
	private static final Int2ObjectMap<Track> LEFT = new Int2ObjectOpenHashMap<>();
	/** The bodies drawn since the last tick with a hurt leg or a shield up. */
	private static final IntSet SEEN = new IntOpenHashSet();

	/** People who only ever act out a scene: their balance is the film's to ask for ({@code overScene}). */
	private static final TagKey<EntityType<?>> FILMED = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("filmed"));

	private BalanceClient() {
	}

	/** One body keeping its balance. */
	static final class Track {
		final BalanceBody body;
		final Build build;
		final int id;
		final UUID who;
		/** Goes on over a scene's pose: a film asked for it. */
		boolean overScene;
		/** Nothing to draw it on: a model with no legs we know. Gone at the next tick. */
		boolean useless;
		/** Shoved, and not yet stood again; or only standing on a hurt leg or behind a shield. */
		private boolean catching, quiet, shownCatching;
		private final RagdollGround ground;
		private int tickCount, since, reel, calm, stood, walked, left, sound = MENDED;
		private double x, y, z, pace, paceFrom;
		private float weight, weightO, gate = 1.0F, gateO = 1.0F, open, openO, thrown, thrownO;
		/** The right arm and the left: how far each is left to what it's at, now and a tick ago, and how far it's to be. */
		/** Where arms folded on its chest come from. */
		final Tuck tuck = new Tuck();
		private final float[] arms = new float[2], armsO = new float[2], armsTo = new float[2], armsGo = new float[2];
		private boolean hid, armsSeen, fresh;
		/** Ticks since it was last drawn; and it's been left standing since. */
		private int unseen;
		private boolean asleep;
		/** How its arms were last drawn, if it's one that folds them. */
		final BalanceDraw.Held held = new BalanceDraw.Held();
		/** Its model folds its arms on its chest. */
		boolean folds;

		/** When its latest pose is the one to be drawn ({@link ClientRagdolls#clock}). */
		double until;
		/** How much bigger it's drawn than the game would have it, and how long its legs are against its model's own ({@link WalkDraw#tall}). */
		final float grown, tall;
		/** What it's drawn from, the last few looks at it ({@link BalanceDraw#frame}). */
		BalanceDraw.Frame[] frames;
		int framed;

		Track(LivingEntity entity, int seed) {
			double height = entity.getDimensions(Pose.STANDING).height(), width = entity.getDimensions(Pose.STANDING).width();
			// (the balance knows legs of 12 pixels: one drawn with shorter legs is a smaller body to it, and steps and sways as one)
			this.grown = WalkDraw.grown(entity);
			this.tall = WalkDraw.tall(entity);
			this.build = Build.of(height, width).pixel(BalanceDraw.whole(entity, height) * this.grown * this.tall);
			this.body = new BalanceBody(this.build, seed);
			this.id = entity.getId();
			this.who = entity.getUUID();
			this.body.place(entity.getX(), entity.getY(), entity.getZ(), entity.yBodyRot);
			// who falls is the server's say
			this.body.mayFall(false);
			this.ground = new RagdollGround(new LevelRagdollWorld(entity.level(), entity));
			this.tickCount = entity.tickCount;
			at(entity);
		}

		private void at(LivingEntity entity) {
			this.x = entity.getX();
			this.y = entity.getY();
			this.z = entity.getZ();
		}

		private void shoved(LivingEntity entity, double vx, double vy, double vz, double height, float strength, int ticks) {
			boolean right = entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
			double main = weigh(entity.getMainHandItem()), off = weigh(entity.getOffhandItem());
			this.body.load(right ? main : off, right ? off : main);
			this.body.hurt(BodySigns.hurtLeg(entity, true), BodySigns.hurtLeg(entity, false));
			if (BodySigns.shieldUp(entity)) {
				this.body.brace(vx, vz, BRACED, BRACE_TICKS);
			}
			if (this.weight <= 0.0F && this.weightO <= 0.0F && this.body.resting()) {
				// from the first frame on, and from where the game has its legs: half one pose and half another, the feet would be in the floor
				float stride = stride(entity);
				this.body.met(WalkDraw.turned(entity, 0, stride), WalkDraw.turned(entity, 1, -stride));
				this.weight = this.weightO = 1.0F;
				// (its arms have to come from there too: see #busy)
				this.fresh = true;
			}
			this.body.shove(vx, vy, vz, height);
			if (ticks > 0) {
				this.body.stagger(vx, vz, strength, ticks);
			}
			this.reel = Math.max(this.reel - this.since, ticks);
			this.since = 0;
			this.calm = 0;
			this.catching = this.shownCatching = true;
			this.quiet = false;
		}

		/** It's drawn this frame. */
		void look(LivingEntity entity) {
			this.unseen = 0;
			if (this.asleep) {
				this.asleep = false;
				this.body.place(entity.getX(), entity.getY(), entity.getZ(), entity.yBodyRot);
			}
		}

		/** Nobody looks: a limp or a guard waits, and a stagger is over and done with. False if nothing's left to wait for. */
		private boolean sleeps(LivingEntity entity) {
			at(entity);
			this.asleep = true;
			this.catching = this.shownCatching = false;
			boolean hurt = BodySigns.hurtLeg(entity, true) > 0.0F || BodySigns.hurtLeg(entity, false) > 0.0F;
			return this.quiet && BodySigns.mayStand(entity) && (hurt && BalanceBody.WALKS_HURT || BodySigns.shieldUp(entity));
		}

		/** One tick along the way the game moved it. False once it's over. */
		private boolean tick(LivingEntity entity) {
			if (entity.tickCount == this.tickCount) {
				// the game is paused, or holds this body still
				return true;
			}
			this.tickCount = entity.tickCount;
			this.until = ClientRagdolls.clock() + 1.0;
			if (this.useless || entity.distanceToSqr(this.x, this.y, this.z) > PUT * PUT) {
				return false;
			}
			if (drew && !this.overScene && ++this.unseen > UNSEEN) {
				return sleeps(entity);
			}
			double pace = Math.hypot(entity.getX() - this.x, entity.getZ() - this.z);
			this.stood = pace < STANDS ? this.stood + 1 : 0;
			this.walked = pace >= STANDS && Math.abs(pace - this.pace) < EVEN ? this.walked + 1 : 0;
			if (this.walked <= 1) {
				this.paceFrom = pace;
			} else if (pace < this.paceFrom * KEEPS) {
				this.walked = 0;
			}
			this.pace = pace;
			at(entity);
			float right = BodySigns.hurtLeg(entity, true), left = BodySigns.hurtLeg(entity, false);
			boolean hurt = right > 0.0F || left > 0.0F, shield = BodySigns.shieldUp(entity);
			this.sound = hurt ? 0 : this.sound + 1;
			this.body.hurt(right, left);
			if (shield && !this.catching && this.stood > 0) {
				// set against what would push it straight back; walking, its steps are the game's
				float yaw = entity.yBodyRot * Mth.DEG_TO_RAD;
				this.body.brace(Mth.sin(yaw), -Mth.cos(yaw), BRACED, BRACE_TICKS);
			}
			if (this.body.resting()) {
				this.ground.forget();
			}
			BalanceBody.State state = this.body.tickFollowed(this.ground, this.x, this.y, this.z, entity.yBodyRot);
			this.since++;
			boolean steady = this.body.resting() || state == BalanceBody.State.STEADY && this.body.effort() < CALM;
			this.calm = steady && this.since > Math.max(this.reel, AHEAD) ? this.calm + 1 : 0;
			if (this.calm >= STEADY || this.since > this.reel + LATEST || this.since > this.reel && this.walked >= WALKED) {
				this.catching = false;
			} else if (!this.catching && !this.quiet && this.weight > 0.0F && this.since <= this.reel + LATEST && state == BalanceBody.State.CATCHING) {
				// (pushed on after all, before it was quite let go)
				this.catching = this.shownCatching = true;
			}
			this.quiet = !this.catching && (this.stood >= STOOD && shield || hurt && (BalanceBody.WALKS_HURT || this.stood >= STOOD)) && BodySigns.mayStand(entity);
			if (this.quiet) {
				this.shownCatching = false;
			}
			boolean over = !this.catching && !this.quiet || entity.isCrouching();
			eases(over);
			return !over || this.weight > 0.0F;
		}

		/** What comes in and goes out of the pose this tick. */
		private void eases(boolean over) {
			this.weightO = this.weight;
			this.weight = Mth.clamp(this.weight + (over ? -OUT : this.quiet ? SET : IN), 0.0F, 1.0F);
			this.gateO = this.gate;
			this.gate = this.hid ? 0.0F : Math.min(1.0F, this.gate + BACK);
			this.hid = false;
			for (int i = 0; i < 2; i++) {
				this.armsO[i] = this.arms[i];
				float far = (this.quiet ? 1.0F : this.armsTo[i]) - this.arms[i];
				if (this.folds) {
					this.arms[i] += Mth.clamp(far, -FOLDED_ARMS, FOLDED_ARMS);
					continue;
				}
				// (it gets going, and slows down again as it comes there)
				float way = Math.signum(far), most = Math.min(ARMS, Math.max(0.0F, this.armsGo[i] * way) + ARMS_START);
				this.armsGo[i] = way * Math.min(Math.abs(far), Math.min(most, Mth.sqrt(2.0F * ARMS_START * Math.abs(far))));
				this.arms[i] += this.armsGo[i];
			}
			// (the engine hands the legs back the moment it stands at rest, as they're then where the game has them: the arms aren't)
			this.thrownO = this.thrown;
			this.thrown = Math.max(share(1.0F), this.thrown - OUT);
			this.openO = this.open;
			if (this.weight <= 0.0F || Math.min(this.arms[0], this.arms[1]) >= 1.0F) {
				this.open = 0.0F;
			} else if (!this.quiet) {
				this.open = Math.min(1.0F, this.open + OPENS);
			}
		}

		/** How much of the pose shows this frame (0 to 1). */
		float share(float partial) {
			float share = Mth.lerp(partial, this.weightO, this.weight) * Mth.lerp(partial, this.gateO, this.gate);
			// a sound body that simply walks on is given back to the game's walk by the engine; a hurt one keeps its own steps
			return this.sound < MENDED ? share : Math.min(share, this.body.share(partial));
		}

		/** The same for the arms, which go back to the game's own pose little by little. */
		float thrown(float partial) {
			return Mth.lerp(partial, this.thrownO, this.thrown);
		}

		/** Nothing of it shows, this tick or the last. */
		boolean idle() {
			return this.weight <= 0.0F && this.weightO <= 0.0F;
		}

		/** Another pose has the body this frame: this one is gone at once, and eases back in when that lets go. */
		void hide() {
			this.hid = true;
			this.gate = this.gateO = this.thrown = this.thrownO = 0.0F;
		}

		/**
		 * How far (0 to 1) the right arm and the left are at something this frame: a guard, a swing, a weapon held up. {@code folded}:
		 * they're on its chest, and come out of there by themselves ({@link #open}); any others start from how the game has them.
		 */
		void busy(float right, float left, boolean folded) {
			this.armsTo[0] = right;
			this.armsTo[1] = left;
			for (int i = 0; i < 2 && !this.armsSeen; i++) {
				this.arms[i] = this.armsO[i] = this.quiet || this.fresh && !folded ? 1.0F : this.armsTo[i];
			}
			this.armsSeen = true;
		}

		/** How far an arm is left to whatever it's at (0 to 1). */
		float arm(boolean right, float partial) {
			int i = right ? 0 : 1;
			return Mth.lerp(partial, this.armsO[i], this.arms[i]);
		}

		/** How far arms folded on the chest are out of the fold (0 to 1). */
		float open(float partial) {
			return Mth.lerp(partial, this.openO, this.open);
		}

		/** How far they're out with all the rest that shows, as this body goes limp. */
		float opened() {
			return BalanceDraw.smooth(this.thrown * (1.0F - Math.max(this.arms[0], this.arms[1]))) * BalanceDraw.smooth(this.open);
		}
	}

	/** How far the game's own walk has the right leg turned at the hip (radians, as the model's xRot), and the left the other way. */
	static float stride(LivingEntity entity) {
		float swing = Math.min(1.0F, entity.walkAnimation.speed());
		if (entity.hurtDuration > 0 && entity.hurtTime >= entity.hurtDuration) {
			// a blow has the game kick the legs out, and that hasn't been drawn yet: as it walked until now
			swing = Math.min(1.0F, 4.0F * (float) Math.hypot(entity.getX() - entity.xo, entity.getZ() - entity.zo));
		}
		float turn = Mth.cos(entity.walkAnimation.position() * 0.6662F) * 1.4F * swing;
		return entity instanceof AbstractIllager || entity instanceof AbstractVillager ? turn * 0.5F : turn;
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(RagdollNet.Shoved.TYPE, (payload, ctx) -> {
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft.level != null && minecraft.level.getEntity(payload.entity()) instanceof LivingEntity entity) {
				shove(entity, payload.vx(), payload.vy(), payload.vz(), payload.height(), payload.strength(), payload.ticks(), payload.seed(), false);
			}
		});
		// (after the entities' own tick: where they stand now is where they're drawn at its end)
		ClientTickEvents.END_CLIENT_TICK.register(BalanceClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> frames++);
		ClientTickEvents.END_CLIENT_TICK.register(BeastClient::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
		ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			// (one that died: its corpse may take over from it)
			Track gone = TRACKS.remove(entity.getId());
			if (gone != null) {
				LEFT.put(entity.getId(), gone);
			}
			BeastClient.forget(entity.getId());
		});
	}

	/**
	 * {@code entity} is shoved here, for this viewer only ({@link BalanceShoves#shove} tells everyone): the arguments are
	 * that one's. {@code overScene}: a scene's own, drawn over its pose, which otherwise has the body to itself. False if it
	 * isn't a person on their feet, or there are nearer ones enough.
	 */
	public static boolean shove(LivingEntity entity, double vx, double vy, double vz, double height, float strength, int ticks, int seed,
		boolean overScene) {
		if (BeastClient.shaped(entity)) {
			// (on four legs: it has a balance of its own)
			return !overScene && BeastClient.shove(entity, vx, vy, vz, height, strength, ticks, seed);
		}
		if (!BalanceShoves.onFeet(entity) || !overScene && entity.getType().builtInRegistryHolder().is(FILMED)) {
			return false;
		}
		Track track = TRACKS.get(entity.getId());
		if (track == null) {
			if (!overScene && !room(entity, true)) {
				return false;
			}
			track = new Track(entity, seed);
			TRACKS.put(entity.getId(), track);
		}
		track.overScene |= overScene;
		track.shoved(entity, vx, vy, vz, height, strength, ticks);
		return true;
	}

	/** Whether {@code entity} is catching its balance here now (not one only standing on a hurt leg or behind a shield). */
	public static boolean on(Entity entity) {
		Track track = get(entity);
		return track != null ? track.shownCatching : BeastClient.on(entity);
	}

	/** {@code entity} is being drawn with nothing of ours on it: if it has a hurt leg or a shield up, its legs may be set for it. */
	static void seen(LivingEntity entity) {
		if (BodySigns.any(entity)) {
			SEEN.add(entity.getId());
		}
	}

	/**
	 * The body that {@code id}'s ragdoll takes over from, if it was catching its balance as it went limp. Asked once: it's
	 * forgotten here. Only for drawing the ragdoll's first moments (ClientRagdolls): its physics is never told.
	 */
	static @Nullable Track leaving(int id) {
		Track track = TRACKS.remove(id);
		Track left = LEFT.remove(id);
		return track != null ? track : left;
	}

	/** As {@link #leaving}, for the corpse of the body called {@code who}, which died catching its balance. */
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

	private static void clear() {
		TRACKS.clear();
		LEFT.clear();
		SEEN.clear();
		BeastClient.clear();
	}

	static Track get(Entity entity) {
		return TRACKS.isEmpty() ? null : TRACKS.get(entity.getId());
	}

	/**
	 * Makes room for one more at {@code entity}: for one that was {@code shoved}, by dropping a quiet one, else the farthest
	 * if it's farther than this one.
	 */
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
			if (!shoved) {
				return false;
			}
			int drop = 0;
			double far = -1.0;
			boolean quiet = false;
			for (Int2ObjectMap.Entry<Track> e : TRACKS.int2ObjectEntrySet()) {
				Track track = e.getValue();
				double d = eye.distanceToSqr(track.x, track.y, track.z);
				if (track.overScene || !track.quiet && (quiet || d <= here)) {
					continue;
				}
				if (track.quiet && !quiet || d > far) {
					far = d;
					quiet = track.quiet;
					drop = e.getIntKey();
				}
			}
			if (far < 0.0) {
				return false;
			}
			TRACKS.remove(drop);
		}
		return true;
	}

	private static void tick(Minecraft minecraft) {
		drew = frames > 0;
		frames = 0;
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
			} else if (!BalanceShoves.onFeet(entity)) {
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
			if (!TRACKS.containsKey(id) && minecraft.level.getEntity(id) instanceof LivingEntity entity && BodySigns.mayStand(entity)
				&& (BalanceBody.WALKS_HURT && BodySigns.hurt(entity) || Math.hypot(entity.getX() - entity.xo, entity.getZ() - entity.zo) < STANDS)
				&& !entity.isCrouching()
				&& !entity.getType().builtInRegistryHolder().is(FILMED) && BalanceShoves.onFeet(entity) && room(entity, false)) {
				Track track = new Track(entity, id * 31 + entity.tickCount);
				track.quiet = true;
				TRACKS.put(id, track);
			}
		}
		SEEN.clear();
	}

	/** About what a thing in the hand weighs (kilograms): a loaded arm swings lower and later. */
	private static double weigh(ItemStack stack) {
		if (stack.isEmpty()) {
			return 0.0;
		}
		if (stack.getItem() instanceof ShieldItem) {
			return 6.0;
		}
		return stack.is(Items.MACE) ? 8.0 : stack.is(ItemTags.AXES) ? 3.0 : stack.is(ItemTags.SWORDS) ? 1.5 : 0.5;
	}
}
