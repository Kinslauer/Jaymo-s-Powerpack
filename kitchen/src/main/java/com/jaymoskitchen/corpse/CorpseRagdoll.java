package com.jaymoskitchen.corpse;

import com.jaymoskitchen.ragdoll.KeelOver;
import com.jaymoskitchen.ragdoll.LevelRagdollWorld;
import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollNet;
import com.jaymoskitchen.ragdoll.RagdollSnapshot;
import com.jaymoskitchen.ragdoll.WallSlump;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * (0.5.1) The physics body of one free-lying corpse, on the server. The corpse entity is just where the body's middle
 * is (and as low as it reaches); this steps the body, pushes the entity after it, and sends the points to watchers.
 * Anything that moves the entity from outside (a blast's knockback, a tendril, a Gravity draw, a scavenger's yank, a
 * teleport) shows up as a difference from what was last written to it, and is passed on to the body.
 */
final class CorpseRagdoll {
	/** Differences smaller than this (blocks, blocks a tick) are the game's own noise (fluid push, rounding), not a shove. */
	private static final double SYNC_EPSILON = 1.0E-4;
	/** Moved further than this by something else (blocks): the body is rebuilt lying there rather than dragged. */
	private static final double REBUILD_DISTANCE = 8.0;
	/** Asleep, the points are sent again this often (ticks), for anyone who has just come into range. */
	private static final int RESEND_EVERY = 40;
	/** Moving at least this fast (blocks a tick) and off the ground counts as tumbling. */
	private static final double TUMBLE_SPEED = 0.05;
	/** A blow's share that spreads to the rest of the body, and the lift every blow adds (blocks a tick). */
	private static final float HIT_SHARE = 0.35F;
	private static final double SMACK_LIFT = 0.05;
	/** A jolt (an axe blow, rummaging, a bite) hits a random point this hard (blocks a tick), mostly upward. */
	private static final double JOLT_HARD = 0.12, JOLT_LIGHT = 0.05, JOLT_LIFT = 0.6;
	/**
	 * (Andy, 2026-12-09: "they also shift too much when you pull an arrow, they should just shift and twitch in place") an
	 * arrow pulled out: one part jerks up this much (blocks a tick, plus up to as much again), barely sideways, and the rest of
	 * the body takes none of it.
	 */
	private static final double TWITCH_UP = 0.03, TWITCH_SIDE = 0.006;
	/**
	 * (0.5.24) Moved further than this at once by something else (blocks: a power's yank), or shoved harder (blocks a
	 * tick: a blast's knockback), a body comes off the butcher table it's pinned to.
	 */
	private static final double UNPIN_MOVE = 0.5, UNPIN_SHOVE = 0.4;
	/** (0.5.24) How often (ticks) a body lying loose looks for a table under it, and a pinned one that it's still there. */
	private static final int TABLE_EVERY = 5;
	/**
	 * Keeling over, a shove harder than this (blocks a tick) or a move further than this (blocks) by something else ends
	 * it there: the body falls free from where it was. So does this many ticks in a row touching nothing (a ledge).
	 */
	private static final double KEEL_BREAK = 0.05;
	private static final int KEEL_AIR_TICKS = 3;
	/**
	 * Keeling over, a part above the ground by no more than this share of its own size still counts as on it: rocking
	 * over the outer edge of its feet lifts them by up to 0.9 of theirs (tools/ragdoll_sim).
	 */
	private static final float KEEL_GROUND_GAP = 1.0F;
	/** A body flung into a wall ({@link WallSlump#struck}) slides down it and sits there this share of the time (the rest crumple as they fall). */
	private static final float SLUMP_CHANCE = 0.85F;
	/** Sitting against a wall, a part moving faster than this (blocks a tick: kicked by someone walking into it) tips it over. */
	private static final double SLUMP_TIP = 0.02;

	RagdollBody body;
	private final CorpseEntity corpse;
	private final LevelRagdollWorld world;
	/** What was last written to the entity (or seen on it at the start). */
	private Vec3 wrotePos = Vec3.ZERO, wroteVel = Vec3.ZERO;
	private boolean wasAsleep;
	private int sinceSent;
	private int sinceTable;
	/** The game tick of the last impact told ({@link CorpseImpacts}). */
	private long lastImpact = Long.MIN_VALUE / 2;
	/** A mob just dead on its feet: its sway and tip onto its side, steering the body until the physics takes it. */
	private @org.jspecify.annotations.Nullable KeelOver keel;
	private int keelAir;
	/** Sliding down a wall it was flung into, then sitting against it: the slide, and the wall's face (null: not propped). */
	private @org.jspecify.annotations.Nullable WallSlump slump;
	private @org.jspecify.annotations.Nullable Direction propped;
	/** Sat against a wall and gone through where it sits: the stir under way ({@link WallSlump.Stir}), and whether it's had its one. */
	private WallSlump.@org.jspecify.annotations.Nullable Stir stir;
	private boolean stirred;

