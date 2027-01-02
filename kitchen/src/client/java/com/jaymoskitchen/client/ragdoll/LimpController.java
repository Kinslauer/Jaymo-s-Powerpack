package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.horse.CartEntity;
import com.jaymoskitchen.ragdoll.GetUp;
import com.jaymoskitchen.ragdoll.LevelRagdollWorld;
import com.jaymoskitchen.ragdoll.LivingRagdolls;
import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollNet;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.jaymoskitchen.ragdoll.RagdollShapes;
import com.jaymoskitchen.ragdoll.RagdollSnapshot;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.1) The local player going limp: an elytra crash, a boat, cart or charging rider running them over, or the
 * server's say-so (a big hit, a blast, a landing that really hurt: see {@link LivingRagdolls}). (0.5.3) A jump in speed
 * alone no longer counts: dashes, zips and launches from powers did that. Movement is the client's, so the ragdoll is
 * simulated here: the player
 * is moved after the body each tick (so the server still sees the fall and the crash), the pose goes out to everyone
 * (see {@link LivingRagdolls}), and (0.5.74) in first person the view rides in the body's head (HeadCam) until they're up.
 */
public final class LimpController {
	/** Crash: gliding on an elytra at least this fast (blocks a tick) at the start of a tick and losing this much of it against a wall. */
	private static final double CRASH_SPEED = 0.6, CRASH_LOSS = 0.45;
	/** A shove while already limp: the velocity jumped by this much (blocks a tick) between ticks throws the body too. */
	private static final double KICK_SPEED = 0.9;
	/** Run over: a vehicle or ridden mob moving at least this fast (blocks a tick) toward you, flinging you its speed times this, and up. */
	private static final double RUN_OVER_SPEED = 0.35, RUN_OVER_FLING = 1.3, RUN_OVER_LIFT = 0.25;
	/** How far past your box a runner-over counts. */
	private static final double RUN_OVER_REACH = 0.1;
	/**
	 * A run-over floors you this often (every time before): Andy, "Players are knocked on the ground far too easily.
	 * lower that chance by 80%". One roll per run-over: after it, being run into doesn't roll again for
	 * {@link #RUN_OVER_ROLL_TICKS}, so a cart pressed against you for a second doesn't get twenty tries.
	 */
	private static final float RUN_OVER_CHANCE = LivingRagdolls.PLAYER_FLOOR_CHANCE;
	private static final int RUN_OVER_ROLL_TICKS = 20;
	/** Ticks limp at the least and the most, and how still (blocks a tick, for how many ticks) counts as stopped. */
	private static final int MIN_LIMP = 30, MAX_LIMP = 140;
	private static final double STILL_SPEED = 0.02;
	private static final int STILL_TICKS = 10;
	/**
	 * Shift while down (Andy, Vanilla+ 2026-12-11: "when knocked down, a roll or pressing shift should get you to your feet
	 * quicker"): once this many ticks limp and the body has about stopped tumbling, it gets up at once, and the rise itself
	 * is hurried ({@code GetUp.hurry}); pressed while getting up, the rest of it is. The dodge key (the roll) stands them
	 * at once instead, for the dodge to play ({@link #stand}).
	 */
	private static final int HURRY_MIN = 10;
	private static final double HURRY_SPEED = 0.12;
	/**
	 * Andy (2026-12-12): "our tekken getup option work should extend to players too ... it should actually let me roll
	 * straight to my feet, and the other options as well". Down, once the body has about stopped tumbling (as for the
	 * hurry), or early in the rise, a player picks how they get up ({@code GetUp.choose}): the Guard key (F; Andy, "our
	 * guard is F in reason") comes up behind the guard; Use is the rising middle kick (Andy: "move middle kicks to right
	 * click now"), Shift + Attack the low kick; Jump is the spring kick. Holding Back keeps them down (until the longest limp), and Back + Attack there is the toe kick
	 * from the floor. The roll to the feet is the dodge key's own move (Andy: "the alt dodge should be what plays so it
	 * doesnt overlap"): it stands them at once and the pack's dodge plays from there ({@link #stand}).
	 */
	private static boolean guardWas, useWas, attackWas, jumpWas, dodgeWas;
	/** Whether the body had about stopped tumbling last tick, with nothing else holding it (so they may get up as they like). */
	private static boolean lastReady;
	/** Ticks until the next toe kick from the floor may go ({@code RiseMoves.FLOOR_GAP}). */
	private static int floorWait;
	/** A ground option pressed while still tumbling: taken as soon as the body has about stopped. */
	private static int pending = GetUp.PLAIN;
	private static float pendingWay;
	/** The toe kick's kick to the ragdoll's feet (blocks a tick, out and up). */
	private static final double FLOOR_KICK = 0.45, FLOOR_KICK_UP = 0.15;
	/** Jaymo's Powers' Dodge and Guard keys, looked up once (Kitchen's own aren't there in a Powers pack). */
	private static @Nullable KeyMapping powersDodge, powersGuard;
	private static boolean powersKeysLooked;
	/** After getting up, no going limp again for this many ticks. */
	private static final int GETUP_COOLDOWN = 40;
	/** The player's standing height (blocks, before their scale). */
	private static final float STANDING_HEIGHT = 1.8F;
	/** The player's feet hang this far below the body's middle while limp (their box is 0.6 tall). */
	private static final double MIDDLE_TO_FEET = 0.3;
	/** The most the player is moved toward the body in a tick (blocks). */
	private static final double MAX_FOLLOW = 4.0;
	/** A topple: the impact's share the head takes, and the share the rest of the body feels. */
	private static final double TOPPLE = 0.35;
	private static final float TOPPLE_SHARE = 0.15F;
	/** (0.5.74) Knocked limp by a hit: this share of the speed they had (the blow's knockback in it) carries the body on. */
	private static final double KNOCK_CARRY = 0.7;
	/**
	 * Andy: "fall where you stand or a bit further if knocked back". Whatever shoves or knocks a body (a mutant's slam
	 * throws 1-1.5 blocks a tick), the body takes at most this speed along the ground (blocks a tick) and this much lift:
	 * a slide of a block or two and a small hop, never a flight across the field.
	 */
	private static final double MAX_CARRY = 0.45, MAX_LIFT = 0.1;
	/** How long (ticks) before the server's word that they're not limp (a power took hold) counts. */
	private static final int SYNC_GRACE = 10;

