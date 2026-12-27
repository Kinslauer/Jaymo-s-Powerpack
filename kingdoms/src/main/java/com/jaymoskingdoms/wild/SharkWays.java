package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.mixin.MobAccessor;
import com.jaymoskingdoms.seas.BloodScent;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Primal's shark ways (Andy's picks {@code ot_shark} and {@code ot_conduit}), on the pack's sharks ({@code nature/sharks}):
 * <ul>
 * <li><b>The wounded.</b> A shark goes for what bleeds in the water, once the scent reaches it ({@link BloodScent}); being
 * hurt isn't enough by itself. One that doesn't follow scent smells whatever is hurt (under {@link #WOUNDED} of its
 * health) within {@link #SMELLS}, the worst hurt first. Naturalist's and Alex's bite and circle by themselves; Cube
 * Animals' has no bite of its own, so {@link CircleGoal} gives it one: in, a bite, off round its prey, and in again. It
 * circles someone unhurt, but doesn't bite them unless they hit it.</li>
 * <li><b>The leap.</b> Quarry on the shore, or a beast come down to drink near a hungry one, is leapt at out of the water
 * ({@link #LEAP_REACH}), bitten and knocked toward the sea; the shark throws itself back in after.</li>
 * <li><b>The conduit.</b> Someone a working conduit gives its power to is a friend to every shark within {@link #SMELLS}:
 * none bites them, they swim along, and go for what their friend fights. Hit one, and it's a friend no longer
 * ({@link #GRUDGE}).</li>
 * </ul>
 */
public final class SharkWays {
	static final int STEP_EVERY = 10;
	static final double SMELLS = 24.0, FOLLOW = 7.0;
	static final float WOUNDED = 0.7F;
	/** The most its quarry may bulk, as a share of its own. */
	static final double BIGGEST = 2.0;
	static final double LEAP_REACH = 6.0, LEAP_HIGH = 3.0;
	static final int LEAP_TICKS = 24, HOME_TICKS = 160;
	static final long LEAP_AGAIN = 200L, GRUDGE = 1200L;
	static final int SHORE_ODDS = 20, FIGHT = 160;
	static final float BITE = 6.0F;

	private static final Identifier CUBE = Identifier.fromNamespaceAndPath("cubeanimals", "shark");

	private static final class Leap {
		final LivingEntity prey;
		final Vec3 from;
		final long began;
		boolean bitten;

		Leap(LivingEntity prey, Vec3 from, long began) {
			this.prey = prey;
			this.from = from;
			this.began = began;
		}
	}

	private static final Map<Mob, Leap> LEAPS = new WeakHashMap<>();
	private static final Map<Mob, Long> LEAPT = new WeakHashMap<>();
	/** Whom a shark holds a grudge against, and till when; and what a friend set it on. */
	private static final Map<Mob, Map<LivingEntity, Long>> GRUDGES = new WeakHashMap<>();
	private static final Map<Mob, LivingEntity> SET_ON = new WeakHashMap<>();
	private static final Set<Mob> GIVEN = Collections.newSetFromMap(new WeakHashMap<>());

	private SharkWays() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SharkWays::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob shark && CUBE.equals(BuiltInRegistries.ENTITY_TYPE.getKey(shark.getType())) && GIVEN.add(shark)) {
				((MobAccessor) shark).jaymoskingdoms$goals().addGoal(-1, new CircleGoal(shark));
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(entity instanceof Player p && source.getEntity() instanceof Mob shark && Nature.is(shark, Nature.SHARKS) && friend(shark, p)));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof Mob shark && Nature.is(shark, Nature.SHARKS) && source.getEntity() instanceof LivingEntity by) {
				GRUDGES.computeIfAbsent(shark, s -> new WeakHashMap<>()).put(by, shark.level().getGameTime() + GRUDGE);
			}
		});
	}

	private static boolean grudge(Mob shark, LivingEntity e) {
		Map<LivingEntity, Long> g = GRUDGES.get(shark);
		return g != null && g.getOrDefault(e, Long.MIN_VALUE) > shark.level().getGameTime();
	}

	/** Whether a conduit makes {@code p} a friend of {@code shark}'s. */
	public static boolean friend(Mob shark, Player p) {
		return p.hasEffect(MobEffects.CONDUIT_POWER) && !p.isSpectator() && !grudge(shark, p);
	}

	private static boolean wounded(LivingEntity e) {
		return e.getHealth() < e.getMaxHealth() * WOUNDED;
	}

	/** Whether {@code shark} would go for {@code e} at all. */
	private static boolean quarry(Mob shark, LivingEntity e) {
		return e != shark && e.isAlive() && e.canBeSeenAsEnemy() && !Nature.is(e, Nature.SHARKS) && DeathRoll.bulk(e) <= DeathRoll.bulk(shark) * BIGGEST
			&& !(e instanceof Player p && (p.isCreative() || p.isSpectator() || friend(shark, p)));
	}

	private static void tick(MinecraftServer server) {
		for (Mob shark : LEAPS.keySet().toArray(Mob[]::new)) {
			Leap l = shark == null ? null : LEAPS.get(shark);
			if (l != null && !leaping(shark, l)) {
				LEAPS.remove(shark);
			}
		}
		if (server.getTickCount() % STEP_EVERY != 0) {
			return;
		}
		for (Mob shark : Nature.of(Nature.SHARKS)) {
			if (shark.isInWater() && !shark.isNoAi() && !shark.isPassenger() && !LEAPS.containsKey(shark) && shark.level() instanceof ServerLevel level) {
				step(level, shark);
			}
		}
	}

	static void step(ServerLevel level, Mob shark) {
		LivingEntity target = shark.getTarget();
		if (target instanceof Player p && friend(shark, p)) {
			shark.setTarget(null);
			target = null;
		}
		Player friend = null;
		for (Player p : level.players()) {
			if (p.isAlive() && friend(shark, p) && p.distanceTo(shark) <= SMELLS && (friend == null || p.distanceToSqr(shark) < friend.distanceToSqr(shark))) {
				friend = p;
			}
		}
		if (friend != null) {
			LivingEntity foe = foe(shark, friend);
			if (foe != null) {
				SET_ON.put(shark, foe);
				shark.setTarget(foe);
			} else if (target == null && friend.isInWater() && shark.distanceTo(friend) > FOLLOW) {
				shark.getNavigation().moveTo(friend, 1.0);
			}
			if (foe == null) {
				SET_ON.remove(shark);
			}
		} else {
			SET_ON.remove(shark);
			if (!BloodScent.isShark(shark) && (target == null || !wounded(target) && !grudge(shark, target))) {
				LivingEntity hurt = worst(level, shark);
				if (hurt != null && hurt != target) {
					shark.setTarget(hurt);
				}
			}
		}
		target = shark.getTarget();
		if (target == null && level.getRandom().nextInt(SHORE_ODDS) == 0 && !FedPredators.fed(shark) && Nature.wild(shark)) {
			for (Animal a : level.getEntitiesOfClass(Animal.class, shark.getBoundingBox().inflate(LEAP_REACH - 1.0, LEAP_HIGH, LEAP_REACH - 1.0),
				a -> !a.isInWater() && Nature.wild(a) && quarry(shark, a) && shark.hasLineOfSight(a))) {
				target = a;
				break;
			}
		}
		if (target != null) {
			leap(level, shark, target);
		}
	}

	/** What {@code friend} is fighting in the water near {@code shark}. */
	private static @Nullable LivingEntity foe(Mob shark, Player friend) {
		LivingEntity struck = friend.getLastHurtMob(), by = friend.getLastHurtByMob();
		if (struck != null && friend.tickCount - friend.getLastHurtMobTimestamp() < FIGHT && quarry(shark, struck) && near(shark, struck)) {
			return struck;
		}
		return by != null && friend.tickCount - friend.getLastHurtByMobTimestamp() < FIGHT && quarry(shark, by) && near(shark, by) ? by : null;
	}

	private static boolean near(Mob shark, LivingEntity e) {
		return e.level() == shark.level() && (e.isInWater() || e.distanceTo(shark) < LEAP_REACH) && e.distanceTo(shark) <= SMELLS;
	}

	/** The worst hurt thing it can smell. */
	private static @Nullable LivingEntity worst(ServerLevel level, Mob shark) {
		LivingEntity worst = null;
		float share = 1.0F;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, shark.getBoundingBox().inflate(SMELLS),
			e -> wounded(e) && quarry(shark, e) && near(shark, e))) {
			float s = e.getHealth() / e.getMaxHealth();
			if (s < share) {
				share = s;
				worst = e;
			}
		}
		return worst;
	}

	// ---- the leap ----------------------------------------------------------------------------------------------------

	static boolean leap(ServerLevel level, Mob shark, LivingEntity prey) {
		long now = level.getGameTime();
		double dy = prey.getY() - shark.getY();
		Vec3 to = prey.position().subtract(shark.position()).multiply(1.0, 0.0, 1.0);
		if (prey.isInWater() || shark.isBaby() || prey.level() != level || to.length() > LEAP_REACH || dy < -1.0 || dy > LEAP_HIGH
			|| now - LEAPT.getOrDefault(shark, Long.MIN_VALUE / 2) < LEAP_AGAIN || !surface(level, shark)) {
			return false;
		}
		LEAPT.put(shark, now);
		LEAPS.put(shark, new Leap(prey, shark.position(), now));
		shark.getNavigation().stop();
		face(shark, to);
		Vec3 v = to.lengthSqr() < 1.0E-4 ? Vec3.ZERO : to.normalize().scale(Mth.clamp(to.length() * 0.16, 0.35, 0.95));
		shark.setDeltaMovement(v.x, 0.5 + 0.12 * Math.max(0.0, dy), v.z);
		shark.needsSync = true;
		level.playSound(null, shark.getX(), shark.getY(), shark.getZ(), SoundEvents.DOLPHIN_JUMP, SoundSource.HOSTILE, 1.5F, 0.6F);
		level.sendParticles(ParticleTypes.SPLASH, shark.getX(), shark.getY() + shark.getBbHeight(), shark.getZ(), 40, 0.8, 0.2, 0.8, 0.2);
		return true;
	}

	/** Open air no more than two blocks over it. */
	private static boolean surface(ServerLevel level, Mob shark) {
		BlockPos over = BlockPos.containing(shark.getX(), shark.getY() + shark.getBbHeight() + 1.0, shark.getZ());
		return !level.getFluidState(over.above()).is(FluidTags.WATER) && level.getBlockState(over.above()).getCollisionShape(level, over.above()).isEmpty()
			&& level.getBlockState(over).getCollisionShape(level, over).isEmpty();
	}

	private static void face(Mob shark, Vec3 to) {
		if (to.lengthSqr() > 1.0E-4) {
			shark.setYRot((float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F);
			shark.yBodyRot = shark.getYRot();
			shark.setYHeadRot(shark.getYRot());
		}
	}

	/** One tick of a leap and of getting back to the water; false once it's over. */
	private static boolean leaping(Mob shark, Leap l) {
		long age = shark.level().getGameTime() - l.began;
		if (!shark.isAlive() || !(shark.level() instanceof ServerLevel level) || age > HOME_TICKS || age > 10 && shark.isInWater()) {
			return false;
		}
		if (!l.bitten && age <= LEAP_TICKS && l.prey.isAlive() && l.prey.level() == level
			&& shark.getBoundingBox().inflate(0.6).intersects(l.prey.getBoundingBox())) {
			l.bitten = true;
			Nature.strike(level, shark, l.prey, BITE);
			Vec3 sea = l.from.subtract(l.prey.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.6);
			l.prey.push(sea.x, 0.3, sea.z);
			l.prey.needsSync = true;
			if (!l.prey.isAlive()) {
				FedPredators.feed(shark);
			}
		}
		if (age > LEAP_TICKS / 2 && shark.onGround() && age % 8 == 0) {
			// (landed on the shore: back in, a flop at a time)
			Vec3 home = l.from.subtract(shark.position()).multiply(1.0, 0.0, 1.0);
			face(shark, home);
			Vec3 v = home.lengthSqr() < 1.0E-4 ? Vec3.ZERO : home.normalize().scale(0.4);
			shark.setDeltaMovement(v.x, 0.35, v.z);
			shark.needsSync = true;
		}
		return true;
	}

	/** Cube Animals' shark at its quarry: in, a bite, off round it, and in again. */
	private static final class CircleGoal extends Goal {
		static final double IN = 1.4, ROUND = 1.0, RING = 6.0;
		static final int CIRCLE = 80;
		private final Mob shark;
		private int circling, repath;
		private double angle;

		CircleGoal(Mob shark) {
			this.shark = shark;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity t = this.shark.getTarget();
			return t != null && t.isAlive() && t.isInWater() && this.shark.isInWater() && !LEAPS.containsKey(this.shark);
		}

		@Override
		public void start() {
			this.circling = 0;
			this.repath = 0;
		}

		@Override
		public void stop() {
			this.shark.getNavigation().stop();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			LivingEntity t = this.shark.getTarget();
			if (t == null || !(this.shark.level() instanceof ServerLevel level)) {
				return;
			}
			this.shark.getLookControl().setLookAt(t, 30.0F, 30.0F);
			// (blood, a blow or a friend's word: else it only goes round and round them)
			boolean bites = wounded(t) || grudge(this.shark, t) || SET_ON.get(this.shark) == t || BloodScent.hunting(this.shark, t);
			if (this.circling > 0 || !bites) {
				this.circling--;
				if (--this.repath <= 0) {
					this.repath = 12;
					this.angle = Math.atan2(this.shark.getZ() - t.getZ(), this.shark.getX() - t.getX()) + 0.9;
					this.shark.getNavigation().moveTo(t.getX() + Math.cos(this.angle) * RING, t.getY() - 0.5, t.getZ() + Math.sin(this.angle) * RING, ROUND);
				}
				return;
			}
			if (this.shark.getBoundingBox().inflate(0.5).intersects(t.getBoundingBox())) {
				Nature.strike(level, this.shark, t, BITE);
				level.playSound(null, this.shark.getX(), this.shark.getY(), this.shark.getZ(), SoundEvents.FOX_BITE, SoundSource.HOSTILE, 1.0F, 0.5F);
				this.circling = CIRCLE;
				this.repath = 0;
				if (!t.isAlive()) {
					FedPredators.feed(this.shark);
				}
				return;
			}
			if (--this.repath <= 0) {
				this.repath = 6;
				this.shark.getNavigation().moveTo(t, IN);
			}
		}
	}
}