	CorpseRagdoll(CorpseEntity corpse, RagdollBody body) {
		this(corpse, body, null);
	}

	CorpseRagdoll(CorpseEntity corpse, RagdollBody body, @org.jspecify.annotations.Nullable KeelOver keel) {
		this.body = body;
		this.corpse = corpse;
		this.world = new LevelRagdollWorld(corpse.level(), corpse);
		this.keel = keel;
		corpse.setKeeling(keel != null);
		write(corpse);
		this.wasAsleep = body.asleep();
		this.sinceSent = RESEND_EVERY;
	}

	/** It stops keeling over and falls the rest of the way however it falls. */
	private void endKeel(CorpseEntity corpse) {
		if (keel != null) {
			keel = null;
			corpse.setKeeling(false);
		}
	}

	/** One tick: take in what pushed the entity, step the body, put the entity where it ended up, tell the watchers. */
	void tick(CorpseEntity corpse, net.minecraft.server.level.ServerLevel level) {
		// the parts it has lost stop touching anything (cut off while it lies, too): it lies on what it has left
		int missing = corpse.missing() & CorpseEntity.ALL_PARTS;
		body.setLost(missing);
		int legs = CorpseEntity.PART_RIGHT_LEG | CorpseEntity.PART_LEFT_LEG;
		if (keel != null && (missing & legs) == legs) {
			// nothing to keel over on: it falls
			endKeel(corpse);
		}
		if (keel == null) {
			// (ended by a blow or a jolt since last tick)
			corpse.setKeeling(false);
		}
		Vec3 pos = corpse.position();
		Vec3 moved = pos.subtract(wrotePos);
		Vec3 pushed = corpse.getDeltaMovement().subtract(wroteVel);
		if (keel != null && (moved.lengthSqr() > KEEL_BREAK * KEEL_BREAK || pushed.lengthSqr() > KEEL_BREAK * KEEL_BREAK
			|| body.gripped() || body.pinned())) {
			// shoved, struck, grabbed: no more swaying, it goes down as it's pushed
			endKeel(corpse);
		}
		if (propped != null && (moved.lengthSqr() > KEEL_BREAK * KEEL_BREAK || pushed.lengthSqr() > KEEL_BREAK * KEEL_BREAK
			|| body.gripped() || body.pinned() || corpse.isNoGravity())) {
			// moved, shoved, picked up: it falls off the wall however it's pushed
			unprop();
		}
		if (moved.lengthSqr() > REBUILD_DISTANCE * REBUILD_DISTANCE) {
			// teleported: lie down where it is now
			body = corpse.lyingBody();
			Vec3 v = corpse.getDeltaMovement();
			body.setSpeed(v.x, v.y, v.z);
			wasAsleep = false;
		} else if (moved.lengthSqr() > SYNC_EPSILON * SYNC_EPSILON) {
			if (moved.lengthSqr() > UNPIN_MOVE * UNPIN_MOVE) {
				body.unpin();
			}
			body.translate(moved.x, moved.y, moved.z);
			body.wake();
		}
		if (pushed.lengthSqr() > SYNC_EPSILON * SYNC_EPSILON) {
			if (pushed.lengthSqr() > UNPIN_SHOVE * UNPIN_SHOVE) {
				body.unpin();
			}
			body.shove(pushed.x, pushed.y, pushed.z);
		}
		boolean keeling = keel != null && keel.steer(body);
		boolean sliding = slump != null && slump.steer(body);
		boolean stirring = stir != null && propped != null && stir.steer(body);
		double[] before = body.speed();
		// keeling over or sliding down a wall, it's steered where it goes (gravity is in the move), only held off the
		// ground and out of walls; sat against a wall, it rests there (the friction holding it up isn't in the physics)
		body.step(world, keeling || sliding || propped != null || corpse.isNoGravity() ? 0.0F : RagdollBody.GRAVITY);
		double[] struck = body.impacts();
		BodySounds.play(level, corpse, struck, corpse.kind() == CorpseKind.SKELETON);
		if (corpse.kind() != CorpseKind.SKELETON) {
			CorpseImpacts.parts(level, corpse, struck);
		}
		if (slump != null && !slump.sliding()) {
			// sat down: still from here (asleep at once: held off the floor by nothing, it never feels it under it)
			slump = null;
			body.settle();
		} else if (stir != null && !stirring) {
			// stirred where it sits: still again
			stir = null;
			if (propped != null) {
				body.settle();
			}
		} else if (propped != null && slump == null && stir == null && !body.asleep() && fastest(body) > SLUMP_TIP) {
			// kicked over (someone walked into it)
			unprop();
		}
		if (keel != null) {
			keelAir = body.grounded() || body.nearGround(KEEL_GROUND_GAP) ? 0 : keelAir + 1;
			if (!keeling || keelAir >= KEEL_AIR_TICKS) {
				// down (or nothing under it): the physics has it from here, still falling as it was
				endKeel(corpse);
			}
		}
		if (!body.sane()) {
			body = corpse.lyingBody();
			endKeel(corpse);
			unprop();
		} else if (!keeling && !body.gripped() && !body.pinned() && propped == null) {
			// a hard hit on the ground or a wall: the speed it lost this step, less what gravity took
			double[] after = body.speed();
			double lx = before[0] - after[0], ly = before[1] - after[1] - (corpse.isNoGravity() ? 0.0 : RagdollBody.GRAVITY), lz = before[2] - after[2];
			double lost = Math.sqrt(lx * lx + ly * ly + lz * lz);
			long now = level.getGameTime();
			if (lost >= CorpseImpacts.IMPACT && now - lastImpact >= CorpseImpacts.COOLDOWN) {
				lastImpact = now;
				double[] m = body.middle();
				CorpseImpacts.impact(corpse, m[0], body.bottom(), m[2], lost);
			}
			// flung into a wall: a humanoid slides down it and sits there
			if (!corpse.isNoGravity() && WallSlump.struck(body, lx, lz) && level.getRandom().nextFloat() < SLUMP_CHANCE) {
				CorpseEntity.SlumpWall wall = corpse.slumpWall(body, lx, lz);
				if (wall != null) {
					double[] m = body.middle();
					double top = body.bounds()[4];
					int nx = wall.face().getStepX(), nz = wall.face().getStepZ();
					slump = new WallSlump(body, nx, nz, wall.wall(), wall.floorY(), level.getRandom().nextLong());
					propped = wall.face();
					CorpseImpacts.slump(corpse, m[0], top, m[2], nx, nz, wall.floorY());
				}
			}
		}
		// (0.5.24) a body that lands on a butcher table (set down, thrown, slid onto it) stays on it; the table broken, it falls
		if (++sinceTable >= TABLE_EVERY) {
			sinceTable = 0;
			if (propped != null && slump == null && !corpse.stillPropped(body, propped)) {
				// the wall or the floor it sat on is gone
				unprop();
				body.wake();
			}
			if (!body.pinned()) {
				// ((0.5.39) not while it's held: dragged over a table, it goes on over it)
				if (body.grounded() && !body.gripped() && keel == null) {
					pinOnTable(corpse);
				}
			} else if (corpse.tableUnder(body) == null) {
				body.unpin();
				body.wake();
			}
		}
		boolean asleep = body.asleep();
		if (!asleep || !wasAsleep) {
			write(corpse);
		}
		double[] v = body.speed();
		corpse.setTumbling(!footing() && v[0] * v[0] + v[1] * v[1] + v[2] * v[2] > TUMBLE_SPEED * TUMBLE_SPEED);
		// awake it's sent every tick; it falling asleep is sent once more; asleep, now and then
		sinceSent++;
		if (!asleep || !wasAsleep || sinceSent >= RESEND_EVERY) {
			send(corpse);
		}
		wasAsleep = asleep;
		RagdollBudget.note(this, !asleep);
		RagdollBudget.enforce(level);
	}