	private static @Nullable LocalPlayer owner;
	private static @Nullable ClientLevel level;
	private static @Nullable RagdollBody body;
	private static int ticks, still, cooldown;
	/** Ticks until being run over may roll again ({@link #RUN_OVER_ROLL_TICKS}). */
	private static int runOverWait;
	/** The velocity at the start of this tick, and at the end of the last. */
	private static Vec3 startVelocity = Vec3.ZERO, lastEndVelocity = Vec3.ZERO;
	/** The player object seen last tick (a new one after joining, respawning or a portal). */
	private static @Nullable LocalPlayer lastPlayer;
	private static boolean startGliding;
	/** (0.5.13) Whether this limp has been held (see LivingRagdolls.addHold): once the hold lets go they get up. */
	private static boolean heldLimp;
	/**
	 * In someone's hands ({@link LivingRagdolls#grip}): hanging from them; just let go of, the ticks left to wait for the
	 * throw's fling ({@link #knock}) before getting up; and whether it came.
	 */
	private static boolean gripped, thrown;
	private static int waitThrow;
	/** Ticks a let-go body waits for its throw before getting up instead. */
	private static final int THROW_WAIT = 4;
	/** Held: the limbs writhe a little each tick, and each heave against the hands kicks them out this hard (blocks a tick). */
	private static final double WRITHE = 0.025, THRASH = 0.28;
	private static final int[] LIMBS = {RagdollRig.R_HAND, RagdollRig.L_HAND, RagdollRig.R_FOOT, RagdollRig.L_FOOT};
	/** A shove seen at the start of this tick, and a knock the server sent. */
	private static @Nullable Vec3 kick, knock;

	private LimpController() {
	}

