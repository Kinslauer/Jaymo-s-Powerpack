package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Barbarians;
import com.jaymoskingdoms.player.gear.Boomerangs;
import com.jaymoskingdoms.Dialects;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Dynamite;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.WallArchers;
import com.jaymoskingdoms.fight.combat.Cover;
import com.jaymoskingdoms.fight.stealth.Lean;
import com.jaymoskingdoms.fight.stealth.NpcEyes;
import com.jaymoskingdoms.mixin.MobAccessor;
import com.jaymoskingdoms.nether.Hornkin;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.184) Andy: "Villager and other ranged ai should not keep firing from the same position if their attacks fail,
 * instead they should reposition or try other tactics." One shared helper for every ranged attacker, so no shooter keeps
 * emptying its quiver from a spot where it can't hit.
 * <p>
 * <b>Watching the shots.</b> Every projectile a ranged mob looses (arrows, javelins, rocks, pistol and musket balls,
 * dynamite, magma bombs) is followed from the moment it enters the world. When it is gone it either struck the mob's
 * target (all well: the count of failures starts over), or it didn't: it fell short, flew wide, hit a wall, a shield or
 * one of the shooter's own side. That is a <i>failed shot</i>. A shooter that can't see its target while it wants to
 * shoot also fails, once every {@link #BLOCKED_TICKS}. Failures are forgotten after {@link #FORGET_TICKS} of calm.
 * <p>
 * <b>Changing tactics.</b> After {@link #FAIL_LIMIT} failures in a row the shooter picks a plan, and each time that doesn't
 * help the next one in line: step sideways ({@link Plan#STRAFE}), find a place with a clear line to the target
 * ({@link Plan#SEEK_SIGHT}), close in ({@link Plan#CLOSE_IN}) or back off ({@link Plan#BACK_OFF}), circle round to the
 * target's flank ({@link Plan#FLANK}), wait out of sight and come at them again ({@link Plan#COVER}), and for those who
 * carry a blade, give up shooting and fight hand to hand for a while ({@link #melee}). Folk, Hornkin, skeletons and
 * pillagers move through {@link RepositionGoal}; MCA's villagers through {@link #brainStep} (their brain is paused
 * while they move).
 * <p>
 * <b>A foe up high</b> (Andy, 2026-12-01, of guards under a raider in a watchtower: "Archers and gunmen should take a
 * different position to get a proper angle in situations like these"): a foe {@link #HIGH} or more above, shot at from
 * too close under it ({@link #STEEP}) or with its middle hidden behind a parapet or railing ({@link #fullShot}), is a bad
 * angle ({@link #badAngle}). The shooter (through {@link WeaponSense}) and the thrower ({@link Javelins}) go at once, not
 * after missing, to a spot further out with the whole foe in sight ({@link #angleSpot}, {@link Plan#ANGLE}), higher ground
 * first. A thrower stands its spot ({@link Plan#STAND}) while it has something to throw, and one with nothing goes for loose
 * rocks lying near ({@link Plan#GATHER}).
 * <p>
 * Cannons are fixed emplacements and sorcery isn't a projectile: neither is covered. Piglins' brains are left alone.
 */
public final class RangedTactics {
	/** Failed shots in a row before the shooter changes what it does. */
	static final int FAIL_LIMIT = 3;
	/** A shooter that has not failed for this long (ticks) starts with a clean slate. */
	static final int FORGET_TICKS = 600;
	/** Wanting to shoot but not seeing the target this long (ticks) counts as one failed shot. */
	static final int BLOCKED_TICKS = 40;
	/** A shot still in the air after this long (ticks) is written off, and one slower than this has stopped. */
	static final int SHOT_TIMEOUT = 120;
	static final double SHOT_STOPPED = 1.0E-4;
	/** The longest any one plan lasts (ticks), and how fast the shooter moves (a share of its speed). */
	static final int PLAN_TICKS = 100;
	static final double SPEED = 1.1;
	/** Sideways step (blocks) and how far off to the other plans' spots lie. */
	static final double STRAFE_MIN = 3.0, STRAFE_MAX = 6.0;
	static final double SIGHT_MIN = 2.0, SIGHT_MAX = 9.0;
	static final double CLOSE_MIN = 4.0, CLOSE_MAX = 8.0, CLOSE_LEAST_GAP = 4.0;
	static final double BACK_MIN = 5.0, BACK_MAX = 9.0;
	static final double COVER_MIN = 3.0, COVER_MAX = 8.0;
	/** How far round the target's flank it goes (degrees, least and most) and how far from the target it settles (blocks). */
	static final double FLANK_ANGLE_MIN = 60.0, FLANK_ANGLE_MAX = 100.0, FLANK_GAP_MIN = 6.0, FLANK_GAP_MAX = 14.0;
	/** Waiting in cover (ticks), and fighting hand to hand after giving up the bow (ticks). */
	static final int COVER_HOLD = 60, MELEE_TICKS = 160;
	/** Places tried for a plan, and the furthest from its target a shooter will settle (blocks). */
	static final int SAMPLES = 12;
	static final double RANGE = 28.0;
	/** The chance a shooter, repositioning, cries out. */
	static final float SPEAK_CHANCE = 0.3F;
	static final int SPEECH_LINES = 4;
	/**
	 * (Fifth edition, cover that counts) Having loosed a shot, a shooter ducks behind cover this often, if some stands within
	 * {@link #COVER_REACH} blocks ({@link Cover#spot}); it crouches there for {@link #DUCK_LEAST} to {@link #DUCK_MOST} ticks
	 * and then leans out (stands) to shoot again.
	 */
	static final float DUCK_CHANCE = 0.35F;
	static final double COVER_REACH = 8.0;
	static final int DUCK_LEAST = 30, DUCK_MOST = 70;
	/**
	 * Being shot at (hit, or a shot stopped by its cover) sends a shooter to cover this often. Having just loosed a shot from a gun
	 * that has to be reloaded ({@link #reload}) it always ducks, for the reload, and leans out again {@link #LEAN_OUT} ticks before
	 * it is ready (never for longer than {@link #DUCK_LONGEST}).
	 */
	static final float UNDER_FIRE_CHANCE = 0.8F;
	static final int LEAN_OUT = 10, DUCK_LONGEST = 160;
	/** A foe this much higher (blocks) than a fighter is up high: on a tower, a wall, a roof. */
	public static final double HIGH = 2.0;
	/** Under a foe up high, a shot that rises more than this over its run (1: 45 degrees) is too steep to get past its parapet. */
	static final double STEEP = 1.0;
	/** Places tried for an angle on a foe up high, and how long (ticks) a thrower stands at its spot at a time. */
	static final int ANGLE_SAMPLES = 16, STAND_HOLD = 100;
	/** A shooter looks for cover no more often than this (ticks), and a spot found is kept this long while the foe stays within {@link #COVER_MOVED} blocks of where it was. */
	static final int DUCK_COOLDOWN = 40, COVER_KEPT = 200;
	static final double COVER_MOVED = 6.0;

	/**
	 * (Dege, 2026-12-13, after TaCZ Simple Enemy: its ideas, our own code) A near miss: a shot (anyone's: an arrow, a bolt, a
	 * ball, a bullet) that passes within this many blocks of a shooter without hitting it counts as being shot at
	 * ({@link #underFire}). At most {@link #FLYING_MAX} shots are followed at once.
	 */
	static final double NEAR_MISS = 1.5;
	static final int FLYING_MAX = 256;

	/** A shot in the air, followed for near misses: where it was last tick, and who it has gone past already. */
	private static final class Flying {
		final Projectile projectile;
		final LivingEntity owner;
		Vec3 last;
		int age;
		final Set<Mob> passed = new java.util.HashSet<>();

		Flying(Projectile projectile, LivingEntity owner) {
			this.projectile = projectile;
			this.owner = owner;
			this.last = projectile.position();
		}
	}

	private static final List<Flying> FLYING = new ArrayList<>();

	/** What a shooter does about failing. */
	public enum Plan {
		NONE, STRAFE, SEEK_SIGHT, CLOSE_IN, BACK_OFF, FLANK, COVER, TAKE_COVER,
		/** Back to the distance its weapon likes, and out to pick up a weapon it threw ({@link WeaponSense}). */
		BAND, FETCH,
		/** Out to a spot with a proper angle on a foe up high ({@link #angleSpot}). */
		ANGLE,
		/** A thrower at its spot under a foe up high, standing there to throw ({@link Javelins}). */
		STAND,
		/** To loose rocks lying near, to throw at a foe up high it can't get at ({@link Javelins}). */
		GATHER
	}

	/** One shooter's record: failures, where it is in the plans, and the plan it is following. */
	private static final class State {
		@Nullable UUID target;
		int fails, plans, blocked;
		long lastFail;
		Plan plan = Plan.NONE;
		@Nullable Vec3 dest;
		long planEnds, planStarted, holdUntil, meleeUntil;
		boolean side;
		boolean holding;
		/** Crouched behind cover (so it is stood up again when the plan ends). */
		boolean ducking;
		/** How long the cover plan holds (0: {@link #DUCK_LEAST} to {@link #DUCK_MOST}), when its gun is ready again, and when it may look for cover next. */
		int duckFor;
		long reloadUntil, nextDuck;
		/** The cover found last, and where the foe stood and when. */
		@Nullable BlockPos coverAt;
		@Nullable Vec3 coverFoe;
		long coverTick;
	}

	/** A shot in the air. */
	private static final class Shot {
		final Projectile projectile;
		final Mob shooter;
		final UUID target;
		int age;
		boolean hit, blocked, other;

		Shot(Projectile projectile, Mob shooter, UUID target) {
			this.projectile = projectile;
			this.shooter = shooter;
			this.target = target;
		}
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();
	private static final Map<Projectile, Shot> BY_PROJECTILE = new WeakHashMap<>();
	private static final List<Shot> SHOTS = new ArrayList<>();
	/** Vanilla ranged mobs that have been given the reposition goal already. */
	private static final Set<Mob> GIVEN = java.util.Collections.newSetFromMap(new WeakHashMap<>());

	private RangedTactics() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> loaded(entity));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(RangedTactics::allowDamage);
		ServerTickEvents.END_SERVER_TICK.register(RangedTactics::tick);
	}

	// ---- who -------------------------------------------------------------------------------------------------------------

	/** Whether this mob changes its ways when its shots fail: the folk, Hornkin, skeletons, pillagers, and a realm's or camp's MCA guards. */
	static boolean reacts(Mob mob) {
		if (mob.isPassenger() || Downed.isDowned(mob)) {
			return false;
		}
		if (mob instanceof Villager v) {
			return !v.isBaby() && (Downed.isGuard(v) || Barbarians.isCampVillager(v));
		}
		return mob instanceof Folk || mob instanceof Hornkin || mob instanceof AbstractSkeleton || mob instanceof Pillager;
	}

	/** Whether it has a blade to fall back on when shooting fails: folk and villagers do, a skeleton's bow is all it has. */
	private static boolean canMelee(Mob mob) {
		return mob instanceof Folk || mob instanceof Villager;
	}

	private static void loaded(Entity entity) {
		if (entity instanceof Projectile flying && !flying.level().isClientSide() && flying.getOwner() instanceof LivingEntity owner && FLYING.size() < FLYING_MAX) {
			FLYING.add(new Flying(flying, owner));
		}
		if (entity instanceof Projectile projectile && !projectile.level().isClientSide() && projectile.getOwner() instanceof Mob shooter && reacts(shooter)) {
			LivingEntity target = shooter.getTarget();
			if (target != null && target != shooter) {
				Shot shot = new Shot(projectile, shooter, target.getUUID());
				SHOTS.add(shot);
				BY_PROJECTILE.put(projectile, shot);
				State s = STATES.get(shooter);
				long ready = s == null ? 0L : s.reloadUntil - LEAN_OUT - shooter.level().getGameTime();
				if (ready >= DUCK_LEAST) {
					// a gun to reload: down behind cover for it, up again to shoot
					duck(shooter, target, (int)Math.min(ready, DUCK_LONGEST));
				} else if (shooter.getRandom().nextFloat() < DUCK_CHANCE) {
					duck(shooter, target, 0);
				}
			}
		} else if ((entity instanceof AbstractSkeleton || entity instanceof Pillager) && GIVEN.add((Mob)entity)) {
			// (the game's own bowmen and crossbowmen; our folk and the Hornkin add the goal themselves)
			((MobAccessor)entity).jaymoskingdoms$goals().addGoal(0, new RepositionGoal((Mob)entity));
			if (entity instanceof Pillager) {
				((MobAccessor)entity).jaymoskingdoms$goals().addGoal(0, new WeaponSense.SenseGoal((Mob)entity));
				// (its backup weapon, fought with as a vindicator fights: Sidearms)
				((MobAccessor)entity).jaymoskingdoms$goals().addGoal(3, new Sidearms.BackupMelee((Pillager)entity));
			}
		}
	}

	/** Every shot in the air: a shooter it has just gone close by, and not hit, ducks as if hit ({@link #NEAR_MISS}). */
	private static void nearMisses() {
		for (int i = FLYING.size() - 1; i >= 0; i--) {
			Flying f = FLYING.get(i);
			Projectile p = f.projectile;
			f.age++;
			if (p.isRemoved() || f.age > SHOT_TIMEOUT || f.age > 3 && p.getDeltaMovement().lengthSqr() < SHOT_STOPPED || !(p.level() instanceof ServerLevel level)) {
				FLYING.remove(i);
				continue;
			}
			Vec3 from = f.last, to = p.position();
			f.last = to;
			if (from.distanceToSqr(to) < 0.01) {
				continue;
			}
			for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(from, to).inflate(NEAR_MISS),
				m -> m != f.owner && m.isAlive() && m.hurtTime == 0 && !f.passed.contains(m) && reacts(m))) {
				AABB body = mob.getBoundingBox();
				if (body.inflate(NEAR_MISS).clip(from, to).isPresent() && body.clip(from, to).isEmpty()) {
					f.passed.add(mob);
					underFire(mob, f.owner);
				}
			}
		}
	}

	/** A gun that takes {@code ticks} to reload was just fired: the shooter ducks behind cover for that long (see {@link #LEAN_OUT}). */
	public static void reload(Mob shooter, int ticks) {
		if (reacts(shooter)) {
			state(shooter).reloadUntil = shooter.level().getGameTime() + ticks;
		}
	}

	/** {@code by} shot at {@code victim}, or its shot was stopped by cover: a shooter under fire goes to cover. */
	public static void underFire(Mob victim, LivingEntity by) {
		if (by != victim && reacts(victim) && !friendly(victim, by) && victim.getRandom().nextFloat() < UNDER_FIRE_CHANCE) {
			duck(victim, by, 0);
		}
	}

	/**
	 * A shooter goes to cover nearby, if there is any, and crouches there for {@code hold} ticks (0: a short while) before leaning
	 * out again. Where it stands already is cover if a wall or a parapet in front of it hides the crouching body but not the
	 * standing one; a wall archer, kept to his post, takes no other.
	 */
	private static void duck(Mob shooter, LivingEntity target, int hold) {
		if (!(shooter.level() instanceof ServerLevel level) || active(shooter) || melee(shooter) || shooter.distanceToSqr(target) > RANGE * RANGE) {
			return;
		}
		State s = state(shooter);
		long now = level.getGameTime();
		if (now < s.nextDuck) {
			return;
		}
		s.nextDuck = now + DUCK_COOLDOWN;
		BlockPos here = shooter.blockPosition();
		BlockPos spot = Cover.shelters(level, shooter, target, Vec3.atBottomCenterOf(here)) ? here : null;
		if (spot == null && !(shooter instanceof Folk folk && WallArchers.posted(level, folk))) {
			spot = coverSpot(level, shooter, target, s, now);
			if (spot != null) {
				Path path = shooter.getNavigation().createPath(spot, 0);
				if (path == null || !path.canReach()) {
					spot = null;
				}
			}
		}
		if (spot != null) {
			s.duckFor = hold;
			begin(level, shooter, s, Plan.TAKE_COVER, Vec3.atBottomCenterOf(spot), now);
		}
	}

	/** Cover for {@code shooter} from {@code target}: the one found last, while it still works against a foe that has not gone far, else a new one. */
	private static @Nullable BlockPos coverSpot(ServerLevel level, Mob shooter, LivingEntity target, State s, long now) {
		if (s.coverAt != null && s.coverFoe != null && now - s.coverTick < COVER_KEPT && target.position().distanceToSqr(s.coverFoe) < COVER_MOVED * COVER_MOVED
			&& Cover.shelters(level, shooter, target, Vec3.atBottomCenterOf(s.coverAt))) {
			return s.coverAt;
		}
		s.coverAt = Cover.spot(level, shooter, target, COVER_REACH, SAMPLES);
		s.coverFoe = target.position();
		s.coverTick = now;
		return s.coverAt;
	}

	// ---- the shots ---------------------------------------------------------------------------------------------------------

	/** A shot's hit: on the target it is a success, in a shield or one of its own side's backs it is not. */
	private static boolean allowDamage(LivingEntity victim, net.minecraft.world.damagesource.DamageSource source, float amount) {
		if (victim instanceof Mob mob && source.is(DamageTypeTags.IS_PROJECTILE) && source.getEntity() instanceof LivingEntity by) {
			underFire(mob, by);
		}
		if (BY_PROJECTILE.isEmpty() || source.getDirectEntity() == null) {
			return true;
		}
		Shot shot = BY_PROJECTILE.get(source.getDirectEntity());
		if (shot == null) {
			return true;
		}
		if (victim.getUUID().equals(shot.target) || victim == shot.shooter.getTarget()) {
			if (victim.isBlocking()) {
				shot.blocked = true;
			} else {
				shot.hit = true;
			}
		} else if (friendly(shot.shooter, victim)) {
			shot.blocked = true;
		} else {
			shot.other = true;
		}
		return true;
	}

	static boolean friendly(Mob shooter, LivingEntity victim) {
		if (shooter instanceof Folk s && victim instanceof Folk v) {
			return s.sameSide(v);
		}
		return victim instanceof Villager && !Barbarians.isCampVillager(victim) && !Barbarians.isCampVillager(shooter);
	}

	private static void tick(MinecraftServer server) {
		Boomerangs.tick();
		nearMisses();
		if (SHOTS.isEmpty()) {
			return;
		}
		for (int i = SHOTS.size() - 1; i >= 0; i--) {
			Shot shot = SHOTS.get(i);
			Projectile p = shot.projectile;
			shot.age++;
			boolean landed = p.isRemoved() || shot.age > SHOT_TIMEOUT
				|| shot.age > 3 && !(p instanceof Dynamite) && p.getDeltaMovement().lengthSqr() < SHOT_STOPPED;
			if (!landed && !shot.hit && !shot.blocked) {
				continue;
			}
			SHOTS.remove(i);
			BY_PROJECTILE.remove(p);
			Mob shooter = shot.shooter;
			if (!shooter.isAlive() || !(shooter.level() instanceof ServerLevel level)) {
				continue;
			}
			Entity target = level.getEntity(shot.target);
			if (!(target instanceof LivingEntity foe) || !foe.isAlive()) {
				// (the shot that killed it, or it died of something else: nothing to learn)
				succeed(shooter);
			} else if (shot.hit) {
				succeed(shooter);
			} else if (shot.blocked || !shot.other) {
				fail(shooter, foe);
			}
		}
	}

	private static State state(Mob shooter) {
		return STATES.computeIfAbsent(shooter, m -> new State());
	}

	/** A shot hit: the failures start over. */
	static void succeed(Mob shooter) {
		State s = STATES.get(shooter);
		if (s != null) {
			s.fails = 0;
			s.plans = 0;
			s.blocked = 0;
		}
	}

	/**
	 * It wants to shoot {@code target} and can't see it (call every tick that holds): every {@link #BLOCKED_TICKS} of that
	 * is a failure. From {@link Folk.Shoot}.
	 */
	public static void blocked(Mob shooter, LivingEntity target) {
		if (!reacts(shooter)) {
			return;
		}
		State s = state(shooter);
		if (s.plan != Plan.NONE) {
			return;
		}
		if (++s.blocked >= BLOCKED_TICKS) {
			s.blocked = 0;
			fail(shooter, target);
		}
	}

	/** It sees its target again (a shooter that waits for a clear line stops counting). */
	public static void seen(Mob shooter) {
		State s = STATES.get(shooter);
		if (s != null) {
			s.blocked = 0;
		}
	}

	/** A shot failed; the {@link #FAIL_LIMIT}th in a row sets the shooter on a new plan. */
	static void fail(Mob shooter, LivingEntity target) {
		if (!(shooter.level() instanceof ServerLevel level) || !reacts(shooter)) {
			return;
		}
		long now = level.getGameTime();
		State s = state(shooter);
		if (s.target == null || !s.target.equals(target.getUUID())) {
			// (a new target: a new start)
			s.target = target.getUUID();
			s.fails = 0;
			s.plans = 0;
			s.plan = Plan.NONE;
			s.blocked = 0;
		}
		if (now - s.lastFail > FORGET_TICKS) {
			s.fails = 0;
			s.plans = 0;
		}
		s.lastFail = now;
		if (s.plan != Plan.NONE || s.meleeUntil > now) {
			return;
		}
		if (++s.fails >= FAIL_LIMIT) {
			s.fails = 0;
			s.plans++;
			choose(level, shooter, target, s, now);
		}
	}

	// ---- the plans -----------------------------------------------------------------------------------------------------

	private static void choose(ServerLevel level, Mob shooter, LivingEntity target, State s, long now) {
		// (a clear line to where it aims: a shoulder showing round a wall is noticed, not shot at, so it goes to find a better line)
		boolean sees = NpcEyes.clearShot(shooter, target);
		double gap = shooter.distanceTo(target);
		// what to try, in order: each failure after the last plan moves one down the list
		List<Plan> order = new ArrayList<>();
		if (sees) {
			order.add(Plan.STRAFE);
			order.add(gap > 12.0 ? Plan.CLOSE_IN : Plan.BACK_OFF);
			order.add(Plan.FLANK);
		} else {
			order.add(Plan.SEEK_SIGHT);
			order.add(Plan.CLOSE_IN);
			order.add(Plan.FLANK);
		}
		order.add(null);
		for (int i = 0; i < order.size(); i++) {
			Plan plan = order.get((s.plans - 1 + i) % order.size());
			if (plan == null) {
				if (canMelee(shooter)) {
					// the last resort of a plan that keeps failing: put the bow away and fight hand to hand
					s.meleeUntil = now + MELEE_TICKS;
					s.plans = 0;
					return;
				}
				plan = Plan.COVER;
			}
			Vec3 spot = spot(level, shooter, target, plan, s);
			if (spot != null) {
				begin(level, shooter, s, plan, spot, now);
				return;
			}
		}
		// nowhere to go: at least don't stand there (a short wait in place, then it tries again)
		s.plans = Math.max(0, s.plans - 1);
	}

	private static void begin(ServerLevel level, Mob shooter, State s, Plan plan, Vec3 spot, long now) {
		s.plan = plan;
		s.dest = spot;
		s.planStarted = now;
		s.planEnds = now + PLAN_TICKS;
		s.holding = false;
		s.holdUntil = 0L;
		if (plan == Plan.STRAFE) {
			s.side = !s.side;
		}
		if (level.getRandom().nextFloat() < SPEAK_CHANCE && (shooter instanceof Folk || shooter instanceof Villager)) {
			// (0.7.490) orc and goblin shooters shout in their own dialect
			Speech.say(level, shooter, Dialects.trShared(shooter, "speech.jaymoskingdoms.ranged." + plan.name().toLowerCase(java.util.Locale.ROOT) + "_"
				+ level.getRandom().nextInt(SPEECH_LINES)), Speech.YELLOW, 24.0);
		}
	}

	/** A place to go for {@code plan}, or null if none was found. */
	private static @Nullable Vec3 spot(ServerLevel level, Mob shooter, LivingEntity target, Plan plan, State s) {
		Vec3 me = shooter.position();
		Vec3 foe = target.position();
		Vec3 toFoe = new Vec3(foe.x - me.x, 0.0, foe.z - me.z);
		Vec3 ahead = toFoe.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : toFoe.normalize();
		Vec3 side = new Vec3(-ahead.z, 0.0, ahead.x).scale(s.side ? 1.0 : -1.0);
		switch (plan) {
			case STRAFE:
				return find(level, shooter, target, true, r -> me.add(side.scale(STRAFE_MIN + r.nextDouble() * (STRAFE_MAX - STRAFE_MIN)))
					.add(ahead.scale(r.nextDouble() * 3.0 - 1.5)));
			case SEEK_SIGHT:
				return find(level, shooter, target, true, r -> ring(r, me, SIGHT_MIN, SIGHT_MAX));
			case CLOSE_IN: {
				Function<RandomSource, Vec3> closer = r -> me.add(ahead.scale(CLOSE_MIN + r.nextDouble() * (CLOSE_MAX - CLOSE_MIN)))
					.add(side.scale(r.nextDouble() * 4.0 - 2.0));
				Vec3 found = find(level, shooter, target, true, closer);
				return found != null ? found : find(level, shooter, target, false, closer);
			}
			case BACK_OFF: {
				Function<RandomSource, Vec3> away = r -> me.subtract(ahead.scale(BACK_MIN + r.nextDouble() * (BACK_MAX - BACK_MIN)))
					.add(side.scale(r.nextDouble() * 4.0 - 2.0));
				Vec3 found = find(level, shooter, target, true, away);
				return found != null ? found : find(level, shooter, target, false, away);
			}
			case FLANK:
				return find(level, shooter, target, true, r -> {
					double turn = Math.toRadians(FLANK_ANGLE_MIN + r.nextDouble() * (FLANK_ANGLE_MAX - FLANK_ANGLE_MIN)) * (s.side ? 1.0 : -1.0);
					double gap = Math.max(FLANK_GAP_MIN, Math.min(shooter.distanceTo(target), FLANK_GAP_MAX));
					// from the target, back along where the shooter is, turned round to the side
					Vec3 back = ahead.scale(-1.0);
					double cos = Math.cos(turn), sin = Math.sin(turn);
					Vec3 dir = new Vec3(back.x * cos - back.z * sin, 0.0, back.x * sin + back.z * cos);
					return foe.add(dir.scale(gap));
				});
			case COVER:
				return find(level, shooter, target, false, r -> ring(r, me, COVER_MIN, COVER_MAX), p -> !clear(level, shooter, p, target));
			default:
				return null;
		}
	}

	private static Vec3 ring(RandomSource r, Vec3 centre, double least, double most) {
		double angle = r.nextDouble() * Math.PI * 2.0;
		double d = least + r.nextDouble() * (most - least);
		return centre.add(Math.cos(angle) * d, 0.0, Math.sin(angle) * d);
	}

	private static @Nullable Vec3 find(ServerLevel level, Mob shooter, LivingEntity target, boolean needSight, Function<RandomSource, Vec3> candidate) {
		return find(level, shooter, target, needSight, candidate, p -> true);
	}

	/** Tries {@link #SAMPLES} candidate spots: standing room, in reach of the target, a way there, and (if asked) a clear line to it. */
	private static @Nullable Vec3 find(ServerLevel level, Mob shooter, LivingEntity target, boolean needSight, Function<RandomSource, Vec3> candidate,
		java.util.function.Predicate<Vec3> extra) {
		RandomSource random = shooter.getRandom();
		for (int i = 0; i < SAMPLES; i++) {
			Vec3 c = candidate.apply(random);
			BlockPos ground = ground(level, c, shooter.getBlockY());
			if (ground == null) {
				continue;
			}
			Vec3 p = Vec3.atBottomCenterOf(ground);
			if (p.distanceTo(target.position()) > RANGE || p.distanceTo(target.position()) < CLOSE_LEAST_GAP * 0.5) {
				continue;
			}
			if (needSight && !clear(level, shooter, p, target) || !extra.test(p)) {
				continue;
			}
			Path path = shooter.getNavigation().createPath(ground, 0);
			if (path != null && path.canReach()) {
				return p;
			}
		}
		return null;
	}

	/** Standing room (air to stand in, a floor under) near {@code at}, within a few blocks of {@code y}. */
	public static @Nullable BlockPos ground(ServerLevel level, Vec3 at, int y) {
		BlockPos column = BlockPos.containing(at.x, y, at.z);
		if (!Loaded.made(level, column)) {
			// (never ground in a chunk that isn't loaded: reading it would load it, and the server stood waiting on it, Andy's
			// clip of 2026-12-15, the Deck 9.5 s behind)
			return null;
		}
		for (int dy : new int[] {0, 1, -1, 2, -2, 3, -3}) {
			BlockPos feet = column.offset(0, dy, 0);
			if (level.getBlockState(feet).getCollisionShape(level, feet).isEmpty() && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
				&& level.getFluidState(feet).isEmpty() && !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty()) {
				return feet;
			}
		}
		return null;
	}

	/** Whether someone standing at {@code p} would have a clear line to {@code target}. */
	static boolean clear(ServerLevel level, Mob shooter, Vec3 p, LivingEntity target) {
		Vec3 eye = p.add(0.0, shooter.getEyeHeight(), 0.0);
		return level.clip(new ClipContext(eye, target.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter)).getType() == HitResult.Type.MISS;
	}

	// ---- a foe up high -------------------------------------------------------------------------------------------------------

	/** Whether {@code foe} is up high over {@code mob} ({@link #HIGH} or more above its feet). */
	public static boolean above(Mob mob, LivingEntity foe) {
		return foe.getY() - mob.getY() >= HIGH;
	}

	/**
	 * Whether someone standing at {@code p} would have the whole of {@code target} to aim at: its middle and its head both in
	 * clear line (a head showing over a railing is not enough: shots are aimed lower).
	 */
	static boolean fullShot(ServerLevel level, Mob shooter, Vec3 p, LivingEntity target) {
		Vec3 eye = p.add(0.0, shooter.getEyeHeight(), 0.0);
		return level.clip(new ClipContext(eye, target.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter))
			.getType() == HitResult.Type.MISS && clear(level, shooter, p, target);
	}

	/** Whether a shot or throw at {@code foe} up high from {@code p} rises too steeply ({@link #STEEP}) to get past its parapet. */
	private static boolean steep(Vec3 p, LivingEntity foe) {
		double dx = foe.getX() - p.x, dz = foe.getZ() - p.z;
		return Math.sqrt(dx * dx + dz * dz) * STEEP < foe.getY() - p.y;
	}

	/** Whether {@code mob} has a bad angle on {@code foe} from where it stands: the foe up high, and too steep or not in full sight. */
	public static boolean badAngle(ServerLevel level, Mob mob, LivingEntity foe) {
		return above(mob, foe) && (steep(mob.position(), foe) || !fullShot(level, mob, mob.position(), foe));
	}

	/**
	 * A spot to shoot or throw at {@code foe} up high from: {@code least} to {@code most} blocks out from it (and far enough out
	 * that the shot isn't {@link #steep}), with the whole foe in sight ({@link #fullShot}), not by lava, with a way there. Spots
	 * on higher ground score better, then nearer ones. Null if none is found.
	 */
	public static @Nullable Vec3 angleSpot(ServerLevel level, Mob mob, LivingEntity foe, double least, double most) {
		RandomSource random = mob.getRandom();
		Vec3 foePos = foe.position();
		double rise = foePos.y - mob.getY();
		double lo = Math.max(least, rise * STEEP + 1.0), hi = Math.max(lo + 2.0, most);
		double base = Math.atan2(mob.getZ() - foePos.z, mob.getX() - foePos.x);
		List<Vec3> spots = new ArrayList<>();
		List<Double> scores = new ArrayList<>();
		for (int i = 0; i < ANGLE_SAMPLES; i++) {
			// (round from the shooter's own side first: the far side is a long way about)
			double angle = base + (random.nextDouble() * 2.0 - 1.0) * Math.PI * 0.75;
			double r = lo + random.nextDouble() * (hi - lo);
			Vec3 at = new Vec3(foePos.x + Math.cos(angle) * r, mob.getY(), foePos.z + Math.sin(angle) * r);
			// (on the ground about the shooter's height, or up at the foe's: a wall walk or a roof beside it)
			for (int y : new int[] {mob.getBlockY(), foe.getBlockY()}) {
				BlockPos ground = ground(level, at, y);
				if (ground == null || WeaponSense.nearLava(level, ground)) {
					continue;
				}
				Vec3 p = Vec3.atBottomCenterOf(ground);
				if (steep(p, foe) || !fullShot(level, mob, p, foe)) {
					continue;
				}
				double score = (p.y - mob.getY()) * 0.5 - p.distanceTo(mob.position()) * 0.1;
				int k = 0;
				while (k < scores.size() && scores.get(k) >= score) {
					k++;
				}
				spots.add(k, p);
				scores.add(k, score);
			}
		}
		for (int i = 0; i < Math.min(3, spots.size()); i++) {
			Vec3 p = spots.get(i);
			Path path = mob.getNavigation().createPath(BlockPos.containing(p), 0);
			if (path != null && path.canReach()) {
				return p;
			}
		}
		return null;
	}

	// ---- driving a plan ------------------------------------------------------------------------------------------------------

	/** It is following a plan just now (the shooter's goals and brain leave its legs to this). */
	public static boolean active(Mob mob) {
		State s = STATES.get(mob);
		return s != null && s.plan != Plan.NONE;
	}

	/** Sends {@code mob} to {@code spot} on {@code plan} ({@link Plan#BAND} or {@link Plan#FETCH}), for a while; false if it is on another plan already. */
	public static boolean go(Mob mob, Plan plan, Vec3 spot) {
		State s = state(mob);
		if (s.plan != Plan.NONE) {
			return false;
		}
		long now = mob.level().getGameTime();
		s.plan = plan;
		s.dest = spot;
		s.planStarted = now;
		s.planEnds = now + PLAN_TICKS;
		s.holding = false;
		s.holdUntil = 0L;
		return true;
	}

	/**
	 * (A gunner standing to aim with his foe out of sight, {@link WeaponSense}) Off to a spot with a clear line to {@code target}
	 * ({@link Plan#SEEK_SIGHT}), at once rather than after failing; false if it is on a plan already or no such spot was found.
	 */
	static boolean seekSight(Mob shooter, LivingEntity target) {
		if (!(shooter.level() instanceof ServerLevel level) || !reacts(shooter) || active(shooter)) {
			return false;
		}
		State s = state(shooter);
		Vec3 spot = spot(level, shooter, target, Plan.SEEK_SIGHT, s);
		if (spot == null) {
			return false;
		}
		begin(level, shooter, s, Plan.SEEK_SIGHT, spot, level.getGameTime());
		return true;
	}

	/** The plan {@code mob} is on now. */
	public static Plan planOf(Mob mob) {
		State s = STATES.get(mob);
		return s == null ? Plan.NONE : s.plan;
	}

	/** Calls {@code mob} off its plan (a fetch the foe has made too dangerous). */
	public static void cancel(Mob mob) {
		State s = STATES.get(mob);
		if (s != null && s.plan != Plan.NONE) {
			finish(mob, s);
			mob.getNavigation().stop();
		}
	}

	/** It has put its bow away for a while and fights hand to hand ({@code Folk#shooting}). */
	public static boolean melee(Mob mob) {
		State s = STATES.get(mob);
		return s != null && s.meleeUntil > mob.level().getGameTime();
	}

	private static void end(State s) {
		s.plan = Plan.NONE;
		s.dest = null;
		s.holding = false;
		s.fails = 0;
		s.blocked = 0;
	}

	/**
	 * Ends a plan; a shooter that was crouching behind cover stands up (leans out). At a wall's corner it leans out past it
	 * sideways ({@link Lean#lean}), the side the corner opens to.
	 */
	private static void finish(Mob mob, State s) {
		if (s.ducking) {
			s.ducking = false;
			mob.setShiftKeyDown(false);
			LivingEntity target = Comrades.target(mob);
			if (target != null && mob.level() instanceof ServerLevel level) {
				Lean.lean(mob, Cover.corner(level, mob, target, mob.position()));
			}
		}
		end(s);
	}

	/** Moves the shooter along its plan. False once the plan is over (reached, timed out, or the target gone). */
	private static boolean drive(Mob mob) {
		State s = STATES.get(mob);
		if (s == null || s.plan == Plan.NONE || s.dest == null) {
			return false;
		}
		long now = mob.level().getGameTime();
		// (its goals' target, or an MCA villager's brain's)
		LivingEntity target = Comrades.target(mob);
		if (target == null || !target.isAlive() || now >= s.planEnds || mob.isPassenger() || Downed.isDowned(mob)) {
			finish(mob, s);
			return false;
		}
		mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
		Vec3 d = s.dest;
		boolean there = mob.distanceToSqr(d.x, d.y, d.z) < 2.25 || mob.tickCount % 10 == 0 && mob.getNavigation().isDone() && now - s.planStarted > 10;
		boolean sees = NpcEyes.clearShot(mob, target);
		if (s.plan == Plan.COVER || s.plan == Plan.TAKE_COVER || s.plan == Plan.STAND) {
			if (there && !s.holding) {
				s.holding = true;
				s.holdUntil = now + (s.plan == Plan.STAND ? STAND_HOLD
					: s.plan == Plan.TAKE_COVER ? s.duckFor > 0 ? s.duckFor : DUCK_LEAST + mob.getRandom().nextInt(DUCK_MOST - DUCK_LEAST + 1) : COVER_HOLD);
				s.planEnds = Math.max(s.planEnds, s.holdUntil);
			}
			if (s.holding) {
				mob.getNavigation().stop();
				if (s.plan == Plan.TAKE_COVER) {
					mob.setShiftKeyDown(true);
					s.ducking = true;
					// back in behind the corner
					Lean.lean(mob, 0);
				}
				if (now >= s.holdUntil) {
					finish(mob, s);
					return false;
				}
				return true;
			}
		} else if (there || s.plan == Plan.SEEK_SIGHT && sees && now - s.planStarted > 10) {
			finish(mob, s);
			return false;
		}
		if (mob.tickCount % 10 == 0 || mob.getNavigation().isDone()) {
			mob.getNavigation().moveTo(d.x, d.y, d.z, SPEED);
		}
		return true;
	}

	/**
	 * For a mob whose brain, not goals, runs it (MCA's villagers): from the start of its server step; true to skip the
	 * brain this tick, the shooter being on the move.
	 */
	public static boolean brainStep(Mob mob) {
		WeaponSense.step(mob);
		if (!active(mob)) {
			// (a gunner standing to aim: MCA's brain would walk him in to fight hand to hand)
			if (WeaponSense.stands(mob) && mob instanceof Villager v) {
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				return true;
			}
			return false;
		}
		if (mob instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		return drive(mob);
	}

	/** Runs the plan for a mob with goals. */
	public static final class RepositionGoal extends Goal {
		private final Mob mob;

		public RepositionGoal(Mob mob) {
			this.mob = mob;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			return active(this.mob);
		}

		@Override
		public boolean canContinueToUse() {
			return active(this.mob);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			drive(this.mob);
		}

		@Override
		public void stop() {
			if (!active(this.mob)) {
				this.mob.getNavigation().stop();
			}
		}
	}
}