	CorpseEntity corpse() {
		return corpse;
	}

	/** Whether the budget may settle it: moving free, not held, pinned, keeling over or sliding down a wall. */
	boolean settleable(net.minecraft.server.level.ServerLevel level) {
		return !corpse.isRemoved() && corpse.level() == level && !body.asleep() && !body.gripped() && !body.pinned() && keel == null
			&& slump == null && stir == null;
	}

	/** Over the budget: it stops where it is and sleeps until something moves it. */
	void settle() {
		body.settle();
	}

	/** (0.5.24) Pins the body to the butcher table its torso lies on, if it lies on one. */
	void pinOnTable(CorpseEntity corpse) {
		double[] top = corpse.tableUnder(body);
		if (top != null) {
			body.pin(top[0], top[1], top[2], top[3]);
		}
	}

	/** Sitting against a wall, the wall's face (pointing out of it), else null. */
	@org.jspecify.annotations.Nullable Direction propped() {
		return propped;
	}

	/** Sat against the wall facing {@code face} as it was saved (a reload: no slide, it's already there). */
	void prop(Direction face) {
		slump = null;
		propped = face;
		body.settle();
	}

	/** It falls free of the wall, from wherever it is now. */
	private void unprop() {
		slump = null;
		stir = null;
		propped = null;
	}