	public static void register() {
		if (com.jaymoskitchen.compat.RagdollifiedCompat.reactionsLoaded()) {
			// Ragdollified Reactions ragdolls the player (its own H key too)
			return;
		}
		ClientTickEvents.START_CLIENT_TICK.register(LimpController::startTick);
		ClientTickEvents.END_CLIENT_TICK.register(LimpController::endTick);
		ClientPlayNetworking.registerGlobalReceiver(RagdollNet.Knock.TYPE,
			(payload, ctx) -> knock = new Vec3(payload.vx(), payload.vy(), payload.vz()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			reset(client, false);
			lastPlayer = null;
		});
		LivingRagdolls.setLocal(LimpController::isLocalLimp);
	}

	/** Whether the local player is lying limp right now (for the mixins that cancel their input). */
	public static boolean active() {
		return body != null;
	}

	private static boolean isLocalLimp(Player player) {
		return body != null && player == owner;
	}

	// ---------------------------------------------------------------- ticking

	private static void startTick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		startVelocity = player.getDeltaMovement();
		startGliding = player.isFallFlying();
		if (player != lastPlayer) {
			// joined, respawned or changed level: last tick's speed was another player object's, not a shove
			lastPlayer = player;
			lastEndVelocity = startVelocity;
		}
		Vec3 jump = startVelocity.subtract(lastEndVelocity);
		kick = jump.length() >= KICK_SPEED ? jump : null;
		// the dodge key, read before the dodge itself is (at the end of the tick), so it stands them first and plays from there
		boolean dodge = minecraft.gui.screen() == null && dodgeKeyDown();
		if (dodge && !dodgeWas && player.isAlive()) {
			if (body != null && player == owner ? lastReady : body == null && RisePose.holdsLocal()) {
				stand(minecraft, player);
			}
		}
		dodgeWas = dodge;
		if (body != null && kick != null && player == owner) {
			// a blast or shove while down moves the body too, tamed (MAX_CARRY)
			Vec3 push = tame(kick.x * KNOCK_CARRY, kick.y, kick.z * KNOCK_CARRY);
			body.shove(push.x, push.y, push.z);
			kick = null;
		}
	}

	private static void endTick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			reset(minecraft, false);
			return;
		}
		boolean free = minecraft.gui.screen() == null;
		boolean hurry = free && minecraft.options.keyShift.isDown();
		Input keys = player.input.keyPresses;
		boolean stay = free && keys.backward();
		// a ground option is a press, not a hold (so the press that floored you, or a held key, doesn't pick one)
		boolean guardDown = free && guardKeyDown(), useDown = free && minecraft.options.keyUse.isDown();
		boolean attackDown = free && minecraft.options.keyAttack.isDown(), jumpDown = free && minecraft.options.keyJump.isDown();
		boolean attackPress = attackDown && !attackWas;
		int option = guardDown && !guardWas ? GetUp.GUARD
			: useDown && !useWas ? GetUp.MID
			: jumpDown && !jumpWas ? GetUp.SPRING
			: attackPress && !stay && minecraft.options.keyShift.isDown() ? GetUp.LOW
			: GetUp.PLAIN;
		guardWas = guardDown;
		useWas = useDown;
		attackWas = attackDown;
		jumpWas = jumpDown;
		if (floorWait > 0) {
			floorWait--;
		}
		float way = player.getYRot();
		if (body != null) {
			if (player != owner || minecraft.level != level || !player.isAlive() || player.isRemoved()) {
				// died: the server already knows; respawned or changed level: let it know we're up (the new player object
				// after a portal isn't the owner, so it can't be told apart by that)
				finish(minecraft, player.isAlive());
			} else {
				limpTick(minecraft, player, hurry, stay, option, way, attackPress && stay);
			}
		} else {
			if (option != GetUp.PLAIN && RisePose.localPlain() != null) {
				choose(option, way);
			} else if (hurry && RisePose.localPlain() != null) {
				hurryUp();
			}
			if (cooldown > 0) {
				cooldown--;
			}
			if (runOverWait > 0) {
				runOverWait--;
			}
			check(minecraft, player);
		}
		forgetOthers(minecraft);
		lastEndVelocity = player.getDeltaMovement();
		kick = null;
	}

	/** Players who are no longer limp, nor getting up from how they lay ({@link RisePose}), stop being drawn from their last pose. */
	private static void forgetOthers(Minecraft minecraft) {
		if (minecraft.level == null) {
			return;
		}
		for (AbstractClientPlayer other : minecraft.level.players()) {
			if ((other == minecraft.player ? body == null : !LivingRagdolls.isLimp(other)) && ClientRagdolls.get(other.getId()) != null
				&& RisePose.of(other) == null) {
				ClientRagdolls.forget(other.getId());
			}
		}
	}

	// ---------------------------------------------------------------- triggers

	/** Alive, in the game and held by nothing: someone who can go limp at all. */
	private static boolean able(LocalPlayer player) {
		return !player.isCreative() && !player.isSpectator() && !player.isPassenger() && !player.isSleeping() && player.isAlive()
			&& !LivingRagdolls.vetoed(player);
	}

	private static void check(Minecraft minecraft, LocalPlayer player) {
		Vec3 sent = knock;
		knock = null;
		if (!able(player)) {
			return;
		}
		if (cooldown > 0 && !LivingRagdolls.held(player)) {
			return;
		}
		Vec3 end = player.getDeltaMovement();
		if (LivingRagdolls.held(player)) {
			// (0.5.13) held limp (downed in water): down at once, cooldown or not
			Vec3 own = tame(end.x, end.y, end.z);
			begin(minecraft, player, sent != null ? sent.add(own.x, 0.0, own.z) : own);
			return;
		}
		if (sent != null) {
			// the server's topple, plus the way they were already going along the ground (the blow's real knockback in it)
			Vec3 own = tame(end.x * KNOCK_CARRY, 0.0, end.z * KNOCK_CARRY);
			begin(minecraft, player, sent.add(own.x, 0.0, own.z));
			return;
		}
		if (player.isInWater() || player.isSwimming()) {
			return;
		}
		double startFlat = Math.hypot(startVelocity.x, startVelocity.z), endFlat = Math.hypot(end.x, end.z);
		// only an elytra crash: a power's dash or zip into a wall isn't one
		if (startGliding && startFlat >= CRASH_SPEED && startFlat - endFlat >= CRASH_LOSS && player.horizontalCollision) {
			if (LivingRagdolls.floors(player, LivingRagdolls.SURE_FLOOR_CHANCE)) {
				begin(minecraft, player, new Vec3(startVelocity.x, startVelocity.y * 0.5, startVelocity.z));
			}
		} else {
			Vec3 run = runOverWait > 0 ? null : runOver(player, end);
			if (run != null) {
				runOverWait = RUN_OVER_ROLL_TICKS;
				if (LivingRagdolls.floors(player, RUN_OVER_CHANCE)) {
					// run over while walking: their own way and the vehicle's both
					begin(minecraft, player, run.add(end));
				}
			}
		}
	}

	/** A push as a body takes it: no faster than {@link #MAX_CARRY} along the ground, and no more than {@link #MAX_LIFT} up. */
	private static Vec3 tame(double vx, double vy, double vz) {
		double flat = Math.hypot(vx, vz);
		double k = flat > MAX_CARRY ? MAX_CARRY / flat : 1.0;
		return new Vec3(vx * k, Math.min(vy, MAX_LIFT), vz * k);
	}

	/** The fling from a boat, minecart, cart or ridden mob running into the player, if one is. */
	private static @Nullable Vec3 runOver(LocalPlayer player, Vec3 own) {
		AABB area = player.getBoundingBox().inflate(RUN_OVER_REACH);
		for (Entity entity : player.level().getEntities(player, area, e -> runs(e, player))) {
			Vec3 v = new Vec3(entity.getX() - entity.xo, entity.getY() - entity.yo, entity.getZ() - entity.zo);
			Vec3 rel = v.subtract(own);
			if (Math.hypot(rel.x, rel.z) < RUN_OVER_SPEED) {
				continue;
			}
			// toward the player, not away
			double dx = player.getX() - entity.getX(), dz = player.getZ() - entity.getZ();
			if (rel.x * dx + rel.z * dz <= 0.0) {
				continue;
			}
			return new Vec3(v.x * RUN_OVER_FLING, RUN_OVER_LIFT, v.z * RUN_OVER_FLING);
		}
		return null;
	}

	private static boolean runs(Entity entity, LocalPlayer player) {
		if (!entity.isAlive() || entity.isSpectator() || entity == player.getVehicle() || entity.hasPassenger(player)) {
			return false;
		}
		return entity instanceof AbstractBoat || entity instanceof CartEntity
			|| BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath().contains("minecart")
			|| entity instanceof LivingEntity && entity.getControllingPassenger() != null;
	}

	// ---------------------------------------------------------------- going limp and getting up

	private static void begin(Minecraft minecraft, LocalPlayer player, Vec3 fling) {
		float height = STANDING_HEIGHT * player.getScale();
		RagdollRig rig = RagdollShapes.rig(EntityTypes.PLAYER, player.getBbWidth(), height);
		RagdollBody made;
		if (player.getPose() == Pose.SWIMMING) {
			made = RagdollBody.lying(rig, player.getX(), player.getY(), player.getZ(), player.yBodyRot, false, player.tickCount);
		} else {
			made = RagdollBody.standing(rig, player.getX(), player.getY(), player.getZ(), player.yBodyRot);
		}
		// the fling is the whole of their momentum (it already holds what the player was doing), not extra to it
		made.setSpeed(fling.x, fling.y, fling.z);
		// a blow to the head along the impact: it topples that way
		int head = RagdollRig.HEAD;
		made.hit(made.x[head], made.y[head], made.z[head], fling.x * TOPPLE, 0.0, fling.z * TOPPLE, TOPPLE_SHARE);
		body = made;
		owner = player;
		level = minecraft.level;
		ticks = 0;
		still = 0;
		player.setSprinting(false);
		if (player.isUsingItem() && minecraft.gameMode != null) {
			// a bow drawn or food half-eaten is let go (tells the server too)
			minecraft.gameMode.releaseUsingItem(player);
		}
		player.setPose(Pose.SWIMMING);
		// (0.5.74) first person stays first person: the view rides in the body's head (HeadCam)
		ClientPlayNetworking.send(new RagdollNet.Limp(true));
		publish(player);
	}

	private static void limpTick(Minecraft minecraft, LocalPlayer player, boolean hurry, boolean stay, int option, float way,
		boolean floorKick) {
		RagdollBody b = body;
		if (option != GetUp.PLAIN) {
			pending = option;
			pendingWay = way;
		}
		ticks++;
		grip(player, b);
		b.step(new LevelRagdollWorld(player.level(), player));
		if (!b.sane()) {
			finish(minecraft, true);
			return;
		}
		double[] m = b.middle();
		Vec3 delta = new Vec3(m[0] - player.getX(), m[1] - MIDDLE_TO_FEET - player.getY(), m[2] - player.getZ());
		if (delta.length() > MAX_FOLLOW) {
			delta = delta.scale(MAX_FOLLOW / delta.length());
		}
		player.move(MoverType.SELF, delta);
		double[] v = b.speed();
		player.setDeltaMovement(v[0], v[1], v[2]);
		player.setPose(Pose.SWIMMING);
		publish(player);

		double fastest = 0.0;
		for (int i = 0; i < b.rig.count; i++) {
			fastest = Math.max(fastest, Math.sqrt(sq(b.x[i] - b.px[i]) + sq(b.y[i] - b.py[i]) + sq(b.z[i] - b.pz[i])));
		}
		still = fastest < STILL_SPEED ? still + 1 : 0;
		boolean settled = b.asleep() || still >= STILL_TICKS;
		// the server lets go of anyone a power takes hold of (see LivingRagdolls.addVeto)
		boolean freed = ticks > SYNC_GRACE && player.getAttached(LivingRagdolls.LIMP) == null;
		// (0.5.13) held limp (downed in water), only the server letting go gets them up
		boolean held = LivingRagdolls.held(player);
		// (in someone's hands it's the grip, not the hold, that keeps them down: let go, they fall or get up, see grip)
		boolean letGo = heldLimp && !held && !gripped && waitThrow == 0 && !thrown;
		heldLimp |= held && !gripped;
		if (waitThrow > 0 && --waitThrow == 0 && !thrown) {
			// let go of, not thrown (broken free): straight up
			finish(minecraft, true);
			return;
		}
		// about stopped tumbling, and nothing else has them: they may get up as they like
		boolean ready = !held && !gripped && waitThrow == 0 && ticks >= HURRY_MIN && fastest < HURRY_SPEED;
		lastReady = ready;
		if (floorKick && ready && floorWait == 0) {
			// staying down: a toe kick at whoever's over them, the feet driven out the way they look
			floorWait = com.jaymoskitchen.ragdoll.RiseMoves.FLOOR_GAP;
			float yaw = way * Mth.DEG_TO_RAD;
			double dx = -Mth.sin(yaw) * FLOOR_KICK, dz = Mth.cos(yaw) * FLOOR_KICK;
			b.kick(RagdollRig.R_FOOT, dx, FLOOR_KICK_UP, dz);
			b.kick(RagdollRig.L_FOOT, dx * 0.7, FLOOR_KICK_UP, dz * 0.7);
			ClientPlayNetworking.send(new RagdollNet.FloorKick(way));
		}
		// holding Back keeps them down once they've stopped (the longest limp still ends it)
		boolean rested = ticks >= MIN_LIMP && settled && !(stay && !held && !gripped);
		int picked = pending;
		if (held || gripped ? freed : letGo || ticks >= MAX_LIMP || rested || player.isUnderWater() || freed) {
			finish(minecraft, true);
			if (picked != GetUp.PLAIN && !held && !gripped) {
				choose(picked, pendingWay);
			}
		} else if (picked != GetUp.PLAIN && ready) {
			// up at once, the way they picked
			finish(minecraft, true);
			choose(picked, pendingWay);
		} else if (hurry && ready) {
			// up at once, and quickly
			finish(minecraft, true);
			hurryUp();
		}
	}

	/** The local player's rise turned into ground option {@code option} going {@code way}, here and on the server. */
	private static void choose(int option, float way) {
		if (RisePose.chooseLocal(option, way) && ClientPlayNetworking.canSend(RagdollNet.Choose.TYPE)) {
			ClientPlayNetworking.send(new RagdollNet.Choose(option, way));
		}
	}

	/**
	 * The dodge key while down or getting up: stood up at once, here and on the server ({@code GetUp.STAND}), so the pack's
	 * own dodge (Kitchen's in Vanilla+, Jaymo's Powers' in Reason), which reads the same press later this tick, plays from
	 * their feet with nothing of the ragdoll or the rise drawn over it.
	 */
	private static void stand(Minecraft minecraft, LocalPlayer player) {
		if (ClientPlayNetworking.canSend(RagdollNet.Choose.TYPE)) {
			// ahead of the word that the limp is over, so the server starts no rise
			ClientPlayNetworking.send(new RagdollNet.Choose(GetUp.STAND, player.getYRot()));
		}
		if (body != null) {
			finish(minecraft, true);
		}
		RisePose.standLocal(player);
	}

	/** Jaymo's Powers' key mappings, looked up once by name (they're registered after Kitchen's client starts). */
	private static void lookUpPowersKeys() {
		if (powersKeysLooked) {
			return;
		}
		powersKeysLooked = true;
		for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
			if ("key.jaymospowers.dodge".equals(mapping.getName())) {
				powersDodge = mapping;
			} else if ("key.jaymospowers.guard".equals(mapping.getName())) {
				powersGuard = mapping;
			}
		}
	}

	/**
	 * The dodge key: Kitchen's own where it's there (Vanilla+), else Jaymo's Powers' (Left Alt by default), read off the
	 * keyboard or mouse as well. Left Alt counts only while the dodge key is bound to it (Andy's accessibility pick i3, 2026-12-19).
	 */
	private static boolean dodgeKeyDown() {
		if (com.jaymoskitchen.pw.client.stamina.DodgeClient.keyDown()) {
			return true;
		}
		lookUpPowersKeys();
		return powersDodge != null && (powersDodge.isDown() || com.jaymoskitchen.pw.client.HeldKeys.down(powersDodge));
	}

	/** The Guard key (F by default): Kitchen's own where it's there (Vanilla+), else Jaymo's Powers'. */
	private static boolean guardKeyDown() {
		KeyMapping own = com.jaymoskitchen.pw.client.combat.GuardKeyClient.key();
		if (own != null && own.isDown()) {
			return true;
		}
		lookUpPowersKeys();
		return powersGuard != null && powersGuard.isDown();
	}

	/** The local player's rise, hurried here and on the server ({@code GetUp.hurry}). */
	private static void hurryUp() {
		RisePose.hurryLocal();
		if (ClientPlayNetworking.canSend(RagdollNet.Hurry.TYPE)) {
			ClientPlayNetworking.send(new RagdollNet.Hurry());
		}
	}

	/**
	 * Someone's hands on the body (LivingRagdolls.grip, Jaymo's Powers' grapple): it hangs from them, the limbs writhing,
	 * kicking out at each heave against them ({@link LivingRagdolls#flail}). Let go of: a throw's fling ({@link #knock})
	 * sends it flying, to lie as any knock would; with none it gets up.
	 */
	private static void grip(LocalPlayer player, RagdollBody b) {
		double[] at = LivingRagdolls.grip(player);
		if (at != null) {
			if (at[6] > 0.5) {
				// facing the holder: the right shoulder is in their left hand
				b.grip(0, RagdollRig.R_SHOULDER, at[3], at[4], at[5]);
				b.grip(1, RagdollRig.L_SHOULDER, at[0], at[1], at[2]);
			} else {
				b.grip(0, RagdollRig.NECK, at[0], at[1], at[2]);
				b.gripOne();
			}
			gripped = true;
			waitThrow = 0;
			thrown = false;
			knock = null;
			var random = player.getRandom();
			float heave = LivingRagdolls.takeFlail();
			for (int limb : LIMBS) {
				double k = WRITHE + THRASH * heave;
				b.kick(limb, (random.nextDouble() - 0.5) * 2.0 * k, (random.nextDouble() - 0.3) * k, (random.nextDouble() - 0.5) * 2.0 * k);
			}
			return;
		}
		if (gripped) {
			b.release();
			gripped = false;
			waitThrow = THROW_WAIT;
			ticks = 0;
			still = 0;
		}
		Vec3 fling = knock;
		if (fling != null && (waitThrow > 0 || thrown)) {
			// the throw: flung as it was thrown, then lies as a knock leaves anyone
			b.setSpeed(fling.x, fling.y, fling.z);
			knock = null;
			thrown = true;
			waitThrow = 0;
		}
	}

	private static double sq(double d) {
		return d * d;
	}

	private static void publish(LocalPlayer player) {
		ClientRagdolls.put(player.getId(), body);
		ClientPlayNetworking.send(new RagdollNet.LimpPose(RagdollSnapshot.of(body)));
	}

	/**
	 * Gets back up, and can't be knocked down again for a moment. Not at once: heavily, from how the body lies (GetUp),
	 * begun here straight away so there's no moment stood up before the server's word comes back.
	 */
	private static void finish(Minecraft minecraft, boolean tell) {
		if (tell && body != null && owner != null && owner == minecraft.player && owner.isAlive()) {
			RisePose.startLocal(owner, com.jaymoskitchen.ragdoll.MobRagdolls.faceUp(body), body.yaw());
		}
		reset(minecraft, tell);
		cooldown = GETUP_COOLDOWN;
	}

	private static void reset(@Nullable Minecraft minecraft, boolean tell) {
		if (body != null && tell) {
			ClientPlayNetworking.send(new RagdollNet.Limp(false));
		}
		if (owner != null && RisePose.of(owner) == null) {
			ClientRagdolls.forget(owner.getId());
		}
		body = null;
		owner = null;
		level = null;
		heldLimp = false;
		gripped = false;
		thrown = false;
		waitThrow = 0;
		ticks = 0;
		still = 0;
		kick = null;
		knock = null;
		pending = GetUp.PLAIN;
		lastReady = false;
	}
}