	/**
	 * Gone through by someone (its loot screen opened, something taken off it, an arrow pulled out) while it sits against a
	 * wall: it stays sat (Andy, 2026-12-12: "they should stay on the wall and only move slightly as you first inspect").
	 * The first time it stirs a little where it sits ({@link WallSlump.Stir}); after that it isn't moved. Sliding down the
	 * wall still, it goes on sliding. False if it isn't sat against a wall (then it's jolted or twitched as any body is).
	 */
	boolean rummagedSitting() {
		if (propped == null) {
			return false;
		}
		if (slump == null && !stirred) {
			stirred = true;
			stir = new WallSlump.Stir(body, propped.getStepX(), propped.getStepZ());
			body.wake();
		}
		return true;
	}

	/** The fastest any of its points is moving (blocks a tick). */
	private static double fastest(RagdollBody body) {
		double most = 0.0;
		for (int i = 0; i < body.rig.count; i++) {
			double vx = body.x[i] - body.px[i], vy = body.y[i] - body.py[i], vz = body.z[i] - body.pz[i];
			most = Math.max(most, vx * vx + vy * vy + vz * vz);
		}
		return Math.sqrt(most);
	}

	/**
	 * Whether it's down on something, not in the air: touching the ground, still where it lies, sat or sliding against a
	 * wall (held there by nothing the physics feels, so never {@link RagdollBody#grounded}), or keeling over on its feet
	 * (steered without gravity, so never pressing into the ground either). Andy (2026-12-11: "right click tap looting didnt
	 * seem to work until the mob was on the ground"): a body dying on its feet or slumped against a wall counted as falling.
	 */
	private boolean footing() {
		return body.grounded() || body.asleep() || propped != null || slump != null || keel != null && keelAir == 0;
	}

	/** Puts the entity where the body is, moving as it moves. */
	private void write(CorpseEntity corpse) {
		double[] m = body.middle();
		corpse.setPos(m[0], body.bottom(), m[2]);
		double[] v = body.speed();
		corpse.setDeltaMovement(v[0], v[1], v[2]);
		corpse.setOnGround(footing());
		corpse.setYRot(body.yaw());
		wrotePos = corpse.position();
		wroteVel = corpse.getDeltaMovement();
	}

	/** Sends the points to everyone watching. */
	void send(CorpseEntity corpse) {
		sinceSent = 0;
		RagdollNet.sendAround(corpse, RagdollSnapshot.of(body), null);
	}

	/** A blow at {@code at} along {@code direction}: {@code strength} blocks a tick at the nearest part, a little lift too. */
	void smack(Vec3 at, Vec3 direction, double strength) {
		// struck as it keels over or sits against a wall: it goes down with the blow
		keel = null;
		unprop();
		Vec3 d = direction.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 0.0) : direction.normalize();
		body.hit(at.x, at.y, at.z, d.x * strength, d.y * strength + SMACK_LIFT, d.z * strength, HIT_SHARE);
	}

	/**
	 * An arrow pulled out ({@link #TWITCH_UP}): one part twitches where it lies, the body not shoved along. Left as it is if
	 * it's keeling over or sat against a wall.
	 */
	void twitch(RandomSource random) {
		int i = random.nextInt(body.rig.count);
		double angle = random.nextDouble() * Math.PI * 2.0;
		body.hit(body.x[i], body.y[i], body.z[i], Math.cos(angle) * TWITCH_SIDE, TWITCH_UP * (1.0 + random.nextDouble()),
			Math.sin(angle) * TWITCH_SIDE, 0.0F);
	}

	/** A knock at a random part (an axe blow, rummaging, a bite), mostly upward. */
	void jolt(boolean hard, RandomSource random) {
		keel = null;
		unprop();
		int i = random.nextInt(body.rig.count);
		double strength = hard ? JOLT_HARD : JOLT_LIGHT;
		double angle = random.nextDouble() * Math.PI * 2.0;
		body.hit(body.x[i], body.y[i], body.z[i], Math.cos(angle) * strength * (1.0 - JOLT_LIFT),
			(0.5 + random.nextDouble() * 0.5) * strength * (1.0 + JOLT_LIFT), Math.sin(angle) * strength * (1.0 - JOLT_LIFT),
			HIT_SHARE);
	}
}
